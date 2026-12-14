package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.RevertInput;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class RevertSubmission implements Tool {
  private final GerritApi gApi;

  @Inject
  RevertSubmission(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "revert_submission";
  }

  @Override
  public String description() {
    return "Creates new changes that revert a merged change and all the changes submitted together"
        + " with it (same topic or chain): one open revert per change, owned by the caller, to"
        + " be reviewed and submitted like any other; nothing is undone until then. Gerrit"
        + " notifies the people of the reverted changes. Needs the right to upload changes for"
        + " review on every branch involved. Calling again creates the reverts again. Returns"
        + " the new changes in \"revert_changes\".";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string(
            "message",
            "Commit message of the revert, without a Change-Id footer. Default: Gerrit's own"
                + " (\"Revert \"<subject>\"\", with the reverted commit).")
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    RevertInput input = new RevertInput();
    if (args.has("message")) {
      CreateChange.checkMessage("message", args.get("message").getAsString());
      input.message = args.get("message").getAsString();
    }
    return Lookup.change(gApi, args).revertSubmission(input);
  }
}
