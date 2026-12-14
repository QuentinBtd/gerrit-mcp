package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.NotifyHandling;
import com.google.gerrit.extensions.common.ChangeInput;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.Locale;
import java.util.regex.Pattern;

final class CreateChange implements Tool {
  /** A line Gerrit drops from a commit message, by its own notion of a line. */
  private static final Pattern COMMENT_LINE = Pattern.compile("(?m)^#");

  private final GerritApi gApi;

  @Inject
  CreateChange(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "create_change";
  }

  @Override
  public String description() {
    return "Creates a new, empty change on a branch of a project, owned by the caller: a commit"
        + " without content yet, on the tip of the branch. Needs the right to upload changes for"
        + " review on that branch. Gerrit notifies the people watching the project as for any"
        + " new change, unless \"work_in_progress\" is true. Calling again creates another"
        + " change. Returns the change as a ChangeInfo JSON entity: identify it afterwards as"
        + " \"project~_number\".";
  }

  @Override
  public boolean readOnly() {
    return false;
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("project", "Name of the project (\"my/project\").")
        .string("branch", "Name of the target branch (\"master\").")
        .string(
            "subject",
            "Commit message of the change, without a Change-Id footer; its first line is the"
                + " subject.")
        .string("topic", "Topic of the new change (\"my-feature\").")
        .bool(
            "work_in_progress",
            "true to create the change as work in progress, false as ready for review. Default:"
                + " what the project and the caller's preferences say.")
        .required("project", "branch", "subject")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    checkMessage("subject", args.get("subject").getAsString());
    String project = args.get("project").getAsString();
    try {
      // As Lookup.change: Gerrit's own messages tell a hidden project from a missing one.
      project = gApi.projects().name(project).get().name;
    } catch (RestApiException e) {
      throw new ResourceNotFoundException(
          "no visible project \"" + args.get("project").getAsString() + "\"");
    }
    ChangeInput input =
        new ChangeInput(
            project, args.get("branch").getAsString(), args.get("subject").getAsString());
    if (args.has("topic")) {
      input.topic = Schema.label("topic", args.get("topic").getAsString());
    }
    if (args.has("work_in_progress")) {
      input.workInProgress = args.get("work_in_progress").getAsBoolean();
      if (input.workInProgress) {
        // Before 3.15 Gerrit emails the watchers of the project even then.
        input.notify = NotifyHandling.OWNER;
      }
    }
    return gApi.changes().createAsInfo(input);
  }

  /** Refuses a commit message Gerrit would not take as it is written. */
  static void checkMessage(String name, String message) throws BadRequestException {
    // Gerrit looks a given Change-Id up among all changes, hidden ones included, and its
    // answer would tell whether one has it. Anywhere in the text: Gerrit and JGit trim more
    // than one would think before reading it.
    if (message.toLowerCase(Locale.ROOT).contains("change-id:")) {
      throw new BadRequestException(
          "leave the Change-Id footer out of \"" + name + "\": Gerrit generates it");
    }
    if (COMMENT_LINE.matcher(message).find()) {
      throw new BadRequestException(
          "a line of \"" + name + "\" starts with \"#\": Gerrit would drop it as a comment");
    }
  }
}
