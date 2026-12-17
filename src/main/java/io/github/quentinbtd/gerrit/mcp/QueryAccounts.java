package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.client.ListAccountsOption;
import com.google.gerrit.extensions.common.AccountInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.List;

final class QueryAccounts implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  QueryAccounts(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "query_accounts";
  }

  @Override
  public String description() {
    return "Searches the accounts the caller can see with a Gerrit account query, as "
        + "AccountInfo JSON entities (\"_account_id\", name, email, username). Operators "
        + "include \"name:\", \"email:\", \"username:\", \"is:active\" and \"cansee:<change>\"; a "
        + "bare word matches names and emails. Long results are paged with \"next_start\".";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("query", "The account query (\"name:jane\", \"email:jane@example.com\").")
        .integer(
            "start",
            "Number of entries to skip, to read the next page: the \"next_start\" of the previous"
                + " result. Default: 0.",
            0)
        .required("query")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    int start = args.has("start") ? args.get("start").getAsInt() : 0;
    for (int limit = config.maxResults; ; ) {
      List<AccountInfo> found =
          gApi.accounts()
              .query(args.get("query").getAsString())
              .withLimit(limit)
              .withStart(start)
              .withOption(ListAccountsOption.DETAILS)
              .get();
      // Gerrit flags the last account of a page when more accounts match the query.
      boolean more =
          !found.isEmpty() && Boolean.TRUE.equals(found.get(found.size() - 1)._moreAccounts);
      JsonObject page = Paging.page(config, "accounts", found, start, more);
      int kept = page.getAsJsonArray("accounts").size();
      if (kept == found.size()) {
        return page;
      }
      // Gerrit sorts each page by name after it took it from the index: a page cut short
      // here is not the start of what "start" counts. Ask again for what fits.
      limit = kept;
    }
  }
}
