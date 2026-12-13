package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class SetTopic implements Tool {
  private final GerritApi gApi;

  @Inject
  SetTopic(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "set_topic";
  }

  @Override
  public String description() {
    return "Sets the topic of a change, replacing the one it has. Changes with the same topic are"
        + " grouped, and on some servers submitted together. Needs the right to edit the topic:"
        + " change owners usually have it on their open changes. Returns the new topic.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("topic", "The new topic (\"my-feature\").")
        .required("change_id", "topic")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    Lookup.change(gApi, args).topic(args.get("topic").getAsString());
    JsonObject result = new JsonObject();
    // Looked up again: a ChangeApi keeps the change as it was when it was created.
    result.addProperty("topic", Lookup.change(gApi, args).topic());
    return result;
  }
}
