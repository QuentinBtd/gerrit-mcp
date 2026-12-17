package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetCommitMessage implements Tool {
  private final GerritApi gApi;

  @Inject
  GetCommitMessage(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "get_commit_message";
  }

  @Override
  public String description() {
    return "Returns the commit of one revision (patch set) of a change as a CommitInfo JSON entity:"
        + " subject, full commit message (with its footers such as Change-Id), author,"
        + " committer and parent commits.";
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
