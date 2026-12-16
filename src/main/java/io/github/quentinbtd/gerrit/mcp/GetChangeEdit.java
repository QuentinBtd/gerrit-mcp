package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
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
        + "patch set it is based on (\"base_patch_set_number\") and the \"files\" of the edit, "
        + "compared like those of a patch set with the parent commit. A change edit is the "
        + "caller's own unpublished draft of a new patch set: nobody else sees it until "
        + "publish_edit. Read it before publish_edit: the edit may hold changes made "
        + "earlier in the Gerrit UI.";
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
    Optional<EditInfo> edit =
        Lookup.change(gApi, args)
            .edit()
            .detail()
            .withOption(ChangeEditDetailOption.LIST_FILES)
            .get();
    JsonObject result = new JsonObject();
    result.addProperty("exists", edit.isPresent());
    if (edit.isPresent()) {
      result.add("edit", GSON.toJsonTree(edit.get()));
    }
    return result;
  }
}
