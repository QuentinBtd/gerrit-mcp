package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.common.CommentInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class DeleteDraftComments implements Tool {
  private final GerritApi gApi;

  @Inject
  DeleteDraftComments(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "delete_draft_comments";
  }

  @Override
  public String description() {
    return "Deletes ALL the caller's own draft comments on a change, on every revision. They are"
        + " gone for good; published comments are not touched. Returns the number of drafts"
        + " deleted in \"deleted\", and in \"failed\" the ids of those Gerrit refused to"
        + " delete.";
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
    int deleted = 0;
    JsonArray failed = new JsonArray();
    for (CommentInfo draft : change.draftsAsList()) {
      try {
        change.revision(draft.patchSet).draft(draft.id).delete();
        deleted++;
      } catch (RestApiException e) {
        failed.add(draft.id);
      }
    }
    JsonObject result = new JsonObject();
    result.addProperty("deleted", deleted);
    result.add("failed", failed);
    return result;
  }
}
