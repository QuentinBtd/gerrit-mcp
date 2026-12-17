package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.common.flogger.FluentLogger;
import com.google.gerrit.extensions.annotations.PluginName;
import com.google.gerrit.extensions.api.access.PluginPermission;
import com.google.gerrit.extensions.restapi.AuthException;
import com.google.gerrit.server.CurrentUser;
import com.google.gerrit.server.config.GerritServerConfig;
import com.google.gerrit.server.permissions.PermissionBackend;
import com.google.gerrit.server.permissions.PermissionBackendException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Provider;
import com.google.inject.Singleton;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.util.List;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.eclipse.jgit.lib.Config;

/**
 * The MCP endpoint: Streamable HTTP transport in stateless mode. Every POST carries one JSON-RPC
 * message and gets one JSON response; there is no session and no SSE stream.
 */
@Singleton
final class McpServlet extends HttpServlet {
  private static final long serialVersionUID = 1L;
  private static final FluentLogger logger = FluentLogger.forEnclosingClass();

  /**
   * Supported protocol revisions, newest first. 2025-03-26 also defines this transport but requires
   * JSON-RPC batches, which later revisions removed and this server does not implement.
   */
  static final List<String> PROTOCOL_VERSIONS = List.of("2025-11-25", "2025-06-18");

  private static final int MAX_BODY_BYTES = 1 << 20;

  private final McpConfig config;
  private final ToolRegistry tools;
  private final Provider<CurrentUser> user;
  private final PermissionBackend permissionBackend;
  private final String canonicalWebUrl;
  private final String pluginName;

  @Inject
  McpServlet(
      McpConfig config,
      ToolRegistry tools,
      Provider<CurrentUser> user,
      PermissionBackend permissionBackend,
      @GerritServerConfig Config gerritConfig,
      @PluginName String pluginName) {
    this.config = config;
    this.tools = tools;
    this.user = user;
    this.permissionBackend = permissionBackend;
    this.canonicalWebUrl = gerritConfig.getString("gerrit", null, "canonicalWebUrl");
    this.pluginName = pluginName;
  }

