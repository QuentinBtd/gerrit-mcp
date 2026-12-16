package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.AttentionSetInput;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class RemoveFromAttentionSet implements Tool {
  private final GerritApi gApi;

  @Inject
  RemoveFromAttentionSet(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "remove_from_attention_set";
  }

  @Override
  public String description() {
    return "Removes one user from the attention set of a change: it is no longer their turn "
        + "to act on it. Returns the account number that was removed.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("user", "The user to remove: " + AddReviewer.ACCOUNT_FORMS)
        .string("reason", "Why it is no longer their turn, shown in Gerrit.")
        .required("change_id", "user", "reason")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String id =
        Integer.toString(AddReviewer.account(gApi, args.get("user").getAsString())._accountId);
    Lookup.change(gApi, args)
        .attention(id)
        .remove(new AttentionSetInput(args.get("reason").getAsString()));

    JsonObject result = new JsonObject();
    result.addProperty("removed", id);
    return result;
  }
}
