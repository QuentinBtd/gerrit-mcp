package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.BinaryResult;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;

final class GetFileDiff implements Tool {
  static final String FILE_PATH_DESCRIPTION =
      "Path of the file in the repository, as returned by list_change_files"
          + " (\"src/main/App.java\").";

  private final GerritApi gApi;

  @Inject
  GetFileDiff(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "get_file_diff";
  }

  @Override
  public String description() {
    return "Returns the changes one revision (patch set) of a change makes to one file, as plain"
        + " text: a unified diff in git format, whose \"@@ -a,b +c,d @@\" hunk headers give line"
        + " numbers in the old and new file. The revision is compared with its parent commit;"
        + " merge commits are not supported and fail with a conflict. The path must be exactly"
        + " one of the files listed by list_change_files. Long diffs are cut and end with a"
        + " \"[truncated: ...]\" line.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("file_path", FILE_PATH_DESCRIPTION)
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .required("change_id", "file_path")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    RevisionApi revision = Lookup.revision(gApi, args);
    String path = args.get("file_path").getAsString();
    if (path.startsWith("/")) {
      throw new BadRequestException(
          path + " is a pseudo-file without a diff; use get_commit_message for the commit message");
    }
    // Gerrit would treat the path as a filter matching a whole directory: accept only the exact
    // path of a modified file. This also keeps arbitrary input away from the path filter.
    if (!revision.files().containsKey(path)) {
      throw new ResourceNotFoundException(
          "the revision does not modify a file with this path; see list_change_files");
    }
    // shortcut: RevisionApi.patch refuses merge commits, convert FileApi.diff() if they matter.
    try (BinaryResult patch = revision.patch(path)) {
      return patch.asString();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
