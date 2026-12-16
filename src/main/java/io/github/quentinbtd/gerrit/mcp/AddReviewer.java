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
  static final String ACCOUNT_FORMS =
      "an account number (\"1000042\"), a primary email address exactly as Gerrit shows it"
          + " (\"jane@example.com\"), or a username. A full name is not accepted. A username"
          + " made of digits or containing \"@\" is not either: use the account number.";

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
        .string("change_id", Lookup.WRITE_CHANGE_ID_DESCRIPTION)
        .string("reviewer", "The user to add: " + ACCOUNT_FORMS)
        .required("change_id", "reviewer")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    String reviewer = args.get("reviewer").getAsString();
    String id = Integer.toString(account(gApi, reviewer)._accountId);
    // When the account cannot be added, Gerrit falls back to a group named like the number.
    if (groupExists(id)) {
      throw new ResourceConflictException(
          "the account number " + id + " also identifies a group; add the reviewer in Gerrit");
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

  /**
   * The one account that {@code reviewer} names exactly, by the forms of {@link #ACCOUNT_FORMS}.
   */
  static AccountInfo account(GerritApi gApi, String reviewer) throws ResourceNotFoundException {
    // Resolved to one account first: given a name, Gerrit could pick a group instead and add,
    // and give access to, all its members.
    AccountInfo account;
    try {
      account = gApi.accounts().id(reviewer).get();
    } catch (RestApiException e) {
      throw notFound(reviewer);
    }
    // Gerrit also matches full names and falls back to a search: only an exact identifier is
    // sure to name the user the caller means. Its lookup order decides what a value can be:
    // digits are an account number before a username, and a value with "@" would be taken as
    // a username before an email address, so that one must be the email address, in its case.
    boolean exact;
    if (reviewer.contains("@")) {
      exact = reviewer.equals(account.email);
    } else if (reviewer.chars().allMatch(c -> c >= '0' && c <= '9')) {
      exact = reviewer.equals(Integer.toString(account._accountId));
    } else {
      exact = reviewer.equals(account.username);
    }
    if (!exact) {
      throw notFound(reviewer);
    }
    return account;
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
