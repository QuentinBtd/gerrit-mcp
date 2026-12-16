package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.projects.ProjectApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class ListBranches implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  ListBranches(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "list_branches";
  }

  @Override
  public String description() {
    return "Lists the branches of a project that the caller can see, as BranchInfo JSON "
        + "entities: \"ref\" (\"refs/heads/master\") and \"revision\", the SHA-1 of its tip. HEAD "
        + "is listed first when the caller can see it, with the name of the branch it "
        + "points to as its \"revision\". Long lists are paged: \"truncated\" and \"next_start\" "
        + "say when branches remain.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("project", "Name of the project (\"my/project\").")
        .string("match", "Keeps the branches whose name contains this text, whatever its case.")
        .integer(
            "start",
            "Number of entries to skip, to read the next page: the \"next_start\" of the previous"
                + " result. Default: 0.",
            0)
        .required("project")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    int start = args.has("start") ? args.get("start").getAsInt() : 0;
    ProjectApi.ListRefsRequest<?> request =
        Lookup.project(gApi, args).branches().withLimit(Paging.probeLimit(config)).withStart(start);
    if (args.has("match")) {
      request = request.withSubstring(args.get("match").getAsString());
    }
    return Paging.probed(config, "branches", request.get(), start);
  }
}
