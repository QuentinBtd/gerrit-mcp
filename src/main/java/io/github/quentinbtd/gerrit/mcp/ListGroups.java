package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.groups.Groups;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class ListGroups implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  ListGroups(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "list_groups";
  }

  @Override
  public String description() {
    return "Lists the groups the caller can see, as GroupInfo JSON entities: \"name\", \"id\" "
        + "(the UUID), description and owner. Long lists are paged with \"next_start\".";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("match", "Keeps the groups whose name contains this text, whatever its case.")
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
    Groups.ListRequest request =
        gApi.groups().list().withLimit(Paging.probeLimit(config)).withStart(start);
    if (args.has("match")) {
      request = request.withSubstring(args.get("match").getAsString());
    }
    return Paging.probed(config, "groups", request.get(), start);
  }
}
