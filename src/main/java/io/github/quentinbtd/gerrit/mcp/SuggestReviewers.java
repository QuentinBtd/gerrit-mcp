package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.common.SuggestedReviewerInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.List;

final class SuggestReviewers implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  SuggestReviewers(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "suggest_reviewers";
  }

  @Override
  public String description() {
    return "Suggests reviewers for a change, as the reviewer field of the Gerrit UI does: accounts"
        + " and groups the caller can see that match \"query\", or without a query the ones"
        + " Gerrit ranks first for this change. Each entry has an \"account\" or a"
        + " \"group\". add_reviewer takes accounts only: pass the \"_account_id\" of the"
        + " account";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("query", "Start of a name, username or email (\"jane\").")
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    List<SuggestedReviewerInfo> found =
        Lookup.change(gApi, args)
            .suggestReviewers(args.has("query") ? args.get("query").getAsString() : "")
            .withLimit(config.maxResults)
            .get();
    JsonObject result = new JsonObject();
    result.add("reviewers", GSON.toJsonTree(found));
    return result;
  }
}
