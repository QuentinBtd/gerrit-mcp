package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gerrit.server.CurrentUser;
import com.google.gerrit.server.config.GerritServerConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.eclipse.jgit.lib.Config;

/**
 * Serves the Claude Desktop bundle of this server: named after it and knowing its URL, so that
 * bundles of several Gerrit servers install side by side. It holds no credential.
 */
@Singleton
final class BundleServlet extends HttpServlet {
  private static final long serialVersionUID = 1L;

  /** Goes into a file name and an extension identifier: nothing but these characters. */
  private static final Pattern NAME = Pattern.compile("[a-z0-9]([a-z0-9-]{0,30}[a-z0-9])?");

  private final McpConfig config;
  private final Provider<CurrentUser> user;
  private final String canonicalWebUrl;

  @Inject
  BundleServlet(
      McpConfig config, Provider<CurrentUser> user, @GerritServerConfig Config gerritConfig) {
    this.config = config;
    this.user = user;
    this.canonicalWebUrl = gerritConfig.getString("gerrit", null, "canonicalWebUrl");
  }

  @Override
  protected void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException {
    // Only for signed-in users, and it changes with the plugin: no proxy may keep a copy.
    res.setHeader("Cache-Control", "no-store");
    if (!config.enabled) {
      plain(res, HttpServletResponse.SC_NOT_FOUND, "The MCP endpoint is disabled");
      return;
    }
    if (!user.get().isIdentifiedUser()) {
      plain(res, HttpServletResponse.SC_FORBIDDEN, "Sign in to Gerrit to download the bundle");
      return;
    }
    if (canonicalWebUrl == null) {
      plain(res, HttpServletResponse.SC_NOT_FOUND, "gerrit.canonicalWebUrl is not set");
      return;
    }
    String name = req.getParameter("name");
    if (name == null) {
      name = nameOf(canonicalWebUrl);
    } else if (!NAME.matcher(name).matches()) {
      plain(
          res,
          HttpServletResponse.SC_BAD_REQUEST,
          "name must be 1 to 32 lowercase letters, digits or hyphens");
      return;
    }
    byte[] bytes =
        bundle(name, canonicalWebUrl, BundleServlet.class.getPackage().getImplementationVersion());
    res.setStatus(HttpServletResponse.SC_OK);
    res.setContentType("application/zip");
    res.setHeader("Content-Disposition", "attachment; filename=\"gerrit-mcp-" + name + ".mcpb\"");
    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setContentLength(bytes.length);
    res.getOutputStream().write(bytes);
  }

  /** A name made of the server's host, or "server" when there is none to read. */
  static String nameOf(String url) {
    String host;
    try {
      host = URI.create(url).getHost();
    } catch (IllegalArgumentException e) {
      host = null;
    }
    String name =
        (host == null ? "" : host.toLowerCase(Locale.ROOT))
            .replaceAll("[^a-z0-9]+", "-")
            .replaceAll("^-|-$", "");
    if (name.length() > 32) {
      name = name.substring(0, 32).replaceAll("-$", "");
    }
    return name.isEmpty() ? "server" : name;
  }

  /** The bundle: the manifest filled for this server, and the relay as it is. */
  static byte[] bundle(String name, String url, String pluginVersion) throws IOException {
    JsonObject manifest =
        JsonParser.parseString(new String(resource("manifest.json"), UTF_8)).getAsJsonObject();
    manifest.addProperty("name", "gerrit-mcp-" + name);
    manifest.addProperty("display_name", "Gerrit (" + name + ")");
    // The JAR says "v1.2.3" and tests run without a JAR; the manifest wants a semantic version.
    manifest.addProperty(
        "version", pluginVersion == null ? "0.0.0" : pluginVersion.replaceFirst("^v", ""));
    JsonObject gerritUrl = manifest.getAsJsonObject("user_config").getAsJsonObject("gerrit_url");
    gerritUrl.addProperty("default", url);
    // Clients check required fields before they apply defaults: a filled field is not required.
    gerritUrl.addProperty("required", false);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      zip.putNextEntry(new ZipEntry("manifest.json"));
      zip.write(manifest.toString().getBytes(UTF_8));
      zip.putNextEntry(new ZipEntry("server/index.js"));
      zip.write(resource("server/index.js"));
    }
    return bytes.toByteArray();
  }

  private static byte[] resource(String name) throws IOException {
    try (InputStream in = BundleServlet.class.getResourceAsStream("/claude-desktop/" + name)) {
      if (in == null) {
        throw new IOException("Missing resource claude-desktop/" + name);
      }
      return in.readAllBytes();
    }
  }

  private static void plain(HttpServletResponse res, int status, String message)
      throws IOException {
    byte[] bytes = (message + "\n").getBytes(UTF_8);
    res.setStatus(status);
    res.setContentType("text/plain");
    res.setCharacterEncoding(UTF_8.name());
    res.setContentLength(bytes.length);
    res.getOutputStream().write(bytes);
  }
}
