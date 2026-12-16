package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetIncludedIn implements Tool {
  private final GerritApi gApi;

  @Inject
  GetIncludedIn(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "get_included_in";
  }

  @Override
  public String description() {
    return "Lists the branches and tags that contain a merged change, as an IncludedInInfo "
        + "JSON entity (\"branches\", \"tags\"): tells which releases have it. Both are empty "
        + "for a change that is not merged.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    return Lookup.change(gApi, args).includedIn();
  }
}
