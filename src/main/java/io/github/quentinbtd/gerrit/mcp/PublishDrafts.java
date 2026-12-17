package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ReviewInput;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.client.Side;
import com.google.gerrit.extensions.common.CommentInfo;
import com.google.gerrit.extensions.common.CommitInfo;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.List;

final class PublishDrafts implements Tool {
  private final GerritApi gApi;

  @Inject
  PublishDrafts(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "publish_drafts";
  }

  @Override
  public String description() {
    return "Publishes all the caller's draft comments on one revision (patch set) of a change, with"
        + " an optional message: they become visible to others at once and Gerrit notifies them"
        + " by email as for a review made in its UI (not on a work-in-progress change whose"
        + " \"has_review_started\" is false). Drafts on other revisions are left alone;"
        + " list_draft_comments shows the \"patch_set\" of each draft. A draft saved"
        + " while this runs is published too. Returns the number of drafts found.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("revision", PostReviewComment.REVIEWED_REVISION_DESCRIPTION)
        .string("message", "A message about the change as a whole, published with the drafts.")
        .required("change_id", "revision")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    RevisionApi revision = PostReviewComment.reviewed(gApi, args);
    CommitInfo commit = revision.commit(false);
    List<CommentInfo> drafts = revision.draftsAsList();
    for (CommentInfo draft : drafts) {
      // On servers with imported changes Gerrit can list the drafts of a change of another
      // project that has the same number: they sit on another commit.
      checkOwn(commit, draft);
    }
    if (drafts.isEmpty()) {
      throw new BadRequestException("you have no draft comments on this revision");
    }
    ReviewInput review = new ReviewInput();
    review.drafts = ReviewInput.DraftHandling.PUBLISH;
    if (args.has("message")) {
      review.message = args.get("message").getAsString();
    }
    revision.review(review);
    JsonObject result = new JsonObject();
    result.addProperty("published", drafts.size());
    return result;
  }

  /**
   * Refuses a draft that may not be of this change. On servers with imported changes Gerrit can
   * list the drafts of a change of another project that has the same number: they sit on another
   * commit.
   */
  static void checkOwn(CommitInfo commit, CommentInfo draft) throws ResourceConflictException {
    if (draft.commitId != null && !draft.commitId.equals(expectedCommit(commit, draft))) {
      throw new ResourceConflictException(
          "some of your drafts on this change number may belong to another change (or sit on"
              + " the old side of a merge, which cannot be checked); handle them in Gerrit");
    }
  }

  /**
   * The commit a draft of this revision sits on: the revision's, or for the old side of the diff
   * its parent. Null when it cannot be told: for a merge without a numbered parent that is a commit
   * Gerrit makes up, and such a draft is left for the Gerrit UI to publish.
   */
  private static String expectedCommit(CommitInfo commit, CommentInfo draft) {
    if (draft.side != Side.PARENT) {
      return commit.commit;
    }
    int parent = draft.parent != null ? draft.parent : commit.parents.size() == 1 ? 1 : 0;
    return parent >= 1 && parent <= commit.parents.size()
        ? commit.parents.get(parent - 1).commit
        : null;
  }
}
