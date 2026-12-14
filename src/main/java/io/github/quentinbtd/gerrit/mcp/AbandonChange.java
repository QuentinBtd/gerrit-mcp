package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.AbandonInput;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class AbandonChange implements Tool {
  private final GerritApi gApi;

  @Inject
  AbandonChange(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "abandon_change";
  }

  @Override
  public String description() {
    return "Abandons an open change: it is closed without being merged, and Gerrit notifies its"
        + " owner, reviewers and watchers by email (its owner only for a work-in-progress change"
        + " whose \"has_review_started\" is false). Needs the right to abandon: change owners"
        + " and project owners usually have it. An abandoned change can be restored in the"
        + " Gerrit UI, not through these tools. Returns the new status.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("message", "Why the change is abandoned, published on the change.")
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    AbandonInput input = new AbandonInput();
    if (args.has("message")) {
      input.message = args.get("message").getAsString();
    }
    Lookup.change(gApi, args).abandon(input);
    JsonObject result = new JsonObject();
    result.addProperty("status", "ABANDONED");
    return result;
  }
}
