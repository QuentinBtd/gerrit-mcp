package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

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
        + " get_related_changes for the whole chain). The list is empty when the parent commit"
        + " is not under review, for instance when it is already merged.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    JsonObject query = new JsonObject();
    query.addProperty("query", "parentof:" + Lookup.change(gApi, args).info()._number);
    return queryChanges.call(query);
  }
}
