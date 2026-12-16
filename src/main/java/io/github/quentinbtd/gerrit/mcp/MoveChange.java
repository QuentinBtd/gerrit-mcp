package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.MoveInput;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class MoveChange implements Tool {
  private final GerritApi gApi;

  @Inject
  MoveChange(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "move_change";
  }

  @Override
  public String description() {
    return "Moves an open change to another destination branch of its project, keeping its "
        + "patch sets. Votes on labels that do not copy are removed. Needs the right to "
        + "abandon the change and to upload to the new branch. Returns the new branch.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("destination", "Name of the new destination branch (\"stable-1.0\").")
        .string("message", "Why the change is moved, published on the change.")
        .required("change_id", "destination")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    MoveInput input = new MoveInput();
    input.destinationBranch = args.get("destination").getAsString();
    if (args.has("message")) {
      input.message = args.get("message").getAsString();
    }
    Lookup.change(gApi, args).move(input);

    JsonObject result = new JsonObject();
    result.addProperty("branch", Lookup.change(gApi, args).get().branch);
    return result;
  }
}
