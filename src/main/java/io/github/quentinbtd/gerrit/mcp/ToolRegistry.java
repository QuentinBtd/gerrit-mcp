package io.github.quentinbtd.gerrit.mcp;

import com.google.common.flogger.FluentLogger;
import com.google.gerrit.extensions.restapi.AuthException;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gerrit.json.OutputFormat;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Singleton
final class ToolRegistry {
  private static final FluentLogger logger = FluentLogger.forEnclosingClass();

  // The REST API's own serializer, so tool results look like the documented REST entities.
  private final Gson gson = OutputFormat.JSON_COMPACT.newGson();
  private final Map<String, Tool> tools = new LinkedHashMap<>();
  private final McpConfig config;

  @Inject
  ToolRegistry(McpConfig config, QueryChanges queryChanges, GetChangeDetails getChangeDetails) {
    this.config = config;
    for (Tool tool : List.of(queryChanges, getChangeDetails)) {
      tools.put(tool.name(), tool);
    }
  }

  /** The tools/list result. */
  JsonObject list() {
    JsonArray list = new JsonArray();
    for (Tool tool : tools.values()) {
      JsonObject entry = new JsonObject();
      entry.addProperty("name", tool.name());
      entry.addProperty("description", tool.description());
      entry.add("inputSchema", tool.inputSchema());
      list.add(entry);
    }
    JsonObject result = new JsonObject();
    result.add("tools", list);
    return result;
  }

  boolean has(String name) {
    return tools.containsKey(name);
  }

  /** The tools/call result. A failure of the tool is a result with isError, not an exception. */
  JsonObject call(String name, JsonObject args) {
    Tool tool = tools.get(name);
    String text;
    boolean failed = false;
    try {
      Schema.validate(tool.inputSchema(), args);
      text = gson.toJson(tool.call(args));
    } catch (RestApiException e) {
      failed = true;
      text = label(e) + ": " + e.getMessage();
    } catch (RuntimeException e) {
      logger.atSevere().withCause(e).log("MCP tool %s failed", name);
      failed = true;
      text = "Internal error while running " + name + "; see the Gerrit error log";
    }
    JsonObject content = new JsonObject();
    content.addProperty("type", "text");
    content.addProperty("text", Truncation.truncate(text, config.maxDiffBytes));
    JsonArray contents = new JsonArray();
    contents.add(content);
    JsonObject result = new JsonObject();
    result.add("content", contents);
    result.addProperty("isError", failed);
    return result;
  }

  private static String label(RestApiException e) {
    if (e instanceof AuthException) {
      return "Permission denied";
    } else if (e instanceof ResourceNotFoundException) {
      return "Not found";
    } else if (e instanceof BadRequestException) {
      return "Bad request";
    } else if (e instanceof ResourceConflictException) {
      return "Conflict";
    }
    return "Gerrit error";
  }
}
