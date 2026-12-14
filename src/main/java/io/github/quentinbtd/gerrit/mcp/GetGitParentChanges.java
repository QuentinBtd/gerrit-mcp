package io.github.quentinbtd.gerrit.mcp;

import static java.util.stream.Collectors.joining;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.common.CommitInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.List;

final class GetGitParentChanges implements Tool {
  private final GerritApi gApi;
  private final QueryChanges queryChanges;

  @Inject
  GetGitParentChanges(GerritApi gApi, QueryChanges queryChanges) {
    this.gApi = gApi;
    this.queryChanges = queryChanges;
  }

  @Override
  public String name() {
    return "get_git_parent_changes";
  }

  @Override
  public String description() {
    return "Returns the changes whose commit is a direct git parent of the current revision of a"
        + " change: its immediate parents only, not their own ancestors (see"
        + " get_related_changes for the whole chain). A parent can be a merged change. The list is"
        + " empty when no visible change has the parent commit, for instance when it was"
        + " pushed without review. Paged as query_changes: when \"truncated\" is true, call again"
        + " with \"start\" set to \"next_start\".";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .integer("start", ListChangeFiles.START_DESCRIPTION, 0)
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    // By the commits of the change that was asked for: a "parentof:" search takes a number,
    // which can name changes of several projects on servers with imported changes.
    List<CommitInfo> parents = Lookup.revision(gApi, args).commit(false).parents;
    JsonObject query = new JsonObject();
    if (parents == null || parents.isEmpty()) {
      query.add("changes", new JsonArray());
      return query;
    }
    query.addProperty(
        "query",
        parents.stream().map(parent -> "commit:" + parent.commit).collect(joining(" OR ")));
    if (args.has("start")) {
      query.add("start", args.get("start"));
    }
    return queryChanges.call(query);
  }
}
