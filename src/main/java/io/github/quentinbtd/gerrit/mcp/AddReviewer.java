package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ReviewerInput;
import com.google.gerrit.extensions.api.changes.ReviewerResult;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;

final class AddReviewer implements Tool {
  private final GerritApi gApi;

  @Inject
  AddReviewer(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "add_reviewer";
  }

  @Override
  public String description() {
    return "Adds a reviewer to a change. Gerrit notifies the new reviewer by email, except on a"
        + " work-in-progress change, where nobody is told until it is set ready. A reviewer"
        + " gains access to a private change. Naming a group adds all its members; Gerrit"
        + " refuses large groups. Returns the accounts that were added in \"reviewers\"; the"
        + " list is empty when they were reviewers already.";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string(
            "reviewer",
            "The reviewer: preferably an account number (\"1000042\") or an email address"
                + " (\"jane@example.com\"), which name one person. A username or a name also"
                + " works, but when a group has the same name the whole group is added.")
        .required("change_id", "reviewer")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    ReviewerInput input = new ReviewerInput();
    input.reviewer = args.get("reviewer").getAsString();
    ReviewerResult result = Lookup.change(gApi, args).addReviewer(input);
    // Gerrit reports an unknown or refused reviewer in the result instead of failing.
    if (result.error != null) {
      throw new BadRequestException(result.error);
    }
    return result;
  }
}
