package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.client.ChangeStatus;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetMergeable implements Tool {
  private final GerritApi gApi;

  @Inject
  GetMergeable(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "get_mergeable";
  }

  @Override
  public String description() {
    return "Tells whether the current patch set of an open change can be merged into its "
        + "destination branch as it is, as a MergeableInfo JSON entity: \"mergeable\" and the "
        + "\"submit_type\" of the project. A change that does not merge needs a rebase. Says "
        + "nothing about votes and other submit requirements: see get_change_details.";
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
    ChangeApi change = Lookup.change(gApi, args);
    // For anything else Gerrit answers "not mergeable" without having looked.
    if (change.get().status != ChangeStatus.NEW) {
      throw new ResourceConflictException("only an open change can be checked");
    }
    return change.current().mergeable();
  }
}
