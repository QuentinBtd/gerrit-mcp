package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.api.changes.RevertInput;
import com.google.gerrit.extensions.common.ChangeInfo;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class RevertChange implements Tool {
  private final GerritApi gApi;

  @Inject
  RevertChange(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "revert_change";
  }

  @Override
  public String description() {
    return "Creates a new change that reverts one merged change: an open change owned by the"
        + " caller, to be reviewed and submitted like any other; nothing is undone until"
        + " then. Gerrit notifies the owner, reviewers and watchers of the reverted change"
        + " by its usual rules (nobody for a revert created as work in progress). Needs the"
        + " right to upload changes for review on the branch. Calling again creates another"
        + " revert. If the call fails, a revert may still have been created: look for it"
        + " with query_changes and \"revertof:<number>\" before calling again. Returns the"
        + " new change as a ChangeInfo JSON entity.";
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
    ChangeApi change = Lookup.change(gApi, args);
    ChangeInfo revert = change.revert(input).info();
    // Gerrit finds the change it has just created by its number alone, which can name another
    // one on servers with imported changes.
    ChangeInfo original = change.info();
    if (!Integer.valueOf(original._number).equals(revert.revertOf)
        || !original.project.equals(revert.project)) {
      throw new ResourceConflictException(
          "the revert was created, but Gerrit returned another change: find it with"
              + " query_changes and \"revertof:<number>\"");
    }
    return revert;
  }
}