  @Override
  protected void service(HttpServletRequest req, HttpServletResponse res) throws IOException {
    if (!config.enabled) {
      plain(res, HttpServletResponse.SC_NOT_FOUND, "The MCP endpoint is disabled");
      return;
    }
    // Browsers send Origin on cross-site requests: refusing foreign origins stops a web page
    // from driving the endpoint with the user's session (CSRF, DNS rebinding).
    String origin = req.getHeader("Origin");
    if (origin != null && !originAllowed(origin, canonicalWebUrl)) {
      plain(res, HttpServletResponse.SC_FORBIDDEN, "Origin not allowed");
      return;
    }
    // Gerrit authenticates the request; without valid credentials the user is anonymous.
    if (!user.get().isIdentifiedUser()) {
      res.setHeader("WWW-Authenticate", "Basic realm=\"Gerrit Code Review\"");
      plain(res, HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
      return;
    }
    try {
      permissionBackend.user(user.get()).check(new PluginPermission(pluginName, Module.USE_MCP));
    } catch (AuthException e) {
      plain(res, HttpServletResponse.SC_FORBIDDEN, "The \"Use MCP\" capability is required");
      return;
    } catch (PermissionBackendException e) {
      logger.atSevere().withCause(e).log("Cannot check the MCP capability");
      plain(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Cannot check permissions");
      return;
    }
    String version = req.getHeader("MCP-Protocol-Version");
    if (version != null && !PROTOCOL_VERSIONS.contains(version)) {
      plain(
          res,
          HttpServletResponse.SC_BAD_REQUEST,
          "Unsupported MCP-Protocol-Version: supported versions are " + PROTOCOL_VERSIONS);
      return;
    }
    if (!req.getMethod().equals("POST")) {
      // No SSE stream (GET) and no session to terminate (DELETE).
      res.setHeader("Allow", "POST");
      plain(res, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Only POST is supported");
      return;
    }
    String contentType = req.getContentType();
    if (contentType == null
        || !contentType.split(";", 2)[0].trim().equalsIgnoreCase("application/json")) {
      plain(
          res,
          HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE,
          "Content-Type must be application/json");
      return;
    }
    byte[] body = req.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
    if (body.length > MAX_BODY_BYTES) {
      plain(res, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "Request body too large");
      return;
    }

    JsonRpc.Request rpc;
    try {
      rpc = JsonRpc.parse(decode(body));
    } catch (JsonRpc.Error e) {
      json(res, HttpServletResponse.SC_BAD_REQUEST, JsonRpc.error(e.id, e.code, e.getMessage()));
      return;
    }
    if (rpc.isNotification()) {
      // Nothing to track without a session: every notification is accepted and ignored.
      res.setStatus(HttpServletResponse.SC_ACCEPTED);
      return;
    }
    JsonObject reply;
    try {
      reply = JsonRpc.result(rpc.id(), dispatch(rpc));
    } catch (JsonRpc.Error e) {
      reply = JsonRpc.error(rpc.id(), e.code, e.getMessage());
    }
    json(res, HttpServletResponse.SC_OK, reply);
  }

  private JsonObject dispatch(JsonRpc.Request rpc) throws JsonRpc.Error {
    switch (rpc.method()) {
      case "initialize":
        return initialize(rpc.params());
      case "ping":
        return new JsonObject();
      case "tools/list":
        return tools.list();
      case "tools/call":
        return callTool(rpc.params());
      default:
        throw new JsonRpc.Error(
            JsonRpc.METHOD_NOT_FOUND, "Method not found: " + rpc.method(), rpc.id());
    }
  }

  private JsonObject initialize(JsonObject params) {
    // Agree to the client's version when supported, otherwise offer the newest one.
    JsonElement requested = params.get("protocolVersion");
    String version =
        JsonRpc.isString(requested) && PROTOCOL_VERSIONS.contains(requested.getAsString())
            ? requested.getAsString()
            : PROTOCOL_VERSIONS.get(0);
    String pluginVersion = McpServlet.class.getPackage().getImplementationVersion();
    JsonObject serverInfo = new JsonObject();
    serverInfo.addProperty("name", "gerrit-" + pluginName);
    serverInfo.addProperty("version", pluginVersion == null ? "dev" : pluginVersion);
    JsonObject capabilities = new JsonObject();
    capabilities.add("tools", new JsonObject());
    JsonObject result = new JsonObject();
    result.addProperty("protocolVersion", version);
    result.add("capabilities", capabilities);
    result.add("serverInfo", serverInfo);
    result.addProperty(
        "instructions",
        "Tools for the Gerrit Code Review server that hosts this endpoint. Every tool runs as the"
            + " authenticated user: results only include what that user may see. Results are"
            + " Gerrit REST API JSON entities, except diffs and file contents, which are plain"
            + " text. Tools that change something exist only when the administrator enabled"
            + " them.");
    return result;
  }

  private JsonObject callTool(JsonObject params) throws JsonRpc.Error {
    JsonElement name = params.get("name");
    JsonElement args = params.get("arguments");
    if (!JsonRpc.isString(name) || (args != null && !args.isJsonObject())) {
      throw new JsonRpc.Error(
          JsonRpc.INVALID_PARAMS,
          "Invalid params: tools/call needs a string \"name\" and an object \"arguments\"",
          null);
    }
    if (!tools.has(name.getAsString())) {
      throw new JsonRpc.Error(JsonRpc.INVALID_PARAMS, "Unknown tool: " + name.getAsString(), null);
    }
    return tools.call(name.getAsString(), args == null ? new JsonObject() : args.getAsJsonObject());
  }

  /**
   * Whether {@code origin} is this server's own origin. Only the configured gerrit.canonicalWebUrl
   * is trusted: deriving the origin from the Host header would let a request vouch for itself.
   */
  static boolean originAllowed(String origin, String canonicalWebUrl) {
    try {
      URI theirs = URI.create(origin);
      URI ours = URI.create(canonicalWebUrl);
      return theirs.getScheme() != null
          && theirs.getHost() != null
          && theirs.getRawUserInfo() == null
          && theirs.getRawPath().isEmpty()
          && theirs.getRawQuery() == null
          && theirs.getRawFragment() == null
          && theirs.getScheme().equalsIgnoreCase(ours.getScheme())
          && theirs.getHost().equalsIgnoreCase(ours.getHost())
          && port(theirs) == port(ours);
    } catch (IllegalArgumentException | NullPointerException e) {
      return false;
    }
  }

  /** Browsers omit the default port from Origin, so compare effective ports. */
  private static int port(URI url) {
    if (url.getPort() != -1) {
      return url.getPort();
    }
    return "https".equalsIgnoreCase(url.getScheme()) ? 443 : 80;
  }

  private static String decode(byte[] body) throws JsonRpc.Error {
    try {
      // new String(...) would silently replace malformed sequences.
      return UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString();
    } catch (CharacterCodingException e) {
      throw new JsonRpc.Error(
          JsonRpc.PARSE_ERROR, "Parse error: the body is not valid UTF-8", null);
    }
  }

  private static void plain(HttpServletResponse res, int status, String message)
      throws IOException {
    write(res, status, "text/plain", message + "\n");
  }

  private static void json(HttpServletResponse res, int status, JsonObject body)
      throws IOException {
    write(res, status, "application/json", body.toString());
  }

  private static void write(HttpServletResponse res, int status, String type, String body)
      throws IOException {
    byte[] bytes = body.getBytes(UTF_8);
    res.setStatus(status);
    res.setContentType(type);
    res.setCharacterEncoding(UTF_8.name());
    res.setContentLength(bytes.length);
    res.getOutputStream().write(bytes);
  }
}
