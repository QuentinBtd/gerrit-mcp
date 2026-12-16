package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.projects.ProjectApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class ListTags implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  ListTags(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "list_tags";
  }

  @Override
  public String description() {
    return "Lists the tags of a project that the caller can see, as TagInfo JSON entities: "
        + "\"ref\" (\"refs/tags/v1.0\"), \"revision\" and, for an annotated tag, its message and "
        + "tagger. Long lists are paged: \"truncated\" and \"next_start\" say when tags remain.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("project", "Name of the project (\"my/project\").")
        .string("match", "Keeps the tags whose name contains this text, whatever its case.")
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
        Lookup.project(gApi, args).tags().withLimit(Paging.probeLimit(config)).withStart(start);
    if (args.has("match")) {
      request = request.withSubstring(args.get("match").getAsString());
    }
    return Paging.probed(config, "tags", request.get(), start);
  }
}
