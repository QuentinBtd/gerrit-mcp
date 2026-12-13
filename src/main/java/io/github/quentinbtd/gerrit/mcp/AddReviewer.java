package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ReviewerInput;
import com.google.gerrit.extensions.api.changes.ReviewerResult;
import com.google.gerrit.extensions.common.AccountInfo;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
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
        + " reviewer already or owns the change.";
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
            "The user to add: an account number (\"1000042\"), a primary email address"
                + " (\"jane@example.com\") or a username. A full name is not accepted; a"
                + " username containing \"@\" is not either, use the account number.")
        .required("change_id", "reviewer")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String reviewer = args.get("reviewer").getAsString();
    // Resolved to one account first: given a name, Gerrit could pick a group instead and add,
    // and give access to, all its members.
    AccountInfo account;
    try {
      account = gApi.accounts().id(reviewer).get();
    } catch (RestApiException e) {
      throw notFound(reviewer);
    }
    String id = Integer.toString(account._accountId);
    // Gerrit also matches full names and falls back to a search: only an exact identifier is
    // sure to name the user the caller means. With "@" it must be the email address, because
    // Gerrit would first pick an account whose username is that address.
    boolean exact =
        reviewer.contains("@")
            ? reviewer.equalsIgnoreCase(account.email)
            : reviewer.equals(id) || reviewer.equals(account.username);
    if (!exact) {
      throw notFound(reviewer);
    }
    // When the account cannot be added, Gerrit falls back to a group named like the number.
    if (groupExists(id)) {
      throw new ResourceConflictException(
          "a group is named \"" + id + "\" like this account number; add the reviewer in Gerrit");
    }
    ReviewerInput input = new ReviewerInput();
    input.reviewer = id;
    ReviewerResult result = Lookup.change(gApi, args).addReviewer(input);
    // Gerrit reports an unknown or refused reviewer in the result instead of failing.
    if (result.error != null) {
      throw new BadRequestException(result.error);
    }
    return result;
  }

  private boolean groupExists(String name) throws RestApiException {
    try {
      return gApi.groups().id(name) != null;
    } catch (ResourceNotFoundException e) {
      return false;
    }
  }

  private static ResourceNotFoundException notFound(String reviewer) {
    return new ResourceNotFoundException(
        "\""
            + reviewer
            + "\" is not the account number, username or email address of exactly one account"
            + " visible to you");
  }
}
