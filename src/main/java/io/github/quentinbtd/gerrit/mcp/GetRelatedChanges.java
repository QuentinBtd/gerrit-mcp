package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetRelatedChanges implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  GetRelatedChanges(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "get_related_changes";
  }

  @Override
  public String description() {
    return "Lists the changes that form a chain with one revision (patch set) of a change: the"
        + " open changes it depends on and those that depend on it, through their git commits,"
        + " newest first and including the change itself. The list is empty when the change"
        + " stands alone. \"_current_revision_number\" above \"_revision_number\" means the"
        + " chain is built on an outdated patch set. Long lists are paged: when \"truncated\" is"
        + " true, call again with \"start\" set to \"next_start\".";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .integer("start", ListChangeFiles.START_DESCRIPTION, 0)
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    return Paging.slice(
        config,
        "changes",
        Lookup.revision(gApi, args).related().changes,
        args.has("start") ? args.get("start").getAsInt() : 0,
        change -> change);
  }
}
