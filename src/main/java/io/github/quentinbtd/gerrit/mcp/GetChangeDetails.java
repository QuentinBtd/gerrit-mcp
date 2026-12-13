package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.client.ListChangesOption;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.EnumSet;

final class GetChangeDetails implements Tool {
  /** Shared by every tool that takes a change. */
  static final String CHANGE_ID_DESCRIPTION =
      "Identifier of the change: its number (\"12345\"), \"project~number\" (\"my/project~12345\"),"
          + " or its Change-Id (\"I8473b95934b5732ac55d26311a706c9c2bde9940\") when that is unique."
          + " Prefer the number.";

  /**
   * Looks a change up. Every lookup failure becomes the same "not found": before visibility is
   * established, Gerrit's own messages can name a hidden project or reveal that a Change-Id exists
   * in projects the caller cannot see.
   */
  static ChangeApi find(GerritApi gApi, String changeId) throws ResourceNotFoundException {
    try {
      return gApi.changes().id(changeId);
    } catch (RestApiException e) {
      throw new ResourceNotFoundException(
          "no visible change is identified by \""
              + changeId
              + "\" (it may not exist, be hidden from you, or match several changes: use the"
              + " change number)");
    }
  }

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
    return new Schema().string("change_id", CHANGE_ID_DESCRIPTION).required("change_id").build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    return find(gApi, args.get("change_id").getAsString())
        .get(
            EnumSet.of(
                ListChangesOption.DETAILED_LABELS,
                ListChangesOption.DETAILED_ACCOUNTS,
                ListChangesOption.CURRENT_REVISION,
                ListChangesOption.CURRENT_COMMIT,
                ListChangesOption.MESSAGES));
  }
}
