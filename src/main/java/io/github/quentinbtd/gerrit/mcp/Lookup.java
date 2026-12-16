package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.api.changes.ChangeApi;
import com.google.gerrit.extensions.api.changes.RevisionApi;
import com.google.gerrit.extensions.api.projects.BranchInfo;
import com.google.gerrit.extensions.api.projects.ProjectApi;
import com.google.gerrit.extensions.api.projects.TagInfo;
import com.google.gerrit.extensions.restapi.AuthException;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolves the change_id and revision arguments shared by the tools. */
final class Lookup {
  private static final String SHA_1 = "[0-9a-f]{40}";
  private static final Pattern PROJECT_AND_NUMBER = Pattern.compile("([^~]+)~([0-9]+)");

  static final String CHANGE_ID_DESCRIPTION =
      "Identifier of the change. Prefer \"project~number\" (\"my/project~12345\", from the"
          + " \"project\" and \"_number\" fields of a change), which is never ambiguous. The"
          + " number alone (\"12345\") or the Change-Id"
          + " (\"I8473b95934b5732ac55d26311a706c9c2bde9940\") work when they identify one"
          + " change only.";

  static final String WRITE_CHANGE_ID_DESCRIPTION =
      "Identifier of the change, as \"project~number\" (\"my/project~12345\", from the"
          + " \"project\" and \"_number\" fields of a change). Other forms are refused: to"
          + " change something, the change must be named without ambiguity.";

  static final String REVISION_DESCRIPTION =
      "Revision (patch set) of the change: a patch set number (\"2\"), a commit SHA-1, or"
          + " \"current\" for the latest patch set. Default: \"current\".";

  /**
   * Looks a change up. Every failure becomes the same "not found": before visibility is
   * established, Gerrit's own messages can name a hidden project or reveal that a Change-Id exists
   * in projects the caller cannot see.
   */
  static ChangeApi change(GerritApi gApi, JsonObject args) throws ResourceNotFoundException {
    String changeId = args.get("change_id").getAsString();
    try {
      // "project~number" is split here: Gerrit would read it as URL-encoded and turn a "+" of
      // the project name into a space.
      Matcher projectAndNumber = PROJECT_AND_NUMBER.matcher(changeId);
      return projectAndNumber.matches()
          ? gApi.changes()
              .id(projectAndNumber.group(1), Integer.parseInt(projectAndNumber.group(2)))
          : gApi.changes().id(changeId);
    } catch (RestApiException | NumberFormatException e) {
      throw new ResourceNotFoundException(
          "no visible change is identified by \""
              + changeId
              + "\" (it may not exist, be hidden from you, or match several changes: use"
              + " \"project~number\")");
    }
  }

  static RevisionApi revision(GerritApi gApi, JsonObject args) throws RestApiException {
    String revision = args.has("revision") ? args.get("revision").getAsString() : "current";
    ChangeApi change = change(gApi, args);
    try {
      return change.revision(revision);
    } catch (ResourceNotFoundException e) {
      throw new ResourceNotFoundException("the change has no revision \"" + revision + "\"");
    }
  }

  /**
   * Looks a project up. As for a change, every failure becomes the same "not found": Gerrit's own
   * messages tell a hidden project from a missing one.
   */
  static ProjectApi project(GerritApi gApi, JsonObject args) throws ResourceNotFoundException {
    String name = args.get("project").getAsString();
    try {
      ProjectApi project = gApi.projects().name(name);
      String unused = project.get().name;
      return project;
    } catch (RestApiException e) {
      throw new ResourceNotFoundException("no visible project \"" + name + "\"");
    }
  }

  /**
   * A branch of a project that the caller can see. A hidden branch answers like a missing one, and
   * only a branch does: Gerrit itself would take any Git revision expression.
   */
  static BranchInfo branch(GerritApi gApi, String project, String branch)
      throws ResourceNotFoundException {
    try {
      BranchInfo info = gApi.projects().name(project).branch(branch).get();
      // Gerrit also finds a tag, or HEAD, when given its full name.
      if (info.ref.startsWith("refs/heads/")) {
        return info;
      }
    } catch (RestApiException e) {
      // Not a visible branch.
    }
    throw new ResourceNotFoundException("no visible branch \"" + branch + "\"");
  }

