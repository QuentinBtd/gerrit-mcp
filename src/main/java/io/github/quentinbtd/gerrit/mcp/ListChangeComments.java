package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.common.CommentInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class ListChangeComments implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  ListChangeComments(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "list_change_comments";
  }

  @Override
  public String description() {
    return "Lists the published inline comments of a change, on all its revisions (patch sets),"
        + " ordered by date. Each comment has its \"path\", \"patch_set\", \"author\" and"
        + " \"message\", and a \"line\" or \"range\" unless it is about the whole file. A reply"
        + " names its parent in \"in_reply_to\". \"unresolved\" is what that comment set: a"
        + " thread is unresolved when its latest comment says so, so read the replies, on every"
        + " page. Draft comments are not included; review messages without a file location are"
        + " in get_change_details. Long lists are paged: when \"truncated\" is true, call again"
        + " with \"start\" set to \"next_start\".";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .integer("start", ListChangeFiles.START_DESCRIPTION, 0)
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    List<CommentInfo> comments =
        new ArrayList<>(Lookup.change(gApi, args).commentsRequest().getAsList());
    // Sorted here: paging needs a stable order and the API does not promise one.
    comments.sort(Comparator.comparing((CommentInfo c) -> c.getUpdated()).thenComparing(c -> c.id));
    return Paging.slice(
        config, "comments", comments, args.has("start") ? args.get("start").getAsInt() : 0, c -> c);
  }
}
