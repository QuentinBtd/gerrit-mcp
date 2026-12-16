package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.projects.ProjectApi;
import com.google.gerrit.extensions.restapi.BinaryResult;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;

final class GetBranchFileContent implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  GetBranchFileContent(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "get_branch_file_content";
  }

  @Override
  public String description() {
    return "Returns the full content of one file at the tip of a branch of a project, as "
        + "plain text: the code as it is merged, outside any change. Binary files are "
        + "refused. A file that is not valid UTF-8 starts with a \"[note: ...]\" line. Long "
        + "files are cut and end with a \"[truncated: ...]\" line.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("project", "Name of the project (\"my/project\").")
        .string("branch", "Name of the branch (\"master\").")
        .string("file_path", GetFileContent.PATH_DESCRIPTION)
        .required("project", "branch", "file_path")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String path = GetFileContent.path(args);
    ProjectApi project = Lookup.project(gApi, args);
    // By its full name Gerrit gives any ref for a branch: a patch set is not merged code.
    String branch =
        Lookup.branch(gApi, args.get("project").getAsString(), args.get("branch").getAsString())
            .ref;
    try (BinaryResult content = project.branch(branch).file(path)) {
      return GetFileContent.read(content, config.maxDiffBytes, path);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
