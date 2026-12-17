package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.DraftInput;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class PostDraftComment implements Tool {
  private final GerritApi gApi;

  @Inject
  PostDraftComment(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "post_draft_comment";
  }

  @Override
  public String description() {
    return "Saves one comment on a file of one revision (patch set) of a change as a draft: only"
        + " the caller sees it, and nobody is notified, until publish_drafts or the Gerrit UI"
        + " publishes it. Calling again saves another draft. Returns the draft.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return PostReviewComment.commentFields(
            new Schema()
                .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
                .string("revision", PostReviewComment.REVIEWED_REVISION_DESCRIPTION))
        .required("change_id", "revision", "path", "message")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    RevisionApi revision = PostReviewComment.reviewed(gApi, args);
    // Gerrit checks the path of a published comment, not of a draft: it would be saved on a
    // file the revision does not have, and published there later. A reply has its parent's.
    String path = args.get("path").getAsString();
    if (!args.has("in_reply_to") && !revision.files().containsKey(path)) {
      throw new BadRequestException(
          path + " is not a file of this revision; see list_change_files for its files");
    }
    DraftInput draft = new DraftInput();
    new PostReviewComment.Placer(revision).place(draft, args);
    draft.unresolved = PostReviewComment.unresolved(args);
    return revision.createDraft(draft).get();
  }
}
