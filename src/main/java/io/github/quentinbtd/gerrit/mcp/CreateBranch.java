package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.projects.BranchApi;
import com.google.gerrit.extensions.api.projects.BranchInput;
import com.google.gerrit.extensions.api.projects.ProjectApi;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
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
        + "when the branch exists. Returns the name of the created branch; see "
        + "list_branches for its commit.";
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
            "What the branch starts from, which the caller must be able to see: a full commit"
                + " SHA-1, or the name of a branch or of a tag (a short name is a branch before a"
                + " tag; \"refs/heads/...\" and \"refs/tags/...\" say which). Default: the HEAD of"
                + " the project.")
        .required("project", "branch")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    ProjectApi project = Lookup.project(gApi, args);
    Lookup.refName("branch", args);
    BranchInput input = new BranchInput();
    input.revision = Lookup.commit(project, args);
    String branch = args.get("branch").getAsString();
    try {
      // Not read back: the caller may create a branch they cannot read.
      BranchApi unused = project.branch(branch).create(input);
    } catch (ResourceConflictException e) {
      // Gerrit's message names the branches in the way, hidden ones included.
      throw new ResourceConflictException(
          "the branch exists, or its name is the start or the continuation of another"
              + " branch's name");
    }
    JsonObject result = new JsonObject();
    result.addProperty("created", branch);
    return result;
  }
}
