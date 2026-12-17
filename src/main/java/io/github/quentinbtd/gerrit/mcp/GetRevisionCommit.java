package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetRevisionCommit implements Tool {
  private final GerritApi gApi;

  @Inject
  GetRevisionCommit(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "get_revision_commit";
  }

  @Override
  public String description() {
    return "Returns the commit of one revision (patch set) of a change as a CommitInfo JSON entity:"
        + " its SHA-1 (\"commit\"), parent commits, author, committer, subject and full commit"
        + " message. Same result as get_commit_message; to know whether a parent is merged,"
        + " follow up with query_changes and \"commit:<sha>\".";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    return Lookup.revision(gApi, args).commit(false);
  }
}
