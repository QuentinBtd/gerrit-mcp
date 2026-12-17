package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.api.changes.RevertInput;
import com.google.gerrit.extensions.client.ChangeStatus;
import com.google.gerrit.extensions.common.ChangeInfo;
import com.google.gerrit.extensions.common.RevertSubmissionInfo;
import com.google.gerrit.extensions.restapi.AuthException;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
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
        + " with it (same topic or chain): one open revert per change, owned by the caller,"
        + " to be reviewed and submitted like any other; nothing is undone until then."
        + " Gerrit notifies the people of the reverted changes by its usual rules. Needs the"
        + " right to upload changes for review on every branch involved. Calling again"
        + " creates the reverts again. The reverts are created one by one: if the call"
        + " fails, some may exist already; look for them with query_changes and"
        + " \"revertof:<number>\", for each change of the submission, before calling again."
        + " Returns the new changes in \"revert_changes\": check them against the changes"
        + " you expect, as Gerrit decides what the submission is, and may miss changes"
        + " submitted moments ago.";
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
            "Explanation put under the subject Gerrit writes for each revert (\"Revert"
                + " \"<subject>\"\"), without a Change-Id footer. Some Gerrit versions leave it"
                + " out of the revert of a change that is itself a revert.")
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
    ChangeInfo info = change.info();
    if (info.status != ChangeStatus.MERGED) {
      throw new ResourceConflictException("only a merged change can be reverted");
    }
    RevertSubmissionInfo reverts;
    try {
      reverts = change.revertSubmission(input);
    } catch (AuthException e) {
      // Gerrit's message names the branch of a change of the submission the caller may not see.
      throw new AuthException("not permitted to revert one or more changes of the submission", e);
    } catch (ResourceConflictException e) {
      // Same for the state of a project of the submission.
      throw new ResourceConflictException(
          "one or more changes of the submission cannot be reverted as they are", e);
    }
    // Gerrit reverts what its index lists for the submission: right after a submit that can
    // be nothing, and it still answers with a success.
    if (reverts.revertChanges.stream()
        .noneMatch(revert ->
            Integer.valueOf(info._number).equals(revert.revertOf)
                && info.project.equals(revert.project))) {
      throw new ResourceConflictException(
          "Gerrit did not revert this change (reverts created: "
              + reverts.revertChanges.size()
              + "); look for them with query_changes and \"revertof:<number>\", then try"
              + " again later");
    }
    return reverts;
  }
}
