package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetFileBlame implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  GetFileBlame(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "get_file_blame";
  }

  @Override
  public String description() {
    return "Returns who last changed each line of one file as it is in one revision (patch "
        + "set) of a change: a list of BlameInfo JSON entities, each with the \"author\", "
        + "commit \"id\", \"time\" (seconds since 1970), \"commit_msg\" and the line \"ranges\" "
        + "(1-based, inclusive) that commit wrote. Long lists are paged with \"next_start\".";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("file_path", GetFileContent.PATH_DESCRIPTION)
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .integer(
            "start",
            "Number of entries to skip, to read the next page: the \"next_start\" of the previous"
                + " result. Default: 0.",
            0)
        .required("change_id", "file_path")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    int start = args.has("start") ? args.get("start").getAsInt() : 0;
    return Paging.slice(
        config,
        "blame",
        Lookup.revision(gApi, args).file(GetFileContent.path(args)).blameRequest().get(),
        start,
        entry -> entry);
  }
}
