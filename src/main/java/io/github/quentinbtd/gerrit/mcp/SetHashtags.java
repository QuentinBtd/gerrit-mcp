package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.HashtagsInput;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

final class SetHashtags implements Tool {
  private final GerritApi gApi;

  @Inject
  SetHashtags(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "set_hashtags";
  }

  @Override
  public String description() {
    return "Adds hashtags to a change and removes hashtags from it; the other hashtags of the"
        + " change are kept. Hashtags are free-form labels used to find changes"
        + " (\"hashtag:urgent\" in query_changes). Needs the right to edit hashtags: change"
        + " owners usually have it. Returns the hashtags asked to be added and removed; the"
        + " resulting list is in get_change_details.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .strings("add", "Hashtags to add, without \"#\" ([\"urgent\", \"backend\"]).")
        .strings("remove", "Hashtags to remove, without \"#\".")
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    Set<String> add = hashtags(args, "add");
    Set<String> remove = hashtags(args, "remove");
    if (add.isEmpty() && remove.isEmpty()) {
      throw new BadRequestException("Give at least one hashtag in \"add\" or \"remove\"");
    }
    // Gerrit would add it when absent and remove it when present: a retry would undo the call.
    if (!Collections.disjoint(add, remove)) {
      throw new BadRequestException("The same hashtag is in both \"add\" and \"remove\"");
    }
    Lookup.change(gApi, args).setHashtags(new HashtagsInput(add, remove));
    JsonObject result = new JsonObject();
    result.add("added", GSON.toJsonTree(add));
    result.add("removed", GSON.toJsonTree(remove));
    return result;
  }

  /** Hashtags exactly as Gerrit will store them, so that what is reported is what was done. */
  private static Set<String> hashtags(JsonObject args, String name) throws BadRequestException {
    Set<String> hashtags = new LinkedHashSet<>();
    if (args.has(name)) {
      for (JsonElement item : args.getAsJsonArray(name)) {
        String hashtag = Schema.label(name, item.getAsString());
        // Gerrit strips leading "#" and refuses commas.
        if (hashtag.startsWith("#") || hashtag.contains(",")) {
          throw new BadRequestException(
              "A hashtag must not start with \"#\" or contain a comma: \"" + hashtag + "\"");
        }
        hashtags.add(hashtag);
      }
    }
    return hashtags;
  }
}
