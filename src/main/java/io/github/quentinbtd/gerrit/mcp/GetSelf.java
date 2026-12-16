package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetSelf implements Tool {
  private final GerritApi gApi;

  @Inject
  GetSelf(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "get_self";
  }

  @Override
  public String description() {
    return "Returns the account these tools act as (the caller), as an AccountInfo JSON "
        + "entity: \"_account_id\", name, email and username. Tells whose changes, drafts and "
        + "votes are the caller's own.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema().build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    return gApi.accounts().self().get();
  }
}
