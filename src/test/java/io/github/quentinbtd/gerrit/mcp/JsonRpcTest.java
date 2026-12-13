package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;
import static com.google.gerrit.testing.GerritJUnit.assertThrows;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import org.junit.Test;

public class JsonRpcTest {
  @Test
  public void parsesRequestWithParams() throws Exception {
    JsonRpc.Request r =
        JsonRpc.parse(
            "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"tools/call\",\"params\":{\"name\":\"x\"}}");
    assertThat(r.id()).isEqualTo(new JsonPrimitive(7));
    assertThat(r.method()).isEqualTo("tools/call");
    assertThat(r.params().get("name").getAsString()).isEqualTo("x");
    assertThat(r.isNotification()).isFalse();
  }

  @Test
  public void parsesNotificationWithoutParams() throws Exception {
    JsonRpc.Request r =
        JsonRpc.parse("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");
    assertThat(r.isNotification()).isTrue();
    assertThat(r.params().size()).isEqualTo(0);
  }

  @Test
  public void acceptsStringId() throws Exception {
    assertThat(JsonRpc.parse("{\"jsonrpc\":\"2.0\",\"id\":\"a\",\"method\":\"ping\"}").id())
        .isEqualTo(new JsonPrimitive("a"));
  }

  @Test
  public void malformedJsonIsAParseError() {
    for (String body :
        new String[] {"", "{", "{\"jsonrpc\":\"2.0\",}", "{} trailing", "{a:1}", "{\"a\":TRUE}"}) {
      assertThat(codeOf(body)).isEqualTo(JsonRpc.PARSE_ERROR);
    }
  }

  @Test
  public void invalidEnvelopesAreInvalidRequests() {
    String[] bodies = {
      "[]",
      "[{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}]",
      "\"ping\"",
      "{\"id\":1,\"method\":\"ping\"}",
      "{\"jsonrpc\":\"1.0\",\"id\":1,\"method\":\"ping\"}",
      "{\"jsonrpc\":\"2.0\",\"id\":1}",
      "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":5}",
      "{\"jsonrpc\":\"2.0\",\"id\":null,\"method\":\"ping\"}",
      "{\"jsonrpc\":\"2.0\",\"id\":{},\"method\":\"ping\"}",
      "{\"jsonrpc\":\"2.0\",\"id\":true,\"method\":\"ping\"}",
      "{\"jsonrpc\":\"2.0\",\"id\":1.5,\"method\":\"ping\"}",
      "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\",\"params\":[1]}",
      "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}",
    };
    for (String body : bodies) {
      assertThat(codeOf(body)).isEqualTo(JsonRpc.INVALID_REQUEST);
    }
  }

  @Test
  public void invalidRequestKeepsAUsableId() {
    JsonRpc.Error e =
        assertThrows(
            JsonRpc.Error.class,
            () -> JsonRpc.parse("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":5}"));
    assertThat(e.id).isEqualTo(new JsonPrimitive(3));
  }

  @Test
  public void buildsResultAndErrorEnvelopes() {
    JsonObject result = JsonRpc.result(new JsonPrimitive(1), new JsonObject());
    assertThat(result.toString()).isEqualTo("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}");
    JsonObject error = JsonRpc.error(null, JsonRpc.PARSE_ERROR, "Parse error");
    assertThat(error.toString())
        .isEqualTo(
            "{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":-32700,\"message\":\"Parse"
                + " error\"}}");
  }

  private static int codeOf(String body) {
    return assertThrows(JsonRpc.Error.class, () -> JsonRpc.parse(body)).code;
  }
}
