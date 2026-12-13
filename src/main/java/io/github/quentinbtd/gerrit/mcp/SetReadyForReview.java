package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class SetReadyForReview implements Tool {
  private final GerritApi gApi;

  @Inject
  SetReadyForReview(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "set_ready_for_review";
  }

  @Override
  public String description() {
    return "Marks a work-in-progress change as ready for review, which notifies its reviewers by"
        + " email. Fails with a conflict when the change is already ready. Needs to be the"
        + " change owner or to have the right to toggle the work-in-progress state.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("message", "Optional message added to the change to explain why.")
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String message = args.has("message") ? args.get("message").getAsString() : null;
    Lookup.change(gApi, args).setReadyForReview(message);
    JsonObject result = new JsonObject();
    result.addProperty("work_in_progress", false);
    return result;
  }
}
