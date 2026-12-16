package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.BinaryResult;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;

final class GetPatch implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  GetPatch(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "get_patch";
  }

  @Override
  public String description() {
    return "Returns one revision (patch set) of a change as a single patch in \"git "
        + "format-patch\" form, as plain text: the commit message followed by the diff of "
        + "every file against the parent commit. Binary files appear as \"Binary files "
        + "differ\". Gerrit refuses a merge commit and a commit without a parent. For one "
        + "file, or a diff between two patch sets, use get_file_diff. Long patches are cut "
        + "and end with a \"[truncated: ...]\" line.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    try (BinaryResult patch = Lookup.revision(gApi, args).patch()) {
      return GetFileContent.read(patch, config.maxDiffBytes, "the patch");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
