package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ReviewInput;
import com.google.gerrit.extensions.api.changes.ReviewInput.CommentInput;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.client.ListChangesOption;
import com.google.gerrit.extensions.common.CommentInfo;
import com.google.gerrit.extensions.common.LabelInfo;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

final class PostReviewComment implements Tool {
  private final GerritApi gApi;

  @Inject
  PostReviewComment(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "post_review_comment";
  }

  @Override
  public String description() {
    return "Publishes a review on one revision (patch set) of a change, in a single step: a"
        + " message, votes on labels, and comments on files, any of them. Everything is"
        + " visible to others at once, and Gerrit notifies them by email as it would for a"
        + " review made in its UI (not on a work-in-progress change nobody reviewed yet)."
        + " Nothing is saved as a draft and the caller's existing drafts are left alone. Votes"
        + " need the right to vote that value on that label. Calling again publishes"
        + " everything again. Returns the votes that were applied.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .string("message", "The review message, about the change as a whole.")
        .integers(
            "labels",
            "Votes, by label name ({\"Code-Review\": 1}). The labels of a change and the values"
                + " they allow are in \"labels\" of get_change_details. 0 removes the caller's"
                + " vote.")
        .objects(
            "comments",
            "Comments on files of the revision.",
            new Schema()
                .string("path", GetFileDiff.FILE_PATH_DESCRIPTION)
                .integer(
                    "line",
                    "Line of the file in this revision, as in the \"+\" side of get_file_diff."
                        + " Omit to comment on the whole file.",
                    1)
                .string("message", "The comment.")
                .bool(
                    "unresolved",
                    "true when the comment asks for something to be done, false when it only"
                        + " informs or settles the thread. Default: the state of the comment"
                        + " replied to, or false.")
                .string(
                    "in_reply_to",
                    "The \"id\" of the comment this one replies to, from list_change_comments;"
                        + " use the same path as that comment and pass its \"patch_set\" as"
                        + " \"revision\". The reply is placed where that comment is: \"line\""
                        + " is ignored.")
                .required("path", "message"))
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    // Gerrit's omitDuplicateComments is not used to make retries harmless: it ignores the author
    // and the parent, and would drop the same answer given to two threads of one line.
    ReviewInput review = new ReviewInput();
    RevisionApi revision = Lookup.revision(gApi, args);
    if (args.has("message")) {
      review.message = args.get("message").getAsString();
    }
    if (args.has("labels")) {
      // Gerrit silently drops a vote on a label the change does not have, or that is not a
      // value of its label: the review would be published without it. Values the caller may
      // not vote are refused by Gerrit itself.
      Map<String, LabelInfo> labels =
          Lookup.change(gApi, args).get(ListChangesOption.DETAILED_LABELS).labels;
      for (Map.Entry<String, JsonElement> vote : args.getAsJsonObject("labels").entrySet()) {
        int value = vote.getValue().getAsInt();
        LabelInfo label = labels == null ? null : labels.get(vote.getKey());
        // A label left with its neutral value only has no list of values.
        if (label == null || (label.values == null && value != 0)) {
          throw new BadRequestException(
              "the change has no label "
                  + vote.getKey()
                  + (labels == null
                      ? ""
                      : " (labels: " + String.join(", ", labels.keySet()) + ")"));
        }
        // 0 removes a vote even on a label without that value.
        if (value != 0
            && label.values.keySet().stream().noneMatch(v -> v.trim().equals(signed(value)))) {
          throw new BadRequestException(
              "label "
                  + vote.getKey()
                  + " has no value "
                  + value
                  + " (values:"
                  + String.join(",", label.values.keySet())
                  + ")");
        }
        review.label(vote.getKey(), value);
      }
    }
    if (args.has("comments") && !args.getAsJsonArray("comments").isEmpty()) {
      Map<String, CommentInfo> published = null;
      review.comments = new HashMap<>();
      for (JsonElement item : args.getAsJsonArray("comments")) {
        JsonObject from = item.getAsJsonObject();
        CommentInput comment = new CommentInput();
        comment.path = from.get("path").getAsString();
        comment.message = from.get("message").getAsString();
        comment.line = from.has("line") ? from.get("line").getAsInt() : null;
        comment.unresolved = from.has("unresolved") ? from.get("unresolved").getAsBoolean() : null;
        if (from.has("in_reply_to")) {
          comment.inReplyTo = from.get("in_reply_to").getAsString();
          // A reply on another patch set than its parent loses the state of the thread, or is
          // refused, depending on the Gerrit version.
          if (published == null) {
            published = new HashMap<>();
            for (CommentInfo info : revision.commentsAsList()) {
              published.put(info.id, info);
            }
          }
          CommentInfo parent = published.get(comment.inReplyTo);
          if (parent == null || !comment.path.equals(parent.path)) {
            throw new BadRequestException(
                "comment \""
                    + comment.inReplyTo
                    + "\" is not a comment on "
                    + comment.path
                    + " in this revision; pass the \"patch_set\" of that comment as \"revision\"");
          }
          // A reply sits where its parent does. Before 3.15 Gerrit does not see to it, and a
          // reply to a comment on the old side of the diff would land on the new side.
          comment.side = parent.side;
          comment.parent = parent.parent;
          comment.line = parent.line;
          comment.range = parent.range;
        }
        review.comments.computeIfAbsent(comment.path, path -> new ArrayList<>()).add(comment);
      }
    }
    if (review.message == null && review.labels == null && review.comments == null) {
      throw new BadRequestException(
          "Give at least one of \"message\", \"labels\" and \"comments\"");
    }
    JsonObject result = new JsonObject();
    result.add("labels", GSON.toJsonTree(revision.review(review).labels));
    return result;
  }

  /** A vote as Gerrit writes label values: "+1", "0", "-1". */
  private static String signed(int value) {
    return value > 0 ? "+" + value : Integer.toString(value);
  }
}
