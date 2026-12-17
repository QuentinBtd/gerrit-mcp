package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class SetPrivate implements Tool {
  private final GerritApi gApi;

  @Inject
  SetPrivate(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "set_private";
  }

  @Override
  public String description() {
    return "Marks a change as private, or makes a private change public again. A private "
        + "change stays visible to its owner, its reviewers and CCs, the users who may view "
        + "private changes and, with git, those who can read every ref of the project: it "
        + "is no place for secrets; making it public shows it, with its whole history, to "
        + "everyone who can read its destination branch. Returns the new state.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .bool("private", "true to make the change private, false to make it public.")
        .string("message", "Why, published on the change.")
        .required("change_id", "private")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    boolean value = args.get("private").getAsBoolean();
    Lookup.change(gApi, args)
        .setPrivate(value, args.has("message") ? args.get("message").getAsString() : null);

    JsonObject result = new JsonObject();
    result.addProperty("private", value);
    return result;
  }
}
