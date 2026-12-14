package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.common.CommentInfo;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class DeleteDraftComment implements Tool {
  private final GerritApi gApi;

  @Inject
  DeleteDraftComment(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "delete_draft_comment";
  }

  @Override
  public String description() {
    return "Deletes one of the caller's own draft comments on a change, on whatever revision it is."
        + " The draft is gone for good; published comments cannot be deleted this way. Returns"
        + " the id of the deleted draft.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("draft_id", "The \"id\" of the draft, from list_draft_comments.")
        .required("change_id", "draft_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String id = args.get("draft_id").getAsString();
    ChangeApi change = Lookup.change(gApi, args);
    for (CommentInfo draft : change.draftsAsList()) {
      if (draft.id.equals(id)) {
        RevisionApi revision = change.revision(draft.patchSet);
        PublishDrafts.checkOwn(revision.commit(false), draft);
        revision.draft(id).delete();
        JsonObject result = new JsonObject();
        result.addProperty("deleted", id);
        return result;
      }
    }
    throw new ResourceNotFoundException("you have no draft \"" + id + "\" on this change");
  }
}
