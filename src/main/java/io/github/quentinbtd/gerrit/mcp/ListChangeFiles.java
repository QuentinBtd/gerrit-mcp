package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.common.FileInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class ListChangeFiles implements Tool {
  static final String START_DESCRIPTION = "Number of entries to skip, for paging. Default 0.";

  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  ListChangeFiles(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "list_change_files";
  }

  @Override
  public String description() {
    return "Lists the files modified by one revision (patch set) of a change, compared with its"
        + " parent commit, sorted by path. Each entry is a FileInfo JSON entity plus its"
        + " \"path\": \"status\" is \"A\" (added), \"D\" (deleted), \"R\" (renamed, see"
        + " \"old_path\"), \"C\" (copied) or \"W\" (rewritten) and is absent for a modified"
        + " file; \"lines_inserted\" and \"lines_deleted\" count changed lines. The pseudo-file"
        + " \"/COMMIT_MSG\" is the commit message. When more files exist than were returned, the"
        + " result has \"truncated\": true and \"next_start\": pass that value as start.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .integer("start", START_DESCRIPTION, 0)
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    List<JsonObject> files = new ArrayList<>();
    // Sorted here: paging needs a stable order and the API does not promise one.
    Map<String, FileInfo> sorted = new TreeMap<>(Lookup.revision(gApi, args).files());
    for (Map.Entry<String, FileInfo> file : sorted.entrySet()) {
      JsonObject entry = new JsonObject();
      entry.addProperty("path", file.getKey());
      GSON.toJsonTree(file.getValue())
          .getAsJsonObject()
          .entrySet()
          .forEach(e -> entry.add(e.getKey(), e.getValue()));
      files.add(entry);
    }
    return Paging.slice(
        config, "files", files, args.has("start") ? args.get("start").getAsInt() : 0);
  }
}
