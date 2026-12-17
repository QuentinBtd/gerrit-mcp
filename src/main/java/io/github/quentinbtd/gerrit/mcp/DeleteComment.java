package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.api.changes.DeleteCommentInput;
import com.google.gerrit.extensions.common.CommentInfo;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class DeleteComment implements Tool {
  private final GerritApi gApi;

  @Inject
  DeleteComment(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "delete_comment";
  }

  @Override
  public String description() {
    return "Deletes the text of one published comment of a change for everyone and for good: "
        + "Gerrit keeps the comment in place with a note saying that it was removed and "
        + "why, for instance after a secret was posted. Copies already sent by email "
        + "remain. Gerrit also marks the comment resolved, which can lift what blocked "
        + "submission: post a new unresolved comment when the concern still stands. Needs "
        + "the right to administrate the server. Returns the comment as it reads now, as a "
        + "CommentInfo JSON entity.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("comment_id", "The \"id\" of the comment, from list_change_comments.")
        .string("reason", "Why the comment is removed, shown in its place.")
        .required("change_id", "comment_id", "reason")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String id = args.get("comment_id").getAsString();
    ChangeApi change = Lookup.change(gApi, args);
    for (CommentInfo comment : change.commentsAsList()) {
      if (comment.id.equals(id)) {
        return change
            .revision(comment.patchSet)
            .comment(id)
            .delete(new DeleteCommentInput(args.get("reason").getAsString()));
      }
    }
    throw new ResourceNotFoundException("the change has no published comment \"" + id + "\"");
  }
}
