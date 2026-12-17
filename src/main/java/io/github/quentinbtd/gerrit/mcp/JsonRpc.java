package io.github.quentinbtd.gerrit.mcp;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;

/** JSON-RPC 2.0 envelopes as MCP uses them: a single object per message, no batches. */
final class JsonRpc {
  static final int PARSE_ERROR = -32700;
  static final int INVALID_REQUEST = -32600;
  static final int METHOD_NOT_FOUND = -32601;
  static final int INVALID_PARAMS = -32602;

  private static final Gson GSON = new Gson();

  /** A request, or a notification when {@code id} is null. */
  record Request(JsonElement id, String method, JsonObject params) {
    boolean isNotification() {
      return id == null;
    }
  }

  /** A protocol error; {@code id} is the request id when it could be read, else null. */
  static final class Error extends Exception {
    private static final long serialVersionUID = 1L;

    final int code;
    final transient JsonElement id;

    Error(int code, String message, JsonElement id) {
      super(message);
      this.code = code;
      this.id = id;
    }
  }

  static Request parse(String body) throws Error {
    JsonElement root;
    try {
      // A strict reader: JsonParser would accept unquoted names, comments and trailing data.
      JsonReader reader = new JsonReader(new StringReader(body));
      reader.setStrictness(Strictness.STRICT);
      root = GSON.getAdapter(JsonElement.class).read(reader);
      if (reader.peek() != JsonToken.END_DOCUMENT) {
        throw new IOException("trailing data");
      }
    } catch (IOException | RuntimeException | StackOverflowError e) {
      throw new Error(PARSE_ERROR, "Parse error: the body is not valid JSON", null);
    }
    if (!root.isJsonObject()) {
      throw new Error(
          INVALID_REQUEST, "Invalid request: expected one JSON object (no batches)", null);
    }
    JsonObject message = root.getAsJsonObject();
    JsonElement id = message.get("id");
    boolean validId = isString(id) || isInteger(id);
    JsonElement replyId = validId ? id : null;
    if (!isString(message.get("jsonrpc")) || !message.get("jsonrpc").getAsString().equals("2.0")) {
      throw new Error(INVALID_REQUEST, "Invalid request: jsonrpc must be \"2.0\"", replyId);
    }
    if (id != null && !validId) {
      throw new Error(INVALID_REQUEST, "Invalid request: id must be a string or an integer", null);
    }
    if (!isString(message.get("method"))) {
      throw new Error(INVALID_REQUEST, "Invalid request: method must be a string", replyId);
    }
    JsonElement params = message.get("params");
    if (params != null && !params.isJsonObject()) {
      throw new Error(INVALID_REQUEST, "Invalid request: params must be an object", replyId);
    }
    return new Request(
        id,
        message.get("method").getAsString(),
        params == null ? new JsonObject() : params.getAsJsonObject());
  }

  static JsonObject result(JsonElement id, JsonElement result) {
    JsonObject reply = envelope(id);
    reply.add("result", result);
    return reply;
  }

  static JsonObject error(JsonElement id, int code, String message) {
    JsonObject error = new JsonObject();
    error.addProperty("code", code);
    error.addProperty("message", message);
    JsonObject reply = envelope(id);
    reply.add("error", error);
    return reply;
  }

  private static JsonObject envelope(JsonElement id) {
    JsonObject reply = new JsonObject();
    reply.addProperty("jsonrpc", "2.0");
    // MCP wants a string or integer id and lets an error omit it; it never allows null.
    if (id != null) {
      reply.add("id", id);
    }
    return reply;
  }

  static boolean isString(JsonElement e) {
    return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString();
  }

  private static boolean isInteger(JsonElement e) {
    try {
      return e != null
          && e.isJsonPrimitive()
          && e.getAsJsonPrimitive().isNumber()
          && e.getAsBigDecimal().stripTrailingZeros().scale() <= 0;
    } catch (NumberFormatException notANumber) {
      return false;
    }
  }

  private JsonRpc() {}
}
