package io.github.quentinbtd.gerrit.mcp;

import com.google.gerrit.extensions.api.GerritApi;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class GetBugsFromCl implements Tool {
  private static final Pattern FOOTER =
      Pattern.compile("(?i)(?:Bug|Fixed|Fixes|Closes|Issue):\\s*(\\S.*)");

  private final GerritApi gApi;

  @Inject
  GetBugsFromCl(GerritApi gApi) {
    this.gApi = gApi;
  }

  @Override
  public String name() {
    return "get_bugs_from_cl";
  }

  @Override
  public String description() {
    return "Returns the bug identifiers a change refers to, read from the footers (the last"
        + " paragraph) of the commit message of one revision (patch set): the values of its"
        + " \"Bug:\", \"Fixed:\", \"Fixes:\", \"Closes:\" and \"Issue:\" lines, as written"
        + " (\"123\", \"b/456\"). The list is empty when there is none.";
  }

  @Override
  public JsonObject inputSchema() {
    return new Schema()
        .string("change_id", Lookup.CHANGE_ID_DESCRIPTION)
        .string("revision", Lookup.REVISION_DESCRIPTION)
        .required("change_id")
        .build();
  }

  @Override
  public Object call(JsonObject args) throws RestApiException {
    JsonObject result = new JsonObject();
    result.add("bugs", GSON.toJsonTree(bugs(Lookup.revision(gApi, args).commit(false).message)));
    return result;
  }

  static Set<String> bugs(String commitMessage) {
    Set<String> bugs = new LinkedHashSet<>();
    // Footers are the last paragraph of the message: the same words in the body are prose.
    String message = commitMessage.replace("\r\n", "\n").strip();
    int footers = message.lastIndexOf("\n\n");
    // Without a blank line there is a subject and no footer.
    for (String line : footers < 0 ? new String[0] : message.substring(footers).split("\n")) {
      Matcher footer = FOOTER.matcher(line);
      if (footer.matches()) {
        for (String bug : footer.group(1).split("[,\\s]+")) {
          bugs.add(bug);
        }
      }
    }
    return bugs;
  }
}
