package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.client.ListChangesOption;
import com.google.gerrit.extensions.common.ChangeInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.List;

final class QueryChanges implements Tool {
  /** Upper bound of the JSON around the changes: field names, truncated and next_start. */
  private static final int ENVELOPE_BYTES = 64;

  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  QueryChanges(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "query_changes";
  }

  @Override
  public String description() {
    return "Searches Gerrit changes with a Gerrit search query and returns the matching changes as"
        + " ChangeInfo JSON entities (number, project, branch, subject, status, owner, updated,"
        + " ...). Only changes visible to the calling user are returned. When more changes match"
        + " than were returned, the result has \"truncated\": true and \"next_start\": pass that"
        + " value as start to get the next page. A page may hold fewer changes than limit.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string(
            "query",
            "Gerrit search query, with the same operators as the web UI search box. Examples:"
                + " \"status:open owner:self\", \"is:open reviewer:self -is:wip\","
                + " \"project:my/project branch:main status:merged after:2026-01-01\","
                + " \"change:12345\", \"topic:my-topic\", \"message:word\".")
        .integer(
            "limit",
            "Maximum number of changes to return. Capped by the server (plugin.mcp.maxResults),"
                + " which is also the default.",
            1)
        .integer("start", "Number of changes to skip, for paging. Default 0.", 0)
        .required("query")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    int limit = config.maxResults;
    if (args.has("limit")) {
      limit = Math.min(limit, args.get("limit").getAsInt());
    }
    int start = args.has("start") ? args.get("start").getAsInt() : 0;
    List<ChangeInfo> changes =
        gApi.changes()
            .query(args.get("query").getAsString())
            .withLimit(limit)
            .withStart(start)
            .withOption(ListChangesOption.DETAILED_ACCOUNTS)
            .get();
    // Gerrit flags the last change of a page when more changes match the query.
    boolean more =
        !changes.isEmpty() && Boolean.TRUE.equals(changes.get(changes.size() - 1)._moreChanges);
    // Keep whole changes within the byte limit, so the result stays valid JSON with its paging
    // fields. The first change is always kept: an empty page could not make progress.
    JsonArray kept = new JsonArray();
    int bytes = ENVELOPE_BYTES;
    for (ChangeInfo change : changes) {
      JsonElement json = GSON.toJsonTree(change);
      // Measured with the serializer of the final result: it escapes more than toString().
      bytes += GSON.toJson(json).getBytes(UTF_8).length + 1;
      if (bytes > config.maxDiffBytes && !kept.isEmpty()) {
        more = true;
        break;
      }
      kept.add(json);
    }
    JsonObject result = new JsonObject();
    result.add("changes", kept);
    if (more) {
      result.addProperty("truncated", true);
      result.addProperty("next_start", start + kept.size());
    }
    return result;
  }
}
