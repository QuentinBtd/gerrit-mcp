package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class DeleteChange implements Tool {
  private final GerritApi gApi;

  @Inject
  DeleteChange(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "delete_change";
  }

  @Override
  public String description() {
    return "Deletes a change for good, with its patch sets, comments, votes and the "
        + "unpublished change edits of every user: Gerrit cannot bring it back, and nobody "
        + "is notified. It does not erase what was copied: commits that another change or "
        + "ref builds on, clones and emails remain. To close a change and keep its history, "
        + "use abandon_change. Merged changes cannot be deleted. Needs the right to delete "
        + "changes: by default owners may delete their own open or abandoned changes, "
        + "administrators any. Returns the identifier of the deleted change.";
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
    Lookup.change(gApi, args).delete();

    JsonObject result = new JsonObject();
    result.addProperty("deleted", args.get("change_id").getAsString());
    return result;
  }
}
