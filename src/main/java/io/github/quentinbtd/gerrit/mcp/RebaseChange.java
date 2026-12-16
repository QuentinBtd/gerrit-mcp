package io.github.quentinbtd.gerrit.mcp;

import com.google.common.primitives.Ints;
import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.RebaseInput;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class RebaseChange implements Tool {
  private final GerritApi gApi;

  @Inject
  RebaseChange(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "rebase_change";
  }

  @Override
  public String description() {
    return "Rebases the current patch set of an open change, which creates a new patch set: "
        + "onto the tip of its destination branch, onto the new patch set of the change it "
        + "depends on, or onto \"base\". Fails on a conflict unless \"allow_conflicts\" is "
        + "true, in which case the files are written with conflict markers and the result "
        + "says \"contains_git_conflicts\". Needs the right to rebase: change owners and "
        + "submitters usually have it. Returns the change as a ChangeInfo JSON entity.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string(
            "base",
            "Commit to rebase onto: the full SHA-1 of a patch set of another change of the "
                + "project, or of a commit of the destination branch. Default: the tip of the "
                + "destination branch, or the latest patch set of the parent change.")
        .bool(
            "allow_conflicts",
            "true to rebase even when files conflict, leaving conflict markers in them. Default:"
                + " false.")
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    RebaseInput input = new RebaseInput();
    if (args.has("base")) {
      input.base = args.get("base").getAsString();
      // A change number here could name a change of another project on some servers.
      // Even shaped like a SHA-1, digits that make a number are one to Gerrit.
      if (!input.base.matches("[0-9a-f]{40}") || Ints.tryParse(input.base) != null) {
        throw new BadRequestException(
            "\"base\" must be a full commit SHA-1 (40 hexadecimal digits)");
      }
    }
    input.allowConflicts =
        args.has("allow_conflicts") && args.get("allow_conflicts").getAsBoolean();
    return Lookup.change(gApi, args).current().rebaseAsInfo(input);
  }
}
