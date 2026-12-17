package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class DeleteChangeEdit implements Tool {
  private final GerritApi gApi;

  @Inject
  DeleteChangeEdit(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "delete_change_edit";
  }

  @Override
  public String description() {
    return "Discards the caller's change edit on a change, with everything in it, whether it "
        + "was edited through these tools or in the Gerrit UI. It is gone for good: read "
        + "get_change_edit first. Published patch sets are not touched.";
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
    change.edit().delete();

    JsonObject result = new JsonObject();
    result.addProperty("deleted", true);
    return result;
  }
}
