package io.github.quentinbtd.gerrit.mcp;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.google.gerrit.common.RawInputUtil;
import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.List;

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
        + "own unpublished draft of a new patch set: Gerrit does not show it to other users "
        + "until publish_edit, but it is not secret: users who may view private changes, or "
        + "who can read every ref of the project, can fetch it with git. Needs the right to "
        + "add patch sets to the change. Returns the path that was written.";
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
    // Gerrit would replace a directory, and delete all it holds, without a word. Looked for
    // in the edit when there is one: it may hold files that no patch set has.
    RevisionApi tree = change.edit().get().isPresent() ? change.revision("edit") : change.current();
    List<String> below = tree.queryFiles(path + "/");
    for (String file : below) {
      if (file.startsWith(path + "/")) {
        throw new ResourceConflictException("\"" + path + "\" is a directory");
      }
    }
    // Gerrit returns that many paths at most: beyond, a directory could go unseen.
    if (below.size() >= 20) {
      throw new ResourceConflictException(
          "cannot tell whether \"" + path + "\" is a directory; write this file with git");
    }
    change
        .edit()
        .modifyFile(path, RawInputUtil.create(args.get("content").getAsString().getBytes(UTF_8)));

    JsonObject result = new JsonObject();
    result.addProperty("written", path);
    return result;
  }
}
