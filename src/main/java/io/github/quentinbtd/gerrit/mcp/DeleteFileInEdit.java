package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class DeleteFileInEdit implements Tool {
  private final GerritApi gApi;

  @Inject
  DeleteFileInEdit(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "delete_file_in_edit";
  }

  @Override
  public String description() {
    return "Deletes one file in the caller's change edit on an open change, creating the "
        + "edit when it does not exist: the next patch set will remove the file from the "
        + "repository. A change edit is the caller's own unpublished draft of a new patch "
        + "set: Gerrit does not show it to other users until publish_edit, but it is not "
        + "secret: users who may view private changes, or who can read every ref of the "
        + "project, can fetch it with git. Returns the path that was deleted.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("file_path", GetFileContent.PATH_DESCRIPTION)
        .required("change_id", "file_path")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String path = GetFileContent.path(args);
    Lookup.change(gApi, args).edit().deleteFile(path);

    JsonObject result = new JsonObject();
    result.addProperty("deleted", path);
    return result;
  }
}
