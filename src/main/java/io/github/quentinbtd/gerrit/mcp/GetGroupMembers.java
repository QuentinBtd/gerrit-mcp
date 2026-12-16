package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetGroupMembers implements Tool {
  private final GerritApi gApi;
  private final McpConfig config;

  @Inject
  GetGroupMembers(GerritApi gApi, McpConfig config) {
    this.gApi = gApi;
    this.config = config;
  }

  @Override
  public String name() {
    return "get_group_members";
  }

  @Override
  public String description() {
    return "Lists the accounts that are direct members of a group, as AccountInfo JSON "
        + "entities. Members of the groups it includes are not listed. Works for the groups "
        + "Gerrit stores itself, not for external ones such as LDAP groups. Long lists are "
        + "paged with \"next_start\".";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string(
            "group",
            "The group: its UUID (the \"id\" from list_groups) or its exact name "
                + "(\"Administrators\").")
        .integer(
            "start",
            "Number of entries to skip, to read the next page: the \"next_start\" of the previous"
                + " result. Default: 0.",
            0)
        .required("group")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    int start = args.has("start") ? args.get("start").getAsInt() : 0;
    return Paging.slice(
        config,
        "members",
        gApi.groups().id(args.get("group").getAsString()).members(),
        start,
        member -> member);
  }
}
