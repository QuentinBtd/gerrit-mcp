package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class GetMostRecentCl implements Tool {
  private final QueryChanges queryChanges;

  @Inject
  GetMostRecentCl(QueryChanges queryChanges) {
    this.queryChanges = queryChanges;
  }

  @Override
  public String name() {
    return "get_most_recent_cl";
  }

  @Override
  public String description() {
    return "Returns the change of a user that was updated last, whatever its status, as the single"
        + " entry of \"changes\"; the list is empty when the user owns no change the caller can"
        + " see. Same as query_changes with \"owner:<user>\" and a limit of 1.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("user", "The owner: an email, a username, an account number, or \"self\".")
        .required("user")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    JsonObject query = new JsonObject();
    query.addProperty(
        "query", "owner:" + QueryChanges.quoted("user", args.get("user").getAsString()));
    query.addProperty("limit", 1);
    JsonObject found = (JsonObject) queryChanges.call(query);
    // One change is all that is asked: there is no next page to offer.
    found.remove("truncated");
    found.remove("next_start");
    return found;
  }
}
