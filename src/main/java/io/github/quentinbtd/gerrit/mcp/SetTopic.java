package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.BadRequestException;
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
    // Trimmed as Gerrit does, which takes an empty topic as a removal: that is not offered.
    String topic = args.get("topic").getAsString().trim();
    if (topic.isEmpty()) {
      throw new BadRequestException("Argument topic must not be empty");
    }
    // Gerrit would store them as spaces, so the topic set would not be the one asked for.
    if (topic.chars().anyMatch(Character::isISOControl)) {
      throw new BadRequestException("Argument topic must not contain control characters");
    }
    Lookup.change(gApi, args).topic(topic);
    JsonObject result = new JsonObject();
    result.addProperty("topic", topic);
    return result;
  }
}
