package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;
import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.Test;

public class BundleServletTest {
  @Test
  public void bundleCarriesTheServerNameUrlAndVersion() throws Exception {
    Map<String, String> files =
        unzip(BundleServlet.bundle("prod", "https://gerrit.example.com/", "v1.2.3"));
    assertThat(files.keySet()).containsExactly("manifest.json", "server/index.js");
    assertThat(files.get("server/index.js")).contains("/a/plugins/mcp/mcp");
    JsonObject manifest = JsonParser.parseString(files.get("manifest.json")).getAsJsonObject();
    assertThat(manifest.get("name").getAsString()).isEqualTo("gerrit-mcp-prod");
    assertThat(manifest.get("display_name").getAsString()).isEqualTo("Gerrit (prod)");
    assertThat(manifest.get("version").getAsString()).isEqualTo("1.2.3");
    JsonObject url = manifest.getAsJsonObject("user_config").getAsJsonObject("gerrit_url");
    assertThat(url.get("default").getAsString()).isEqualTo("https://gerrit.example.com/");
    assertThat(url.get("required").getAsBoolean()).isFalse();
    // Credentials are asked at installation, never shipped.
    JsonObject config = manifest.getAsJsonObject("user_config");
    assertThat(config.getAsJsonObject("username").has("default")).isFalse();
    assertThat(config.getAsJsonObject("http_password").has("default")).isFalse();
  }

  @Test
  public void unbuiltPluginStillGivesASemanticVersion() throws Exception {
    assertThat(unzip(BundleServlet.bundle("x", "https://g.example.com", null)).get("manifest.json"))
        .contains("\"version\":\"0.0.0\"");
  }

  private static Map<String, String> unzip(byte[] bundle) throws Exception {
    Map<String, String> files = new HashMap<>();
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bundle))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        files.put(entry.getName(), new String(zip.readAllBytes(), UTF_8));
      }
    }
    return files;
  }

  @Test
  public void defaultNameComesFromTheHost() {
    assertThat(BundleServlet.nameOf("https://Gerrit.Example.com:8443/r/"))
        .isEqualTo("gerrit-example-com");
    assertThat(BundleServlet.nameOf("http://[::1]:8080/")).isEqualTo("1");
    assertThat(BundleServlet.nameOf("not a url")).isEqualTo("server");
  }
}
