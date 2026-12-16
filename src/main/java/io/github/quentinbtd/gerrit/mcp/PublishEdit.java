package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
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
        + "like any upload. Everything in the edit is published, including what was edited "
        + "earlier in the Gerrit UI: read get_change_edit first. Fails when a newer patch "
        + "set was uploaded since the edit was started. Returns the number of the new patch "
        + "set.";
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
    ChangeApi change = Lookup.change(gApi, args);
    if (change.edit().get().isEmpty()) {
      throw new ResourceNotFoundException("you have no change edit on this change");
    }
    change.edit().publish();

    // Looked up again: the change at hand is the one from before the publication.

    JsonObject result = new JsonObject();
    result.addProperty("patch_set", Lookup.change(gApi, args).get().currentRevisionNumber);
    return result;
  }
}
