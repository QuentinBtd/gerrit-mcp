package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.projects.BranchInput;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class CreateBranch implements Tool {
  private final GerritApi gApi;

  @Inject
  CreateBranch(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "create_branch";
  }

  @Override
  public String description() {
    return "Creates a branch in a project. Needs the right to create references there. Fails "
        + "when the branch exists. Returns the branch as a BranchInfo JSON entity.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("project", "Name of the project (\"my/project\").")
        .string("branch", "Name of the new branch (\"stable-1.0\").")
        .string(
            "revision",
            "What the branch starts from: a commit SHA-1, a branch or a tag. Default: the "
                + "HEAD of the project.")
        .required("project", "branch")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    BranchInput input = new BranchInput();
    if (args.has("revision")) {
      input.revision = args.get("revision").getAsString();
    }
    return Lookup.project(gApi, args).branch(args.get("branch").getAsString()).create(input).get();
  }
}
