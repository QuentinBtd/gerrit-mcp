package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class SetWorkInProgress implements Tool {
  private final GerritApi gApi;

  @Inject
  SetWorkInProgress(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "set_work_in_progress";
  }

  @Override
  public String description() {
    return "Marks an open change as work in progress: reviewers are no longer asked to look at it"
        + " until it is set ready again with set_ready_for_review. Fails with a conflict when"
        + " the change is already work in progress. Needs to be the change owner or to have the"
        + " right to toggle the work-in-progress state.";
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
    Lookup.change(gApi, args).setWorkInProgress(message);
    JsonObject result = new JsonObject();
    result.addProperty("work_in_progress", true);
    return result;
  }
}
