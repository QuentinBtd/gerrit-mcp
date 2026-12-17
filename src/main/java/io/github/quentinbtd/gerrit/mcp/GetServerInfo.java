package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetServerInfo implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  GetServerInfo(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "get_server_info";
  }

  @Override
  public String description() {
    return "Returns the version of the Gerrit server and the limits of these tools: whether "
        + "the tools that change something are enabled (\"write_tools\"), the most entries "
        + "one page of a paged list holds (\"max_results\") and the most bytes a text result "
        + "returns (\"max_bytes\").";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema().build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    JsonObject result = new JsonObject();
    result.addProperty("gerrit_version", gApi.config().server().getVersion());
    result.addProperty("write_tools", config.writeTools);
    result.addProperty("max_results", config.maxResults);
    result.addProperty("max_bytes", config.maxDiffBytes);
    return result;
  }
}
