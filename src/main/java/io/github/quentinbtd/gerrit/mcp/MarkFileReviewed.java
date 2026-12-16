package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class MarkFileReviewed implements Tool {
  private final GerritApi gApi;

  @Inject
  MarkFileReviewed(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "mark_file_reviewed";
  }

  @Override
  public String description() {
    return "Sets or clears the caller's own \"reviewed\" mark on one file of one revision "
        + "(patch set) of a change, as the checkbox of the Gerrit UI does. Nobody else sees "
        + "it. Returns the new state.";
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
        .bool("reviewed", "true to mark the file as reviewed, false to clear the mark.")
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .required("change_id", "file_path", "reviewed")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    boolean value = args.get("reviewed").getAsBoolean();
    Lookup.revision(gApi, args).setReviewed(GetFileContent.path(args), value);

    JsonObject result = new JsonObject();
    result.addProperty("reviewed", value);
    return result;
  }
}
