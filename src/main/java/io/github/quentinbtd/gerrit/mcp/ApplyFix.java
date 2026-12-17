package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.client.Comment;
import com.google.gerrit.extensions.common.ApplyProvidedFixInput;
import com.google.gerrit.extensions.common.FixReplacementInfo;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class ApplyFix implements Tool {
  private final GerritApi gApi;

  @Inject
  ApplyFix(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "apply_fix";
  }

  @Override
  public String description() {
    return "Replaces ranges of text in files of one revision (patch set) of an open change "
        + "and stores the result in the caller's change edit, creating it when it does not "
        + "exist: a way to change a few lines without sending whole files. The revision "
        + "must be the current patch set. Ranges of one file must not overlap. Gerrit "
        + "rewrites each file it touches as UTF-8: do not use this on a file in another "
        + "encoding. A change edit is the caller's own unpublished draft of a new patch "
        + "set: Gerrit does not show it to other users until publish_edit, but it is not "
        + "secret: users who may view private changes, or who can read every ref of the "
        + "project, can fetch it with git. Returns the edit as an EditInfo JSON entity.";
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
        .objects(
            "replacements",
            "The replacements to make.",
            new Schema()
                .string("file_path", GetFileContent.PATH_DESCRIPTION)
                .integer("start_line", "First line of the range to replace, 1-based.", 1)
                .integer(
                    "start_character",
                    "Position in that line where the range starts, 0-based: 0 is before its first"
                        + " character. Positions count UTF-16 code units: a character outside the"
                        + " Basic Multilingual Plane, like most emoji, counts for two.",
                    0)
                .integer("end_line", "Last line of the range, 1-based.", 1)
                .integer(
                    "end_character",
                    "Position in the last line where the range ends, 0-based and exclusive. A range"
                        + " that starts and ends at the same place inserts text there.",
                    0)
                .text(
                    "replacement",
                    "The text to put in place of the range; empty to delete the range.")
                .required(
                    "file_path",
                    "start_line",
                    "start_character",
                    "end_line",
                    "end_character",
                    "replacement"))
        .required("change_id", "revision", "replacements")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    ApplyProvidedFixInput input = new ApplyProvidedFixInput();
    input.fixReplacementInfos = new ArrayList<>();
    for (JsonElement element : args.getAsJsonArray("replacements")) {
      JsonObject replacement = element.getAsJsonObject();
      FixReplacementInfo fix = new FixReplacementInfo();
      fix.path = GetFileContent.path(replacement);
      fix.range = new Comment.Range();
      fix.range.startLine = replacement.get("start_line").getAsInt();
      fix.range.startCharacter = replacement.get("start_character").getAsInt();
      fix.range.endLine = replacement.get("end_line").getAsInt();
      fix.range.endCharacter = replacement.get("end_character").getAsInt();
      fix.replacement = replacement.get("replacement").getAsString();
      input.fixReplacementInfos.add(fix);
    }
    if (input.fixReplacementInfos.isEmpty()) {
      throw new BadRequestException("\"replacements\" must not be empty");
    }
    // Gerrit applies ranges that go backwards or overlap without complaint, to other lines.
    List<FixReplacementInfo> sorted = new ArrayList<>(input.fixReplacementInfos);
    sorted.sort(
        Comparator.comparing((FixReplacementInfo fix) -> fix.path)
            .thenComparingInt(fix -> fix.range.startLine)
            .thenComparingInt(fix -> fix.range.startCharacter)
            .thenComparingInt(fix -> fix.range.endLine)
            .thenComparingInt(fix -> fix.range.endCharacter));
    FixReplacementInfo previous = null;
    for (FixReplacementInfo fix : sorted) {
      Comment.Range range = fix.range;
      if (range.endLine < range.startLine
          || (range.endLine == range.startLine && range.endCharacter < range.startCharacter)) {
        throw new BadRequestException("a range ends before it starts");
      }
      if (previous != null
          && previous.path.equals(fix.path)
          && (range.startLine < previous.range.endLine
              || (range.startLine == previous.range.endLine
                  && range.startCharacter < previous.range.endCharacter))) {
        throw new BadRequestException("ranges of one file must not overlap");
      }
      previous = fix;
    }
    RevisionApi revision = PostReviewComment.reviewed(gApi, args);
    // Gerrit checks this itself only when it creates the edit, not when one exists.
    if (!revision.commit(false).commit.equals(Lookup.change(gApi, args).get().currentRevision)) {
      throw new ResourceConflictException(
          "\"revision\" is not the current patch set of the change");
    }
    return revision.applyFix(input);
  }
}
