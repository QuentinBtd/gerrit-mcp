package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.SubmittedTogetherInfo;
import com.google.gerrit.extensions.api.changes.SubmittedTogetherOption;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.EnumSet;

final class ChangesSubmittedTogether implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  ChangesSubmittedTogether(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "changes_submitted_together";
  }

  @Override
  public String description() {
    return "Lists the changes that would be submitted together with a change: itself and,"
        + " depending on how the project submits, the open changes it depends on; on servers"
        + " configured so, also those with the same topic. The"
        + " list is empty when the change would be submitted alone."
        + " \"non_visible_changes\" counts those the caller cannot see. Long lists are paged:"
        + " when \"truncated\" is true, call again with \"start\" set to \"next_start\".";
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
    SubmittedTogetherInfo together =
        Lookup.change(gApi, args)
            .submittedTogether(EnumSet.of(SubmittedTogetherOption.NON_VISIBLE_CHANGES));
    JsonObject page =
        Paging.slice(
            config,
            "changes",
            together.changes,
            args.has("start") ? args.get("start").getAsInt() : 0,
            change -> change);
    page.addProperty("non_visible_changes", together.nonVisibleChanges);
    return page;
  }
}
