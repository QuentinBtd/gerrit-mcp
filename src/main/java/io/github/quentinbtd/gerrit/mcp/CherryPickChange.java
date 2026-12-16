package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.CherryPickInput;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class CherryPickChange implements Tool {
  private final GerritApi gApi;

  @Inject
  CherryPickChange(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "cherry_pick_change";
  }

  @Override
  public String description() {
    return "Cherry-picks one revision (patch set) of a change onto another branch of the "
        + "same project: creates a new open change there, owned by the caller, or a new "
        + "patch set when an open change with the same Change-Id already exists on that "
        + "branch. Gerrit notifies as for any new change. Fails on a conflict. Needs the "
        + "right to upload changes for review on the destination branch. Returns the "
        + "resulting change as a ChangeInfo JSON entity.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .string("destination", "Name of the branch to cherry-pick onto (\"stable-1.0\").")
        .string(
            "message",
            "Commit message of the new change, without a Change-Id footer. Default: the "
                + "message of the cherry-picked commit.")
        .required("change_id", "destination")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    CherryPickInput input = new CherryPickInput();
    input.destination = args.get("destination").getAsString();
    if (args.has("message")) {
      CreateChange.checkMessage("message", args.get("message").getAsString());
      input.message = args.get("message").getAsString();
    }
    return Lookup.revision(gApi, args).cherryPickAsInfo(input);
  }
}
