package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.common.ChangeInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class SubmitChange implements Tool {
  private final GerritApi gApi;

  @Inject
  SubmitChange(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "submit_change";
  }

  @Override
  public String description() {
    return "Submits one revision (patch set) of a change: merges it into its destination "
        + "branch, for everyone. It must be the current patch set and meet the submit "
        + "requirements of the project. Depending on how the project submits, Gerrit "
        + "submits with it the open changes it depends on and, on some servers, those of "
        + "the same topic: call changes_submitted_together first to see which. A private "
        + "change becomes public when submitted, with its earlier patch sets and comments. "
        + "This cannot be undone, only reverted by another change. Needs the right to "
        + "submit. Returns the new status.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("revision", PostReviewComment.REVIEWED_REVISION_DESCRIPTION)
        .required("change_id", "revision")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    ChangeInfo change = PostReviewComment.reviewed(gApi, args).submit();

    JsonObject result = new JsonObject();
    result.addProperty("status", change.status.name());
    return result;
  }
}
