package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.client.DiffPreferencesInfo.Whitespace;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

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
        + " text: a unified diff with three lines of context, whose \"@@ -a,b +c,d @@\" hunk"
        + " headers give line numbers in the old and new file. The revision is compared with"
        + " its parent commit, or for a merge commit with the automatic merge of its parents."
        + " The path must be exactly one of the paths listed by list_change_files"
        + " (\"/COMMIT_MSG\" gives the diff of the commit message). Long diffs are cut and end"
        + " with a \"[truncated: ...]\" line.";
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
    // Without this check an unmodified file would load its whole content to render nothing.
    if (!revision.files().containsKey(path)) {
      throw new ResourceNotFoundException(
          "the revision does not modify a file with this path; see list_change_files");
    }
    // Exact comparison: a reviewer must see indentation changes.
    return UnifiedDiff.render(
        revision.file(path).diffRequest().withWhitespace(Whitespace.IGNORE_NONE).get());
  }
}
