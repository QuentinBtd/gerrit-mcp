package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.BinaryResult;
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
    return "Returns the changes one revision (patch set) of a change makes to one file, as a"
        + " unified diff in git format: the \"@@ -a,b +c,d @@\" hunk headers give line numbers in"
        + " the old and new file. The revision is compared with its parent commit (the first"
        + " parent for a merge commit). Long diffs are cut and end with a \"[truncated: ...]\""
        + " line. Use list_change_files to find paths and get_file_content for the whole file.";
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
    try (BinaryResult patch =
        Lookup.revision(gApi, args).patch(args.get("file_path").getAsString())) {
      return patch.asString();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
