package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.common.FileInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.ArrayList;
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
    return "Lists the files modified by one revision (patch set) of a change, sorted by path. The"
        + " revision is compared with its parent commit, or for a merge commit with the"
        + " automatic merge of its parents (so only conflict resolutions and extra edits"
        + " show). Each entry is a FileInfo JSON entity plus its \"path\": \"status\" is"
        + " \"A\" (added), \"D\" (deleted), \"R\" (renamed, see \"old_path\"), \"C\""
        + " (copied) or \"W\" (rewritten) and is absent for a modified file;"
        + " \"lines_inserted\" and \"lines_deleted\" count changed lines. The pseudo-file"
        + " \"/COMMIT_MSG\" is the commit message. When more files exist than were returned,"
        + " the result has \"truncated\": true and \"next_start\": pass that value as start,"
        + " with an explicit revision so that a new patch set cannot shift the pages.";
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
    // Sorted here: paging needs a stable order and the API does not promise one.
    Map<String, FileInfo> files = new TreeMap<>(Lookup.revision(gApi, args).files());
    return Paging.slice(
        config,
        "files",
        new ArrayList<>(files.entrySet()),
        args.has("start") ? args.get("start").getAsInt() : 0,
        file -> {
          JsonObject entry = new JsonObject();
          entry.addProperty("path", file.getKey());
          entry.asMap().putAll(GSON.toJsonTree(file.getValue()).getAsJsonObject().asMap());
          return entry;
        });
  }
}
