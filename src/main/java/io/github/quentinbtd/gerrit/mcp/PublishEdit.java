package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeEditApi;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class PublishEdit implements Tool {
  private final GerritApi gApi;

  @Inject
  PublishEdit(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "publish_edit";
  }

  @Override
  public String description() {
    return "Publishes the caller's change edit on an open change as a new patch set, which "
        + "Gerrit announces by email to the owner, reviewers and watchers of the change "
        + "like any upload (to nobody for a work-in-progress change). Everything in the "
        + "edit is published, including what was edited earlier in the Gerrit UI: read "
        + "get_change_edit first. Fails when a newer patch set was uploaded since the edit "
        + "was started. The new patch set is the current one of the change afterwards: see "
        + "get_change_details.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    ChangeEditApi edit = Lookup.change(gApi, args).edit();
    if (edit.get().isEmpty()) {
      throw new ResourceNotFoundException("you have no change edit on this change");
    }
    edit.publish();

    JsonObject result = new JsonObject();
    result.addProperty("published", true);
    return result;
  }
}
