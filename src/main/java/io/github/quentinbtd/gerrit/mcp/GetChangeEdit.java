package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeEditApi;
import com.google.gerrit.extensions.client.ChangeEditDetailOption;
import com.google.gerrit.extensions.common.EditInfo;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.Optional;

final class GetChangeEdit implements Tool {
  private final GerritApi gApi;

  @Inject
  GetChangeEdit(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "get_change_edit";
  }

  @Override
  public String description() {
    return "Returns the caller's change edit on a change, \"exists\" says whether there is "
        + "one, and \"edit\" holds it as an EditInfo JSON entity: the commit of the edit, the "
        + "patch set it is based on (\"base_patch_set_number\") and the \"files\" it changes "
        + "compared with that patch set, deletions included (status \"D\"). A change edit is "
        + "the caller's own unpublished draft of a new patch set: Gerrit does not show it "
        + "to other users until publish_edit, but it is not secret: users who may view "
        + "private changes, or who can read every ref of the project, can fetch it with "
        + "git. Read it before publish_edit: the edit may hold changes made earlier in the "
        + "Gerrit UI.";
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
    ChangeEditApi api = Lookup.change(gApi, args).edit();
    Optional<EditInfo> edit = api.get();
    if (edit.isPresent()) {
      // Against the patch set being edited: against its parent, a file the change adds and
      // the edit deletes would not show at all.
      edit =
          api.detail()
              .withOption(ChangeEditDetailOption.LIST_FILES)
              .withBase(Integer.toString(edit.get().basePatchSetNumber))
              .get();
    }
    JsonObject result = new JsonObject();
    result.addProperty("exists", edit.isPresent());
    if (edit.isPresent()) {
      result.add("edit", GSON.toJsonTree(edit.get()));
    }
    return result;
  }
}
