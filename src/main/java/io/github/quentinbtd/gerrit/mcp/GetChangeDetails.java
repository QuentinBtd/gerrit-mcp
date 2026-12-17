package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.client.ListChangesOption;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.EnumSet;

final class GetChangeDetails implements Tool {
  private final GerritApi gApi;

  @Inject
  GetChangeDetails(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "get_change_details";
  }

  @Override
  public String description() {
    return "Returns one Gerrit change as a ChangeInfo JSON entity: project, branch, subject,"
        + " status, owner, reviewers, labels with every vote, the current revision (patch"
        + " set) with its commit and full commit message, and the change messages (review"
        + " history). Fails with \"Not found\" when the change does not exist or is not"
        + " visible to the calling user.";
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
    return Lookup.change(gApi, args)
        .get(
            EnumSet.of(
                ListChangesOption.DETAILED_LABELS,
                ListChangesOption.DETAILED_ACCOUNTS,
                ListChangesOption.CURRENT_REVISION,
                ListChangesOption.CURRENT_COMMIT,
                ListChangesOption.MESSAGES));
  }
}
