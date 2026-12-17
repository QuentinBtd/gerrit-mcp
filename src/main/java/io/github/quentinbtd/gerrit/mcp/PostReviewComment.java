package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ReviewInput;
import com.google.gerrit.extensions.api.changes.ReviewInput.CommentInput;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.client.Comment;
import com.google.gerrit.extensions.client.ListChangesOption;
import com.google.gerrit.extensions.common.CommentInfo;
import com.google.gerrit.extensions.common.LabelInfo;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.BinaryResult;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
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
        + " review made in its UI (not on a work-in-progress change whose"
        + " \"has_review_started\" is false). Nothing is saved as a draft and the caller's"
        + " existing drafts are left alone. Votes need the right to vote that value on that"
        + " label; Gerrit may copy a vote made on an older patch set to the newer ones, when"
        + " the label is configured so. Calling again publishes everything again. Returns"
        + " the votes that were applied.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("revision", REVIEWED_REVISION_DESCRIPTION)
        .string("message", "The review message, about the change as a whole.")
        .integers(
            "labels",
            "Votes, by label name ({\"Code-Review\": 1}). The labels of a change and the values"
                + " they allow are in \"labels\" of get_change_details. 0 removes the caller's"
                + " vote.")
        .objects(
            "comments",
            "Comments on files of the revision.",
            commentFields(new Schema()).required("path", "message"))
        .required("change_id", "revision")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    // Gerrit's omitDuplicateComments is not used to make retries harmless: it ignores the author
    // and the parent, and would drop the same answer given to two threads of one line.
    ReviewInput review = new ReviewInput();
    // Gerrit's default, stated because the description promises it.
    review.drafts = ReviewInput.DraftHandling.KEEP;
    RevisionApi revision = reviewed(gApi, args);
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
      Placer placer = new Placer(revision);
      review.comments = new HashMap<>();
      for (JsonElement item : args.getAsJsonArray("comments")) {
        CommentInput comment = new CommentInput();
        placer.place(comment, item.getAsJsonObject());
        comment.unresolved = unresolved(item.getAsJsonObject());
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

  static final String REVIEWED_REVISION_DESCRIPTION =
      "Revision (patch set) that was reviewed: its number (\"2\", \"_number\" of the current"
          + " revision in get_change_details) or its commit SHA-1. \"current\" is refused: a"
          + " newer patch set may have been uploaded since the change was read.";

  /**
   * The revision a review or a draft is about. "current" is resolved at the time of the call, and
   * may be a patch set uploaded after the one that was read: votes and comments would land on code
   * the caller has not seen.
   */
  static RevisionApi reviewed(GerritApi gApi, JsonObject args) throws RestApiException {
    if (args.get("revision").getAsString().equals("current")) {
      throw new BadRequestException(
          "\"revision\" must name the patch set that was reviewed (its number or commit SHA-1),"
              + " not \"current\"");
    }
    return Lookup.revision(gApi, args);
  }

  /** The arguments of one comment, shared with post_draft_comment. */
  static Schema commentFields(Schema schema) {
    return schema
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
                + " use the same path as that comment; \"revision\" must be its"
                + " \"patch_set\". The reply is placed where that comment is: \"line\""
                + " is ignored.");
  }

  /** The state asked for a comment; null lets Gerrit take the state of the thread. */
  static Boolean unresolved(JsonObject from) {
    return from.has("unresolved") ? from.get("unresolved").getAsBoolean() : null;
  }

  /** Fills comments of one revision from their arguments, and refuses misplaced ones. */
  static final class Placer {
    private final RevisionApi revision;
    private final Map<String, Integer> lines = new HashMap<>();
    private Map<String, CommentInfo> published;

    Placer(RevisionApi revision) {
      this.revision = revision;
    }

    void place(Comment comment, JsonObject from) throws RestApiException {
      comment.path = from.get("path").getAsString();
      comment.message = from.get("message").getAsString();
      comment.line = from.has("line") ? from.get("line").getAsInt() : null;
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
      } else if (comment.line != null && !comment.path.startsWith("/")) {
        // Not for pseudo-files like /COMMIT_MSG: their lines are those of a generated text.
        // Gerrit accepts any line number. A comment past the end of the file, or on a file
        // the revision deletes, would be published where nobody can read it in context.
        Integer last = lines.get(comment.path);
        if (last == null) {
          last = lines(revision, comment.path);
          lines.put(comment.path, last);
        }
        if (comment.line > last) {
          throw new BadRequestException(
              last == 0
                  ? comment.path
                      + " has no text lines in this revision (deleted or binary); omit"
                      + " \"line\" to comment on the file"
                  : comment.path
                      + " has "
                      + last
                      + " lines in this revision, not a line "
                      + comment.line
                      + "; use line numbers of the new side of the diff");
        }
      }
    }
  }

  /**
   * Number of lines of a file in the revision, 0 when the revision does not have it (a path it
   * deletes; an unknown path is refused by Gerrit afterwards) or when it is binary, by the rule of
   * get_file_content. Counted on the content: the diff counts one line more when the file ends with
   * a newline, and is refused for large files.
   */
  private static int lines(RevisionApi revision, String path) throws RestApiException {
    LineCounter counter = new LineCounter();
    try (BinaryResult content = revision.file(path).content()) {
      content.writeTo(counter);
    } catch (ResourceNotFoundException | BinaryFile e) {
      return 0;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return (int) Math.min(Integer.MAX_VALUE, counter.lines + (counter.last == '\n' ? 0 : 1));
  }

  /** Stops the read of a binary file at once: it may be large, and the answer is known. */
  private static final class BinaryFile extends IOException {
    private static final long serialVersionUID = 1L;
  }

  /** Counts lines without keeping the content. */
  private static final class LineCounter extends OutputStream {
    long lines;
    int last = '\n';
    private long seen;

    @Override
    public void write(int b) throws IOException {
      write(new byte[] {(byte) b}, 0, 1);
    }

    @Override
    public void write(byte[] bytes, int offset, int length) throws IOException {
      for (int i = offset; i < offset + length; i++) {
        if (bytes[i] == 0 && seen + i - offset < GetFileContent.BINARY_PROBE_BYTES) {
          throw new BinaryFile();
        }
        lines += bytes[i] == '\n' ? 1 : 0;
      }
      seen += length;
      last = length > 0 ? bytes[offset + length - 1] : last;
    }
  }

  /** A vote as Gerrit writes label values: "+1", "0", "-1". */
  private static String signed(int value) {
    return value > 0 ? "+" + value : Integer.toString(value);
  }
}
