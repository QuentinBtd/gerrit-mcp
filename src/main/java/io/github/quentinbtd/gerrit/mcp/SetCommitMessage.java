package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class SetCommitMessage implements Tool {
  private final GerritApi gApi;

  @Inject
  SetCommitMessage(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "set_commit_message";
  }

  @Override
  public String description() {
    return "Replaces the commit message of an open change, which creates a new patch set "
        + "with the same content and notifies the owner, reviewers and watchers by email. "
        + "Keep the \"Change-Id:\" footer of the current message (get_commit_message) "
        + "unchanged as the last paragraph: Gerrit refuses a message without it where the "
        + "project requires one. Needs the right to add patch sets to the change. Returns "
        + "the message as Gerrit stored it.";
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
            "message", "The whole new commit message: subject line, blank line, body and footers.")
        .required("change_id", "message")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    ChangeApi change = Lookup.change(gApi, args);
    change.setMessage(args.get("message").getAsString());

    // Looked up again: the change at hand still has the old message.

    JsonObject result = new JsonObject();
    result.addProperty("message", Lookup.change(gApi, args).getMessage().fullMessage);
    return result;
  }
}
