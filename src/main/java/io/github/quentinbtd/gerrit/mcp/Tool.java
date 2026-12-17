package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gerrit.json.OutputFormat;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

/** An MCP tool. Implementations run as the calling user through the Gerrit Java API. */
interface Tool {
  /** The REST API's own serializer, so tool results look like the documented REST entities. */
  Gson GSON = OutputFormat.JSON_COMPACT.newGson();

  String name();

  String description();

  /** Whether the tool changes nothing. Other tools need plugin.mcp.writeTools. */
  default boolean readOnly() {
    return true;
  }

  /** Built with {@link Schema}; arguments are validated against it before {@link #call}. */
  JsonObject inputSchema();

  /**
   * Returns text (a String, or a {@link Truncation.Cut} when the tool stopped reading early), used
   * as is, or a value serialized as JSON like the Gerrit REST API does.
   */
  Object call(JsonObject args) throws RestApiException;
}