  /**
   * The commit a new branch or tag starts from: the "revision" argument (HEAD without one) resolved
   * to a branch, a tag or a commit that the caller can see. Gerrit itself resolves it before any
   * access check, which tells a hidden ref from a missing one, and lets a tag publish a commit its
   * author cannot read.
   */
  static String commit(ProjectApi project, JsonObject args) throws RestApiException {
    String revision = args.has("revision") ? args.get("revision").getAsString() : "HEAD";
    // "HEAD" said or not is the HEAD of the project, never a tag of that name.
    boolean named = !revision.equals("HEAD");
    String commit = null;
    try {
      if (named && revision.matches(SHA_1)) {
        // A commit and nothing else: a ref can be named like one.
        commit = project.commit(revision).get().commit;
      } else if (!revision.startsWith("refs/tags/")) {
        // HEAD by the branch it points to: as a branch, Gerrit gives that name, not a commit.
        BranchInfo branch = project.branch(named ? revision : project.head()).get();
        // By its full name Gerrit gives any ref for a branch, an unpublished change edit too;
        // and the HEAD of a project that only holds permissions is its configuration.
        if (branch.ref.startsWith("refs/heads/")) {
          commit = branch.revision;
        }
      }
    } catch (ResourceNotFoundException | AuthException e) {
      // Not visible as that. Any other failure goes up: a tag must not stand in for a branch
      // that could not be read.
    }
    try {
      // A tag when the caller names one, or a short name that is no branch: never in place of
      // HEAD, of a commit or of "refs/heads/...", which Gerrit would look up as a tag too.
      if (commit == null
          && named
          && !revision.matches(SHA_1)
          && (revision.startsWith("refs/tags/") || !revision.startsWith("refs/"))) {
        TagInfo tag = project.tag(revision).get();
        commit = tag.object != null ? tag.object : tag.revision;
      }
    } catch (RestApiException e) {
      // Not a visible tag.
    }
    // Only a commit goes on to Gerrit, which would resolve a name again, to a tag before a
    // branch. "^0" says so: alone, the SHA-1 could be the name of a ref.
    if (commit != null && commit.matches(SHA_1)) {
      return commit + "^0";
    }
    throw new ResourceNotFoundException(
        "no visible branch, tag or commit \"" + revision + "\" (a commit by its full SHA-1)");
  }

  /**
   * Refuses the name of a new branch or tag that starts with a slash: Gerrit drops the slash,
   * creates the ref, then fails to read it back under the name it was given.
   */
  static void refName(String argument, JsonObject args) throws BadRequestException {
    String name = args.get(argument).getAsString();
    if (name.startsWith("/")) {
      throw new BadRequestException("\"" + argument + "\" must not start with a slash");
    }
    // Gerrit creates such a ref where no branch is listed or fetched.
    if (argument.equals("branch") && name.startsWith("refs/") && !name.startsWith("refs/heads/")) {
      throw new BadRequestException("\"branch\" must be a branch: a name, or refs/heads/...");
    }
  }

  /**
   * Refuses, for a tool that changes something, a change_id that is not "project~number". On a
   * server with imported changes Gerrit can resolve a bare number or a Change-Id to a change of
   * another project, and the write would land there.
   */
  static void requireProject(JsonObject args) throws BadRequestException {
    JsonElement changeId = args.get("change_id");
    if (changeId != null && !PROJECT_AND_NUMBER.matcher(changeId.getAsString()).matches()) {
      throw new BadRequestException(
          "to change something, identify the change as \"project~number\" (for example"
              + " \"my/project~12345\"), from its \"project\" and \"_number\" fields");
    }
  }

  private Lookup() {}
}
