package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.regex.Pattern;

final class QueryChangesByDateAndFilters implements Tool {
  private static final Pattern DAY = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
  private static final Set<String> STATUSES = Set.of("merged", "open", "abandoned");

  private final QueryChanges queryChanges;

  @Inject
  QueryChangesByDateAndFilters(QueryChanges queryChanges) {
    this.queryChanges = queryChanges;
  }

  @Override
  public String name() {
    return "query_changes_by_date_and_filters";
  }

  @Override
  public String description() {
    return "Searches the changes last updated in a range of dates, optionally of one project, with"
        + " a word in their commit message, and of one status. A shortcut for query_changes,"
        + " with the same result and paging: \"after:<start_date> before:<end_date>"
        + " status:<status> project:<project> message:<message_substring>\".";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("start_date", "First day, as YYYY-MM-DD (\"2026-01-31\"), from 00:00 UTC.")
        .string(
            "end_date",
            "Day the range ends at, as YYYY-MM-DD: changes up to 00:00 UTC of that day.")
        .string("project", "Name of a project (\"my/project\").")
        .string(
            "message_substring",
            "Words the commit message must contain, as the message: search operator.")
        .string("status", "\"merged\" (default), \"open\" or \"abandoned\".")
        .integer("limit", "Maximum number of changes to return, as for query_changes.", 1)
        .integer("start", "Number of changes to skip, for paging. Default 0.", 0)
        .required("start_date", "end_date")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    StringBuilder query = new StringBuilder();
    for (String date : new String[] {"start_date", "end_date"}) {
      String day = args.get(date).getAsString();
      if (!DAY.matcher(day).matches() || !exists(day)) {
        throw new BadRequestException("\"" + date + "\" must be a day as YYYY-MM-DD");
      }
      query.append(date.equals("start_date") ? "after:" : " before:").append(day);
    }
    String status = args.has("status") ? args.get("status").getAsString() : "merged";
    if (!STATUSES.contains(status)) {
      throw new BadRequestException("\"status\" must be one of " + STATUSES);
    }
    query.append(" status:").append(status);
    if (args.has("project")) {
      // Gerrit reads a project starting with "^" as a regular expression, even quoted.
      if (args.get("project").getAsString().startsWith("^")) {
        throw new BadRequestException("\"project\" must be the name of one project");
      }
      query
          .append(" project:")
          .append(QueryChanges.quoted("project", args.get("project").getAsString()));
    }
    if (args.has("message_substring")) {
      query
          .append(" message:")
          .append(
              QueryChanges.quoted(
                  "message_substring", args.get("message_substring").getAsString()));
    }
    JsonObject delegated = new JsonObject();
    delegated.addProperty("query", query.toString());
    for (String passed : new String[] {"limit", "start"}) {
      if (args.has(passed)) {
        delegated.add(passed, args.get(passed));
      }
    }
    return queryChanges.call(delegated);
  }

  /** Gerrit would read 2026-02-30 as a day of March. */
  private static boolean exists(String day) {
    try {
      LocalDate.parse(day);
      return true;
    } catch (DateTimeParseException e) {
      return false;
    }
  }
}
