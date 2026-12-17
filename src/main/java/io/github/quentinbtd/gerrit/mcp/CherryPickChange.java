package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.CherryPickInput;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.common.ChangeInfo;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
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
        + "same project: creates a new open change there, owned by the caller, or, without "
        + "\"message\", a new patch set when an open change with the same Change-Id already "
        + "exists on that branch; that change then also takes the work-in-progress state of "
        + "the source and, when the source has a topic, the topic \"<topic>-<branch>\". "
        + "Gerrit notifies as for any new change. The new change is not private and a "
        + "private change is refused: its content would become visible to everyone who "
        + "reads the destination branch. Fails on a conflict. Needs the right to upload "
        + "changes for review on the destination branch. Returns the resulting change as a "
        + "ChangeInfo JSON entity.";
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
            "Commit message of the new change, without a Change-Id footer: it gets a new "
                + "Change-Id, so a new change is always created. Default: the message of the "
                + "cherry-picked commit, with its Change-Id.")
        .required("change_id", "destination")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    ChangeInfo source = Lookup.change(gApi, args).get();
    if (Boolean.TRUE.equals(source.isPrivate)) {
      throw new ResourceConflictException(
          "the change is private and its cherry-pick would not be; make it public first");
    }
    CherryPickInput input = new CherryPickInput();
    input.destination =
        Lookup.branch(gApi, source.project, args.get("destination").getAsString()).ref;
    // Onto its own branch, Gerrit would put the picked patch set back as the latest one.
    if (input.destination.equals("refs/heads/" + source.branch)) {
      throw new BadRequestException("the change is on that branch already");
    }
    if (args.has("message")) {
      CreateChange.checkMessage("message", args.get("message").getAsString());
      input.message = args.get("message").getAsString();
    }
    RevisionApi revision = Lookup.revision(gApi, args);
    // Gerrit also takes the caller's unpublished change edit for a revision.
    if (!source.revisions.containsKey(revision.commit(false).commit)) {
      throw new ResourceNotFoundException("the change has no such published revision");
    }
    try {
      return revision.cherryPickAsInfo(input);
    } catch (BadRequestException | ResourceConflictException e) {
      // That message gives the number and status of a change the caller may not see.
      if (e.getMessage().contains("existing change")) {
        throw new ResourceConflictException(
            "a closed change with the same Change-Id exists on " + input.destination);
      }
      throw e;
    }
  }
}
