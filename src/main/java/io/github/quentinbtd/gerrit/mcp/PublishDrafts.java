package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ReviewInput;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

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
        + " by email as for a review made in its UI. Drafts on other revisions are left alone;"
        + " list_draft_comments shows the \"patch_set\" of each draft. Returns the number of"
        + " comments published.";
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
    int drafts = revision.draftsAsList().size();
    if (drafts == 0) {
      throw new BadRequestException("you have no draft comments on this revision");
    }
    ReviewInput review = new ReviewInput();
    review.drafts = ReviewInput.DraftHandling.PUBLISH;
    if (args.has("message")) {
      review.message = args.get("message").getAsString();
    }
    revision.review(review);
    JsonObject result = new JsonObject();
    result.addProperty("published", drafts);
    return result;
  }
}
