package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.common.CommentInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class ListDraftComments implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  ListDraftComments(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "list_draft_comments";
  }

  @Override
  public String description() {
    return "Lists the caller's own draft comments on a change, on all its revisions: comments saved"
        + " but not published, that nobody else can see. Each has its \"id\", \"path\","
        + " \"patch_set\" and \"message\", and its \"line\" unless it is about the whole"
        + " file. publish_drafts publishes them. Long lists are paged: when \"truncated\" is"
        + " true, call again with \"start\" set to \"next_start\".";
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
    List<CommentInfo> drafts = new ArrayList<>(Lookup.change(gApi, args).draftsAsList());
    // Sorted here: paging needs a stable order and the API does not promise one.
    drafts.sort(Comparator.comparing((CommentInfo c) -> c.getUpdated()).thenComparing(c -> c.id));
    return Paging.slice(
        config, "comments", drafts, args.has("start") ? args.get("start").getAsInt() : 0, c -> c);
  }
}
