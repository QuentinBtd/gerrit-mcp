package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;

/** An MCP tool. Implementations run as the calling user through the Gerrit Java API. */
interface Tool {
  String name();

  String description();

  /** Built with {@link Schema}; arguments are validated against it before {@link #call}. */
  JsonObject inputSchema();

  /** Returns a value that is serialized as JSON, like the Gerrit REST API does. */
  Object call(JsonObject args) throws RestApiException;
}
