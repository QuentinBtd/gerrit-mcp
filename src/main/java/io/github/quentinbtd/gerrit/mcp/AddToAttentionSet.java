package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.AttentionSetInput;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class AddToAttentionSet implements Tool {
  private final GerritApi gApi;

  @Inject
  AddToAttentionSet(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "add_to_attention_set";
  }

  @Override
  public String description() {
    return "Adds one user to the attention set of a change: the people whose turn it is to "
        + "act on it. Gerrit shows it to them on their dashboard; do not count on an email "
        + "reaching them. The user must be the owner, a reviewer or a CC of the change: see "
        + "add_reviewer. Returns the account that was added.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("user", "The user whose turn it is: " + AddReviewer.ACCOUNT_FORMS)
        .string(
            "reason",
            "Why it is their turn, shown in Gerrit (\"Please answer the open comments\").")
        .required("change_id", "user", "reason")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String id =
        Integer.toString(AddReviewer.account(gApi, args.get("user").getAsString())._accountId);
    return Lookup.change(gApi, args)
        .addToAttentionSet(new AttentionSetInput(id, args.get("reason").getAsString()));
  }
}
