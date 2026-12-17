package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.common.ChangeInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gerrit.extensions.restapi.Url;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class StarChange implements Tool {
  private final GerritApi gApi;

  @Inject
  StarChange(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "star_change";
  }

  @Override
  public String description() {
    return "Stars a change for the caller, or removes the star. Starred changes are found "
        + "with the query \"is:starred\" and the caller is notified of their updates by "
        + "email. Nobody else sees the star. Returns the new state.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .bool("starred", "true to star the change, false to remove the star.")
        .required("change_id", "starred")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    ChangeInfo change = Lookup.change(gApi, args).get();
    // Named by project and number again: the number alone could be another project's change.
    String id = Url.encode(change.project) + "~" + change._number;
    boolean value = args.get("starred").getAsBoolean();
    if (value) {
      gApi.accounts().self().starChange(id);
    } else {
      gApi.accounts().self().unstarChange(id);
    }

    JsonObject result = new JsonObject();
    result.addProperty("starred", value);
    return result;
  }
}
