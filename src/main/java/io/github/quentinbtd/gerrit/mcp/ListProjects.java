package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.projects.Projects;
import com.google.gerrit.extensions.common.ProjectInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.List;

final class ListProjects implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  ListProjects(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "list_projects";
  }

  @Override
  public String description() {
    return "Lists the projects (repositories) the caller can see, sorted by name, as "
        + "ProjectInfo JSON entities with their description and state. Long lists are "
        + "paged: \"truncated\" and \"next_start\" say when projects remain.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string(
            "match",
            "Keeps the projects whose name contains this text, whatever its case (\"backend\").")
        .integer(
            "start",
            "Number of entries to skip, to read the next page: the \"next_start\" of the previous"
                + " result. Default: 0.",
            0)
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    int start = args.has("start") ? args.get("start").getAsInt() : 0;
    Projects.ListRequest request =
        gApi.projects()
            .list()
            .withDescription(true)
            .withLimit(Paging.probeLimit(config))
            .withStart(start);
    if (args.has("match")) {
      request = request.withSubstring(args.get("match").getAsString());
    }
    List<ProjectInfo> found = request.get();
    // Gerrit may stop before the limit it was given, and flags the last project then.
    if (!found.isEmpty() && Boolean.TRUE.equals(found.get(found.size() - 1)._moreProjects)) {
      return Paging.page(
          config,
          "projects",
          found.subList(0, Math.min(found.size(), config.maxResults)),
          start,
          true);
    }
    return Paging.probed(config, "projects", found, start);
  }
}
