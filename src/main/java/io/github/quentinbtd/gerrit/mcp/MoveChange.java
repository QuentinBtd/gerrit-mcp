package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.api.changes.MoveInput;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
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
        + "patch sets. Unless the change is private, whoever can read the new branch then "
        + "sees it with its whole history. Gerrit removes the votes of the change; only the "
        + "lowest vote of a label that blocks submission by its own function is kept. Needs "
        + "the right to abandon the change and to upload to the new branch. Returns the new "
        + "branch.";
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
    ChangeApi change = Lookup.change(gApi, args);
    // An existing branch the caller can see: Gerrit would also move the change to one that is
    // hidden from them, or take any Git revision expression.
    String branch =
        Lookup.branch(gApi, change.get().project, args.get("destination").getAsString()).ref;
    MoveInput input = new MoveInput();
    input.destinationBranch = branch;
    if (args.has("message")) {
      input.message = args.get("message").getAsString();
    }
    try {
      change.move(input);
    } catch (ResourceConflictException e) {
      // Gerrit's message can tell of a change on that branch that the caller cannot see.
      throw new ResourceConflictException(
          "the change cannot be moved to "
              + branch
              + ": it may be closed, on that branch already, contained in it already, or a"
              + " change with the same Change-Id may exist there");
    }

    JsonObject result = new JsonObject();
    result.addProperty("branch", branch);
    return result;
  }
}
