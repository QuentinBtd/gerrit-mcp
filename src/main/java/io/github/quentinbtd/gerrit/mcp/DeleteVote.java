package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.DeleteVoteInput;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class DeleteVote implements Tool {
  private final GerritApi gApi;

  @Inject
  DeleteVote(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "delete_vote";
  }

  @Override
  public String description() {
    return "Removes the vote of one user on one label of a change that is not merged, an "
        + "abandoned one included; Gerrit notifies them by email. To change the caller's "
        + "own vote, vote again with post_review_comment. Needs the right to remove votes: "
        + "by default project owners and administrators. Returns the label and the account "
        + "number whose vote was removed.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("user", "The user whose vote is removed: " + AddReviewer.ACCOUNT_FORMS)
        .string("label", "Name of the label (\"Code-Review\").")
        .required("change_id", "user", "label")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String id =
        Integer.toString(AddReviewer.account(gApi, args.get("user").getAsString())._accountId);
    DeleteVoteInput input = new DeleteVoteInput();
    input.label = args.get("label").getAsString();
    Lookup.change(gApi, args).reviewer(id).deleteVote(input);
    JsonObject result = new JsonObject();
    result.addProperty("label", input.label);
    result.addProperty("user", id);
    return result;
  }
}
