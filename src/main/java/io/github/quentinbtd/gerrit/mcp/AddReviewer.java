package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ReviewerInput;
import com.google.gerrit.extensions.api.changes.ReviewerResult;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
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
    return "Adds one user as a reviewer of a change. Gerrit notifies the new reviewer by email,"
        + " except on a work-in-progress change, where nobody is told until it is set ready. A"
        + " reviewer gains access to a private change. Groups cannot be added. Returns the"
        + " account that was added in \"reviewers\"; the list is empty when that user was a"
        + " reviewer already.";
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
            "The user to add: an account number (\"1000042\"), an email address"
                + " (\"jane@example.com\") or a username. It must identify exactly one account.")
        .required("change_id", "reviewer")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String reviewer = args.get("reviewer").getAsString();
    ReviewerInput input = new ReviewerInput();
    // Resolved to one account first: given a name, Gerrit could pick a group instead and add,
    // and give access to, all its members. An account number never names a group.
    try {
      input.reviewer = Integer.toString(gApi.accounts().id(reviewer).get()._accountId);
    } catch (RestApiException e) {
      throw new ResourceNotFoundException(
          "\"" + reviewer + "\" does not identify exactly one account visible to you");
    }
    ReviewerResult result = Lookup.change(gApi, args).addReviewer(input);
    // Gerrit reports an unknown or refused reviewer in the result instead of failing.
    if (result.error != null) {
      throw new BadRequestException(result.error);
    }
    return result;
  }
}
