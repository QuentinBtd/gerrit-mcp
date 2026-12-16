package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gerrit.common.RawInputUtil;
import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class PutFileInEdit implements Tool {
  private final GerritApi gApi;

  @Inject
  PutFileInEdit(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "put_file_in_edit";
  }

  @Override
  public String description() {
    return "Writes the whole content of one text file in the caller's change edit on an open "
        + "change, creating the edit and the file when they do not exist. A path below an "
        + "existing file replaces that file by a directory. A change edit is the caller's "
        + "own unpublished draft of a new patch set: other users do not see it until "
        + "publish_edit, save those allowed to read private changes. Needs the right to add "
        + "patch sets to the change. Returns the path that was written.";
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
        .text(
            "content",
            "The new content of the whole file, as text. It replaces what the file holds.")
        .required("change_id", "file_path", "content")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String path = GetFileContent.path(args);
    ChangeApi change = Lookup.change(gApi, args);
    // Gerrit would replace the directory, and delete all it holds, without a word.
    for (String file : change.current().queryFiles(path + "/")) {
      if (file.startsWith(path + "/")) {
        throw new ResourceConflictException("\"" + path + "\" is a directory");
      }
    }
    change
        .edit()
        .modifyFile(path, RawInputUtil.create(args.get("content").getAsString().getBytes(UTF_8)));

    JsonObject result = new JsonObject();
    result.addProperty("written", path);
    return result;
  }
}
