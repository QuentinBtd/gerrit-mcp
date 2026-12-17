package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.projects.ProjectApi;
import com.google.gerrit.extensions.restapi.AuthException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetProjectConfig implements Tool {
  private final GerritApi gApi;

  @Inject
  GetProjectConfig(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "get_project_config";
  }

  @Override
  public String description() {
    return "Returns how a project is set up for review: its ConfigInfo JSON entity in "
        + "\"config\" (description, state, submit type, whether a Change-Id or a sign-off is "
        + "required...) and, when the caller may read the project's configuration, its "
        + "\"labels\" (the votes that exist and their values) and \"submit_requirements\", "
        + "inherited ones included.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("project", "Name of the project (\"my/project\").")
        .required("project")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    ProjectApi project = Lookup.project(gApi, args);
    JsonObject result = new JsonObject();
    result.add("config", GSON.toJsonTree(project.config()));
    try {
      result.add("labels", GSON.toJsonTree(project.labels().withInherited(true).get()));
      result.add(
          "submit_requirements",
          GSON.toJsonTree(project.submitRequirements().withInherited(true).get()));
    } catch (AuthException e) {
      // Reading them takes access to the project's configuration; the rest is still useful.
    }
    return result;
  }
}
