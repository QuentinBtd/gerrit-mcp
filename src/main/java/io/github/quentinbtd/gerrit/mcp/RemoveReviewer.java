package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class RemoveReviewer implements Tool {
  private final GerritApi gApi;

  @Inject
  RemoveReviewer(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "remove_reviewer";
  }

  @Override
  public String description() {
    return "Removes one user from the reviewers or CCs of a change, with their votes on it; "
        + "Gerrit notifies them by email, except on a work-in-progress change. On a private "
        + "change they lose the access being a reviewer gave them. Needs the right to "
        + "remove reviewers: by default change owners, project owners and the reviewer "
        + "themself. Returns the account number that was removed.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("user", "The reviewer to remove: " + AddReviewer.ACCOUNT_FORMS)
        .required("change_id", "user")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String id =
        Integer.toString(AddReviewer.account(gApi, args.get("user").getAsString())._accountId);
    Lookup.change(gApi, args).reviewer(id).remove();

    JsonObject result = new JsonObject();
    result.addProperty("removed", id);
    return result;
  }
}
