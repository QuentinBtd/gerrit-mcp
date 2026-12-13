package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;

import org.junit.Test;

public class McpServletTest {
  @Test
  public void ownOriginIsAllowed() {
    assertThat(
            McpServlet.originAllowed("https://review.example.org", "https://review.example.org/"))
        .isTrue();
    assertThat(
            McpServlet.originAllowed(
                "https://Review.Example.org:8443", "https://review.example.org:8443/gerrit/"))
        .isTrue();
  }

  @Test
  public void defaultPortsAreEquivalentToNoPort() {
    assertThat(
            McpServlet.originAllowed(
                "https://review.example.org", "https://review.example.org:443/"))
        .isTrue();
    assertThat(
            McpServlet.originAllowed("http://review.example.org:80", "http://review.example.org/"))
        .isTrue();
    assertThat(
            McpServlet.originAllowed(
                "https://review.example.org:80", "https://review.example.org/"))
        .isFalse();
  }

  @Test
  public void foreignOriginIsRefused() {
    String canonical = "https://review.example.org/";
    assertThat(McpServlet.originAllowed("https://evil.example", canonical)).isFalse();
    assertThat(McpServlet.originAllowed("http://review.example.org", canonical)).isFalse();
    assertThat(McpServlet.originAllowed("https://review.example.org:8443", canonical)).isFalse();
    assertThat(McpServlet.originAllowed("null", canonical)).isFalse();
  }

  @Test
  public void anyOriginIsRefusedWithoutAUsableCanonicalWebUrl() {
    // Never fall back to the Host header: the request must not vouch for itself.
    assertThat(McpServlet.originAllowed("https://review.example.org", null)).isFalse();
    assertThat(McpServlet.originAllowed("https://review.example.org", "")).isFalse();
    assertThat(McpServlet.originAllowed("null://null", "not a url")).isFalse();
  }
}
