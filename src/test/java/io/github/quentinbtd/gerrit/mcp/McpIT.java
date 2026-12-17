package io.github.quentinbtd.gerrit.mcp;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;
import static com.google.gerrit.acceptance.testsuite.project.TestProjectUpdate.allowCapability;
import static com.google.gerrit.acceptance.testsuite.project.TestProjectUpdate.block;
import static com.google.gerrit.server.group.SystemGroupBackend.REGISTERED_USERS;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Iterables;
import com.google.gerrit.acceptance.LightweightPluginDaemonTest;
import com.google.gerrit.acceptance.PushOneCommit;
import com.google.gerrit.acceptance.RestResponse;
import com.google.gerrit.acceptance.RestSession;
import com.google.gerrit.acceptance.TestPlugin;
import com.google.gerrit.acceptance.config.GerritConfig;
import com.google.gerrit.acceptance.testsuite.project.ProjectOperations;
import com.google.gerrit.common.RawInputUtil;
import com.google.gerrit.entities.Permission;
import com.google.gerrit.entities.Project;
import com.google.gerrit.extensions.api.changes.AttentionSetInput;
import com.google.gerrit.extensions.api.changes.DraftInput;
import com.google.gerrit.extensions.api.changes.ReviewInput;
import com.google.gerrit.extensions.api.changes.ReviewInput.CommentInput;
import com.google.gerrit.extensions.api.projects.BranchInput;
import com.google.gerrit.extensions.api.projects.ConfigInput;
import com.google.gerrit.extensions.api.projects.ProjectInput;
import com.google.gerrit.extensions.api.projects.TagInput;
import com.google.gerrit.extensions.client.ChangeStatus;
import com.google.gerrit.extensions.client.ProjectState;
import com.google.gerrit.extensions.client.ProjectWatchInfo;
import com.google.gerrit.extensions.client.Side;
import com.google.gerrit.extensions.common.ChangeInfo;
import com.google.gerrit.extensions.common.ChangeInput;
import com.google.gerrit.extensions.common.CommentInfo;
import com.google.gerrit.extensions.common.FileInfo;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.http.client.fluent.Request;
import org.apache.http.entity.ContentType;
import org.apache.http.message.BasicHeader;
import org.junit.Test;

@TestPlugin(
    name = "mcp",
    sysModule = "io.github.quentinbtd.gerrit.mcp.Module",
    httpModule = "io.github.quentinbtd.gerrit.mcp.HttpModule")
public class McpIT extends LightweightPluginDaemonTest {
  private static final String ENDPOINT = "/plugins/mcp/mcp";

  /** Tools that take only a change (and optionally a revision). */
  private static final String[] REVISION_TOOLS = {
    "get_commit_message",
    "list_change_files",
    "get_file_diff",
    "get_file_content",
    "list_change_comments",
    "get_related_changes",
    "suggest_reviewers",
    "changes_submitted_together",
    "list_draft_comments",
    "get_bugs_from_cl",
    "get_revision_commit",
    "get_git_parent_changes",
    "get_file_blame",
    "get_mergeable",
    "get_included_in",
    "get_patch"
  };

  /** Tools that change something; only available with plugin.mcp.writeTools. */
  private static final List<String> WRITE_TOOLS =
      List.of(
          "set_topic",
          "set_hashtags",
          "set_work_in_progress",
          "set_ready_for_review",
          "add_reviewer",
          "post_review_comment",
          "post_draft_comment",
          "publish_drafts",
          "create_change",
          "abandon_change",
          "revert_change",
          "revert_submission",
          "delete_draft_comment",
          "delete_draft_comments",
          "put_file_in_edit",
          "delete_file_in_edit",
          "apply_fix",
          "publish_edit",
          "delete_change_edit",
          "set_commit_message",
          "rebase_change",
          "cherry_pick_change",
          "move_change",
          "add_to_attention_set",
          "remove_from_attention_set",
          "set_private",
          "mark_file_reviewed",
          "star_change",
          "create_branch",
          "create_tag",
          "submit_change",
          "restore_change",
          "delete_change",
          "delete_vote",
          "remove_reviewer",
          "delete_comment");

  /** The revision tools that also require file_path. */
  private static final List<String> FILE_TOOLS =
      List.of("get_file_diff", "get_file_content", "get_file_blame");

  @Inject private ProjectOperations projectOperations;

  @Test
  public void anonymousRequestGets401() throws Exception {
    RestResponse response = anonymousRestSession.post(ENDPOINT, rpc("ping", null));
    response.assertStatus(401);
    assertThat(response.getHeader("WWW-Authenticate")).startsWith("Basic");
    // The authenticated prefix must not let an anonymous request through either.
    anonymousRestSession
        .execute(
            Request.Post(anonymousRestSession.url() + "/a" + ENDPOINT)
                .bodyString(rpc("ping", null).toString(), ContentType.APPLICATION_JSON))
        .assertStatus(401);
  }

  @Test
  public void bundleIsOfferedToSignedInUsersOnly() throws Exception {
    anonymousRestSession.get("/plugins/mcp/bundle").assertForbidden();
    // No capability needed: the bundle holds nothing that is not public.
    RestResponse response = userRestSession.get("/plugins/mcp/bundle");
    response.assertOK();
    assertThat(response.getHeader("Content-Type")).isEqualTo("application/zip");
    assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    assertThat(response.getHeader("Content-Disposition"))
        .isEqualTo("attachment; filename=\"gerrit-mcp-localhost.mcpb\"");
    assertThat(
            userRestSession.get("/plugins/mcp/bundle?name=prod").getHeader("Content-Disposition"))
        .isEqualTo("attachment; filename=\"gerrit-mcp-prod.mcpb\"");
    userRestSession.get("/plugins/mcp/bundle?name=../x").assertBadRequest();
    userRestSession.post("/plugins/mcp/bundle").assertMethodNotAllowed();
  }

  @Test
  @GerritConfig(name = "plugin.mcp.enabled", value = "false")
  public void disabledPluginOffersNoBundle() throws Exception {
    adminRestSession.get("/plugins/mcp/bundle").assertNotFound();
  }

  @Test
  public void userWithoutTheCapabilityGets403() throws Exception {
    userRestSession.post(ENDPOINT, rpc("ping", null)).assertStatus(403);
    grantUseMcp();
    userRestSession.post(ENDPOINT, rpc("ping", null)).assertOK();
  }

  @Test
  public void administratorHasTheCapability() throws Exception {
    assertThat(result(adminRestSession, "ping", null).size()).isEqualTo(0);
  }

  @Test
  @GerritConfig(name = "plugin.mcp.enabled", value = "false")
  public void disabledEndpointAnswers404() throws Exception {
    adminRestSession.post(ENDPOINT, rpc("ping", null)).assertNotFound();
  }

  @Test
  public void onlyPostIsAllowed() throws Exception {
    RestResponse get = adminRestSession.get(ENDPOINT);
    get.assertMethodNotAllowed();
    assertThat(get.getHeader("Allow")).isEqualTo("POST");
    adminRestSession.delete(ENDPOINT).assertMethodNotAllowed();
  }

  @Test
  public void foreignOriginIsRefused() throws Exception {
    adminRestSession
        .postWithHeaders(
            ENDPOINT, rpc("ping", null), new BasicHeader("Origin", "https://evil.example"))
        .assertForbidden();
    adminRestSession
        .postWithHeaders(ENDPOINT, rpc("ping", null), new BasicHeader("Origin", "null"))
        .assertForbidden();
    String own = canonicalWebUrl.get().replaceAll("/$", "");
    adminRestSession
        .postWithHeaders(ENDPOINT, rpc("ping", null), new BasicHeader("Origin", own))
        .assertOK();
  }

  @Test
  public void nonJsonContentTypeIsRefused() throws Exception {
    adminRestSession
        .execute(
            Request.Post(adminRestSession.url() + "/a" + ENDPOINT)
                .bodyString(rpc("ping", null).toString(), ContentType.TEXT_PLAIN))
        .assertStatus(415);
  }

  @Test
  public void lookAlikeJsonContentTypeIsRefused() throws Exception {
    adminRestSession
        .execute(
            Request.Post(adminRestSession.url() + "/a" + ENDPOINT)
                .bodyString(rpc("ping", null).toString(), ContentType.create("application/jsonp")))
        .assertStatus(415);
  }

  @Test
  public void malformedUtf8IsAParseError() throws Exception {
    byte[] body = rpc("ping", null).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    body[body.length - 3] = (byte) 0xFF;
    RestResponse response =
        adminRestSession.execute(
            Request.Post(adminRestSession.url() + "/a" + ENDPOINT)
                .bodyByteArray(body, ContentType.APPLICATION_JSON));
    response.assertBadRequest();
    assertThat(errorCode(response)).isEqualTo(JsonRpc.PARSE_ERROR);
  }

  @Test
  public void unsupportedProtocolVersionHeaderIsRefused() throws Exception {
    // Before the method: a GET in an unknown version is a version problem, not a missing stream.
    adminRestSession
        .getWithHeaders(ENDPOINT, new BasicHeader("MCP-Protocol-Version", "1999-01-01"))
        .assertBadRequest();
    adminRestSession
        .postWithHeaders(
            ENDPOINT, rpc("ping", null), new BasicHeader("MCP-Protocol-Version", "1999-01-01"))
        .assertBadRequest();
    adminRestSession
        .postWithHeaders(
            ENDPOINT, rpc("ping", null), new BasicHeader("MCP-Protocol-Version", "2025-06-18"))
        .assertOK();
  }

  @Test
  public void initializeNegotiatesTheProtocolVersion() throws Exception {
    JsonObject params = new JsonObject();
    params.addProperty("protocolVersion", "2025-06-18");
    JsonObject result = result(adminRestSession, "initialize", params);
    assertThat(result.get("protocolVersion").getAsString()).isEqualTo("2025-06-18");
    assertThat(result.getAsJsonObject("capabilities").has("tools")).isTrue();
    assertThat(result.getAsJsonObject("serverInfo").get("name").getAsString())
        .isEqualTo("gerrit-mcp");

    // 2025-03-26 requires JSON-RPC batches, which this server does not implement.
    for (String unsupported : new String[] {"1999-01-01", "2025-03-26"}) {
      params.addProperty("protocolVersion", unsupported);
      assertThat(
              result(adminRestSession, "initialize", params).get("protocolVersion").getAsString())
          .isEqualTo("2025-11-25");
    }
  }

  @Test
  public void responsesAreJsonWithoutASession() throws Exception {
    RestResponse response = adminRestSession.post(ENDPOINT, rpc("initialize", null));
    response.assertOK();
    assertThat(response.getHeader("Content-Type")).startsWith("application/json");
    assertThat(response.getHeader("Mcp-Session-Id")).isNull();
  }

  @Test
  public void notificationIsAcceptedWithoutABody() throws Exception {
    JsonObject notification = rpc("notifications/initialized", null);
    notification.remove("id");
    RestResponse response = adminRestSession.post(ENDPOINT, notification);
    response.assertStatus(202);
    assertThat(response.getEntityContent()).isEmpty();
  }

  @Test
  public void protocolErrorsAreJsonRpcErrors() throws Exception {
    RestResponse malformed =
        adminRestSession.execute(
            Request.Post(adminRestSession.url() + "/a" + ENDPOINT)
                .bodyString("{not json", ContentType.APPLICATION_JSON));
    malformed.assertBadRequest();
    assertThat(errorCode(malformed)).isEqualTo(JsonRpc.PARSE_ERROR);

    RestResponse batch = adminRestSession.post(ENDPOINT, new JsonArray());
    batch.assertBadRequest();
    assertThat(errorCode(batch)).isEqualTo(JsonRpc.INVALID_REQUEST);

    RestResponse unknown = adminRestSession.post(ENDPOINT, rpc("resources/list", null));
    unknown.assertOK();
    assertThat(errorCode(unknown)).isEqualTo(JsonRpc.METHOD_NOT_FOUND);
  }

  @Test
  public void toolsListHasOnlyReadTools() throws Exception {
    JsonArray tools = result(adminRestSession, "tools/list", null).getAsJsonArray("tools");
    List<String> names = new ArrayList<>();
    for (JsonElement tool : tools) {
      JsonObject t = tool.getAsJsonObject();
      names.add(t.get("name").getAsString());
      assertThat(t.get("description").getAsString()).isNotEmpty();
      assertThat(t.getAsJsonObject("annotations").get("readOnlyHint").getAsBoolean()).isTrue();
      assertThat(t.getAsJsonObject("inputSchema").get("type").getAsString()).isEqualTo("object");
    }
    assertThat(names)
        .containsExactly(
            "query_changes",
            "get_change_details",
            "get_commit_message",
            "list_change_files",
            "get_file_diff",
            "get_file_content",
            "list_change_comments",
            "get_related_changes",
            "suggest_reviewers",
            "changes_submitted_together",
            "list_draft_comments",
            "get_bugs_from_cl",
            "get_most_recent_cl",
            "query_changes_by_date_and_filters",
            "get_revision_commit",
            "get_git_parent_changes",
            "get_self",
            "list_projects",
            "list_branches",
            "list_tags",
            "get_branch_file_content",
            "get_file_blame",
            "get_mergeable",
            "get_included_in",
            "get_patch",
            "query_accounts",
            "list_groups",
            "get_group_members",
            "get_project_config",
            "get_server_info",
            "get_change_edit")
        .inOrder();
  }

  @Test
  public void queryChangesHidesChangesOfInvisibleProjects() throws Exception {
    grantUseMcp();
    Project.NameKey hidden = projectOperations.newProject().create();
    gApi.changes().create(new ChangeInput(hidden.get(), "master", "Hidden subject"));
    gApi.changes().create(new ChangeInput(project.get(), "master", "Visible subject"));
    JsonObject args = new JsonObject();
    args.addProperty("query", "status:open");

    // Both are found while the project is readable, so the query itself matches them.
    assertThat(toolText(userRestSession, "query_changes", args)).contains("Hidden subject");

    projectOperations
        .project(hidden)
        .forUpdate()
        .add(block(Permission.READ).ref("refs/*").group(REGISTERED_USERS))
        .update();
    String text = toolText(userRestSession, "query_changes", args);
    assertThat(text).contains("Visible subject");
    assertThat(text).doesNotContain("Hidden subject");
    assertThat(text).doesNotContain(hidden.get());
  }

  @Test
  @GerritConfig(name = "plugin.mcp.maxResults", value = "1")
  public void queryChangesIsCappedAndPaged() throws Exception {
    gApi.changes().create(new ChangeInput(project.get(), "master", "First subject"));
    gApi.changes().create(new ChangeInput(project.get(), "master", "Second subject"));
    JsonObject args = new JsonObject();
    args.addProperty("query", "status:open");
    args.addProperty("limit", 10);

    JsonObject page =
        JsonParser.parseString(toolText(adminRestSession, "query_changes", args)).getAsJsonObject();
    assertThat(page.getAsJsonArray("changes").size()).isEqualTo(1);
    assertThat(page.get("truncated").getAsBoolean()).isTrue();
    assertThat(page.get("next_start").getAsInt()).isEqualTo(1);
    assertThat(page.toString()).contains("Second subject");

    args.addProperty("start", 1);
    JsonObject last =
        JsonParser.parseString(toolText(adminRestSession, "query_changes", args)).getAsJsonObject();
    assertThat(last.toString()).contains("First subject");
    assertThat(last.has("truncated")).isFalse();
  }

  @Test
  public void invalidArgumentsAndQueriesAreToolErrors() throws Exception {
    JsonObject missing = toolResult(adminRestSession, "query_changes", new JsonObject());
    assertThat(missing.get("isError").getAsBoolean()).isTrue();
    assertThat(text(missing)).isEqualTo("Bad request: Missing required argument: query");

    JsonObject args = new JsonObject();
    args.addProperty("query", "nosuchoperator:x");
    JsonObject invalid = toolResult(adminRestSession, "query_changes", args);
    assertThat(invalid.get("isError").getAsBoolean()).isTrue();
    assertThat(text(invalid)).startsWith("Bad request: ");
  }

  @Test
  public void getChangeDetailsReturnsTheChange() throws Exception {
    int number =
        gApi.changes().create(new ChangeInput(project.get(), "master", "A subject")).get()._number;
    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(number));
    JsonObject result = toolResult(adminRestSession, "get_change_details", args);
    assertThat(result.get("isError").getAsBoolean()).isFalse();
    JsonObject change = JsonParser.parseString(text(result)).getAsJsonObject();
    assertThat(change.get("_number").getAsInt()).isEqualTo(number);
    assertThat(change.get("subject").getAsString()).isEqualTo("A subject");
    assertThat(change.has("current_revision")).isTrue();
    assertThat(change.has("messages")).isTrue();
    assertThat(change.getAsJsonObject("owner").get("username").getAsString())
        .isEqualTo(admin.username());
  }

  @Test
  public void getChangeDetailsOfAnInvisibleOrMissingChangeIsAToolError() throws Exception {
    grantUseMcp();
    Project.NameKey hidden = projectOperations.newProject().create();
    int number =
        gApi.changes()
            .create(new ChangeInput(hidden.get(), "master", "Hidden subject"))
            .get()
            ._number;
    projectOperations
        .project(hidden)
        .forUpdate()
        .add(block(Permission.READ).ref("refs/*").group(REGISTERED_USERS))
        .update();
    for (String id : new String[] {Integer.toString(number), "999999"}) {
      JsonObject args = new JsonObject();
      args.addProperty("change_id", id);
      JsonObject result = toolResult(userRestSession, "get_change_details", args);
      assertThat(result.get("isError").getAsBoolean()).isTrue();
      assertThat(text(result)).startsWith("Not found: ");
      assertThat(text(result)).doesNotContain("Hidden subject");
    }
  }

  @Test
  public void getChangeDetailsDoesNotRevealAProjectInHiddenState() throws Exception {
    grantUseMcp();
    Project.NameKey hidden = projectOperations.newProject().create();
    int number =
        gApi.changes()
            .create(new ChangeInput(hidden.get(), "master", "Hidden subject"))
            .get()
            ._number;
    ConfigInput state = new ConfigInput();
    state.state = ProjectState.HIDDEN;
    gApi.projects().name(hidden.get()).config(state);

    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(number));
    JsonObject result = toolResult(userRestSession, "get_change_details", args);
    assertThat(result.get("isError").getAsBoolean()).isTrue();
    assertThat(text(result)).startsWith("Not found: ");
    assertThat(text(result)).doesNotContain(hidden.get());
    assertThat(text(result)).doesNotContain("HIDDEN");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.maxDiffBytes", value = "3000")
  public void queryChangesKeepsValidJsonAndPagingWithinTheByteLimit() throws Exception {
    for (int i = 0; i < 8; i++) {
      gApi.changes().create(new ChangeInput(project.get(), "master", "Subject <&'=> " + i));
    }
    JsonObject args = new JsonObject();
    args.addProperty("query", "status:open");
    List<String> subjects = new ArrayList<>();
    int start = 0;
    int pages = 0;
    while (start >= 0) {
      args.addProperty("start", start);
      String text = toolText(adminRestSession, "query_changes", args);
      assertThat(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isAtMost(3000);
      JsonObject page = JsonParser.parseString(text).getAsJsonObject();
      JsonArray changes = page.getAsJsonArray("changes");
      assertThat(changes.size()).isAtLeast(1);
      for (JsonElement change : changes) {
        subjects.add(change.getAsJsonObject().get("subject").getAsString());
      }
      start = page.has("truncated") ? page.get("next_start").getAsInt() : -1;
      pages++;
    }
    assertThat(pages).isGreaterThan(1);
    assertThat(subjects).hasSize(8);
    assertThat(subjects).containsNoDuplicates();
  }

  @Test
  public void getCommitMessageReturnsTheRequestedRevision() throws Exception {
    ChangeInfo change =
        gApi.changes().create(new ChangeInput(project.get(), "master", "First wording")).get();
    gApi.changes()
        .id(change._number)
        .setMessage("Second wording\n\nWith a body.\n\nChange-Id: " + change.changeId + "\n");
    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(change._number));

    JsonObject current =
        JsonParser.parseString(toolText(adminRestSession, "get_commit_message", args))
            .getAsJsonObject();
    assertThat(current.get("subject").getAsString()).isEqualTo("Second wording");
    assertThat(current.get("message").getAsString()).contains("With a body.");
    assertThat(current.getAsJsonObject("author").get("email").getAsString())
        .isEqualTo(admin.email());

    args.addProperty("revision", "1");
    assertThat(toolText(adminRestSession, "get_commit_message", args)).contains("First wording");

    args.addProperty("revision", "7");
    JsonObject missing = toolResult(adminRestSession, "get_commit_message", args);
    assertThat(missing.get("isError").getAsBoolean()).isTrue();
    assertThat(text(missing)).startsWith("Not found: ");
  }

  @Test
  public void listChangeFilesReturnsPathsAndStats() throws Exception {
    JsonObject args = new JsonObject();
    args.addProperty("change_id", pushChange());
    JsonObject page =
        JsonParser.parseString(toolText(adminRestSession, "list_change_files", args))
            .getAsJsonObject();
    assertThat(page.has("truncated")).isFalse();
    JsonArray files = page.getAsJsonArray("files");
    assertThat(paths(files))
        .containsExactly("/COMMIT_MSG", "a.txt", "c.txt", "dir/b.txt")
        .inOrder();
    JsonObject added = files.get(1).getAsJsonObject();
    assertThat(added.get("status").getAsString()).isEqualTo("A");
    assertThat(added.get("lines_inserted").getAsInt()).isEqualTo(2);
  }

  @Test
  @GerritConfig(name = "plugin.mcp.maxResults", value = "3")
  public void listChangeFilesIsPaged() throws Exception {
    JsonObject args = new JsonObject();
    args.addProperty("change_id", pushChange());
    JsonObject first =
        JsonParser.parseString(toolText(adminRestSession, "list_change_files", args))
            .getAsJsonObject();
    assertThat(paths(first.getAsJsonArray("files")))
        .containsExactly("/COMMIT_MSG", "a.txt", "c.txt")
        .inOrder();
    assertThat(first.get("truncated").getAsBoolean()).isTrue();
    assertThat(first.get("next_start").getAsInt()).isEqualTo(3);

    args.addProperty("start", 3);
    JsonObject last =
        JsonParser.parseString(toolText(adminRestSession, "list_change_files", args))
            .getAsJsonObject();
    assertThat(paths(last.getAsJsonArray("files"))).containsExactly("dir/b.txt");
    assertThat(last.has("truncated")).isFalse();

    args.addProperty("start", 99);
    assertThat(toolText(adminRestSession, "list_change_files", args)).isEqualTo("{\"files\":[]}");
  }

  @Test
  public void getFileDiffReturnsAUnifiedDiff() throws Exception {
    JsonObject args = new JsonObject();
    args.addProperty("change_id", pushChange());
    args.addProperty("file_path", "a.txt");
    String diff = toolText(adminRestSession, "get_file_diff", args);
    assertThat(diff).startsWith("diff --git a/a.txt b/a.txt\n");
    assertThat(diff).contains("+++ b/a.txt");
    assertThat(diff).contains("@@ -0,0 +1,2 @@\n+one\n+two\n");
    assertThat(diff).doesNotContain("c.txt");

    // Only an exact path of a modified file is accepted: Gerrit would match a whole directory.
    for (String path : new String[] {"no/such/file.txt", "dir", "dir/", "a.txt/"}) {
      args.addProperty("file_path", path);
      JsonObject missing = toolResult(adminRestSession, "get_file_diff", args);
      assertThat(missing.get("isError").getAsBoolean()).isTrue();
      assertThat(text(missing)).startsWith("Not found: ");
    }
    args.addProperty("file_path", "/COMMIT_MSG");
    assertThat(toolText(adminRestSession, "get_file_diff", args)).contains("\n+Add files\n");
  }

  @Test
  public void getFileDiffShowsWhitespaceOnlyChanges() throws Exception {
    String diff = diffOfEdit("if a:\n    b()\n    c()\n", "if a:\n    b()\nc()\n");
    assertThat(diff).contains("@@ -1,3 +1,3 @@\n if a:\n     b()\n-    c()\n+c()\n");
  }

  @Test
  public void getFileDiffMarksAMissingFinalNewline() throws Exception {
    assertThat(diffOfEdit("hello", "hello\n"))
        .endsWith("@@ -1,1 +1,1 @@\n-hello\n\\ No newline at end of file\n+hello\n");
    assertThat(diffOfEdit("one\nhello\n", "one\nhello"))
        .endsWith("@@ -1,2 +1,2 @@\n one\n-hello\n+hello\n\\ No newline at end of file\n");
    assertThat(diffOfEdit("one\ntwo", "ONE\ntwo"))
        .endsWith("@@ -1,2 +1,2 @@\n-one\n+ONE\n two\n\\ No newline at end of file\n");
  }

  @Test
  public void getFileDiffOfABinaryFileSaysSoOnce() throws Exception {
    String diff = diffOfEdit("\u0000\u0001binary", "\u0000\u0002binary");
    assertThat(diff).contains("Binary files");
    assertThat(diff.indexOf("Binary files")).isEqualTo(diff.lastIndexOf("Binary files"));
    assertThat(diff).doesNotContain("@@");
  }

  /** Pushes a change creating f.txt, then a change on top editing it; returns the edit's diff. */
  private String diffOfEdit(String before, String after) throws Exception {
    pushFactory
        .create(admin.newIdent(), testRepo, "Create", "f.txt", before)
        .to("refs/for/master")
        .assertOkStatus();
    PushOneCommit.Result edit =
        pushFactory
            .create(admin.newIdent(), testRepo, "Edit", "f.txt", after)
            .to("refs/for/master");
    edit.assertOkStatus();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(edit.getChange().getId().get()));
    args.addProperty("file_path", "f.txt");
    String diff = toolText(adminRestSession, "get_file_diff", args);
    return diff;
  }

  @Test
  @GerritConfig(name = "plugin.mcp.maxDiffBytes", value = "300")
  public void getFileDiffIsTruncatedWithANotice() throws Exception {
    PushOneCommit.Result pushed =
        pushFactory
            .create(admin.newIdent(), testRepo, "Big file", "big.txt", "line\n".repeat(500))
            .to("refs/for/master");
    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(pushed.getChange().getId().get()));
    args.addProperty("file_path", "big.txt");
    String diff = toolText(adminRestSession, "get_file_diff", args);
    assertThat(diff).contains("\n[truncated: ");
    assertThat(diff).endsWith("limit is 300 bytes]");
  }

  @Test
  public void getFileContentReturnsModifiedAndUnmodifiedFiles() throws Exception {
    pushFactory
        .create(admin.newIdent(), testRepo, "Base", "base.txt", "from the parent\n")
        .to("refs/for/master")
        .assertOkStatus();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", pushChange());
    args.addProperty("file_path", "a.txt");
    assertThat(toolText(adminRestSession, "get_file_content", args)).isEqualTo("one\ntwo\n");
    args.addProperty("file_path", "base.txt");
    assertThat(toolText(adminRestSession, "get_file_content", args)).isEqualTo("from the parent\n");

    args.addProperty("file_path", "no/such/file.txt");
    JsonObject missing = toolResult(adminRestSession, "get_file_content", args);
    assertThat(missing.get("isError").getAsBoolean()).isTrue();
    assertThat(text(missing)).startsWith("Not found: ");

    for (String path : new String[] {"dir/", "/etc/passwd", "a".repeat(5000)}) {
      args.addProperty("file_path", path);
      JsonObject invalid = toolResult(adminRestSession, "get_file_content", args);
      assertThat(invalid.get("isError").getAsBoolean()).isTrue();
      assertThat(text(invalid)).startsWith("Bad request: ");
    }
  }

  @Test
  public void getFileContentRefusesBinaryFiles() throws Exception {
    PushOneCommit.Result pushed =
        pushFactory
            .create(admin.newIdent(), testRepo, "Binary", "image.bin", "\u0000\u0001\u0002data")
            .to("refs/for/master");
    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(pushed.getChange().getId().get()));
    args.addProperty("file_path", "image.bin");
    JsonObject result = toolResult(adminRestSession, "get_file_content", args);
    assertThat(result.get("isError").getAsBoolean()).isTrue();
    assertThat(text(result)).contains("binary");
    assertThat(text(result)).doesNotContain("data");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.maxDiffBytes", value = "300")
  public void getFileContentIsTruncatedWithANotice() throws Exception {
    PushOneCommit.Result pushed =
        pushFactory
            .create(admin.newIdent(), testRepo, "Big file", "big.txt", "line\n".repeat(500))
            .to("refs/for/master");
    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(pushed.getChange().getId().get()));
    args.addProperty("file_path", "big.txt");
    String content = toolText(adminRestSession, "get_file_content", args);
    assertThat(content).startsWith("line\nline\n");
    assertThat(content).endsWith("\n[truncated: 2200 of 2500 bytes omitted, limit is 300 bytes]");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.maxResults", value = "2")
  public void listChangeCommentsReturnsPublishedCommentsInPages() throws Exception {
    String change = pushChange();
    for (String message : new String[] {"first", "second", "third"}) {
      CommentInput comment = new CommentInput();
      comment.path = "a.txt";
      comment.line = 1;
      comment.message = message;
      comment.unresolved = true;
      ReviewInput review = new ReviewInput();
      review.comments = ImmutableMap.of("a.txt", List.of(comment));
      gApi.changes().id(change).current().review(review);
    }
    JsonObject args = new JsonObject();
    args.addProperty("change_id", change);
    JsonObject first =
        JsonParser.parseString(toolText(adminRestSession, "list_change_comments", args))
            .getAsJsonObject();
    JsonArray comments = first.getAsJsonArray("comments");
    assertThat(comments).hasSize(2);
    JsonObject comment = comments.get(0).getAsJsonObject();
    assertThat(comment.get("path").getAsString()).isEqualTo("a.txt");
    assertThat(comment.get("line").getAsInt()).isEqualTo(1);
    assertThat(comment.get("patch_set").getAsInt()).isEqualTo(1);
    assertThat(comment.get("unresolved").getAsBoolean()).isTrue();
    assertThat(comment.getAsJsonObject("author").get("username").getAsString())
        .isEqualTo(admin.username());
    assertThat(first.get("next_start").getAsInt()).isEqualTo(2);

    args.addProperty("start", 2);
    JsonObject last =
        JsonParser.parseString(toolText(adminRestSession, "list_change_comments", args))
            .getAsJsonObject();
    assertThat(last.getAsJsonArray("comments")).hasSize(1);
    // Comments of the same second have no chronological order: only check that pages add up.
    List<String> messages = new ArrayList<>();
    for (JsonArray page : List.of(comments, last.getAsJsonArray("comments"))) {
      for (JsonElement entry : page) {
        messages.add(entry.getAsJsonObject().get("message").getAsString());
      }
    }
    assertThat(messages).containsExactly("first", "second", "third");
    assertThat(last.has("truncated")).isFalse();
  }

  @Test
  public void getRelatedChangesReturnsTheChain() throws Exception {
    JsonObject args = new JsonObject();
    args.addProperty("change_id", pushChange());
    assertThat(toolText(adminRestSession, "get_related_changes", args))
        .isEqualTo("{\"changes\":[]}");

    PushOneCommit.Result child =
        pushFactory
            .create(admin.newIdent(), testRepo, "Child", "child.txt", "child\n")
            .to("refs/for/master");
    child.assertOkStatus();
    JsonArray related =
        JsonParser.parseString(toolText(adminRestSession, "get_related_changes", args))
            .getAsJsonObject()
            .getAsJsonArray("changes");
    List<String> numbers = new ArrayList<>();
    for (JsonElement entry : related) {
      numbers.add(entry.getAsJsonObject().get("_change_number").getAsString());
      assertThat(entry.getAsJsonObject().get("status").getAsString()).isEqualTo("NEW");
    }
    // Descendants first, as in the Gerrit UI.
    assertThat(numbers)
        .containsExactly(
            Integer.toString(child.getChange().getId().get()), args.get("change_id").getAsString())
        .inOrder();
  }

  @Test
  public void suggestReviewersFindsAccounts() throws Exception {
    assertThat(
            accountCreator
                .create("suggestme", "suggestme@example.com", "Suggest Me", null)
                .username())
        .isEqualTo("suggestme");
    JsonObject args = new JsonObject();
    args.addProperty("change_id", pushChange());
    args.addProperty("query", "suggestm");
    JsonArray reviewers =
        JsonParser.parseString(toolText(adminRestSession, "suggest_reviewers", args))
            .getAsJsonObject()
            .getAsJsonArray("reviewers");
    assertThat(reviewers).hasSize(1);
    assertThat(
            reviewers.get(0).getAsJsonObject().getAsJsonObject("account").get("name").getAsString())
        .isEqualTo("Suggest Me");
  }

  @Test
  public void changesSubmittedTogetherListsTheChain() throws Exception {
    JsonObject args = new JsonObject();
    String parent = pushChange();
    args.addProperty("change_id", parent);
    assertThat(toolText(adminRestSession, "changes_submitted_together", args))
        .isEqualTo("{\"changes\":[],\"non_visible_changes\":0}");

    PushOneCommit.Result child =
        pushFactory
            .create(admin.newIdent(), testRepo, "Child", "child.txt", "child\n")
            .to("refs/for/master");
    child.assertOkStatus();
    args.addProperty("change_id", Integer.toString(child.getChange().getId().get()));
    List<String> numbers = new ArrayList<>();
    for (JsonElement entry :
        JsonParser.parseString(toolText(adminRestSession, "changes_submitted_together", args))
            .getAsJsonObject()
            .getAsJsonArray("changes")) {
      numbers.add(entry.getAsJsonObject().get("_number").getAsString());
    }
    assertThat(numbers).containsExactly(Integer.toString(child.getChange().getId().get()), parent);
  }

  @Test
  public void listDraftCommentsShowsOnlyTheCallersDrafts() throws Exception {
    grantUseMcp();
    String change = pushChange();
    DraftInput draft = new DraftInput();
    draft.path = "a.txt";
    draft.line = 1;
    draft.message = "Only for me";
    gApi.changes().id(change).current().createDraft(draft);
    JsonObject args = new JsonObject();
    args.addProperty("change_id", change);
    assertThat(toolText(adminRestSession, "list_draft_comments", args)).contains("Only for me");
    assertThat(toolText(userRestSession, "list_draft_comments", args))
        .isEqualTo("{\"comments\":[]}");
  }

  @Test
  public void getBugsFromClReadsTheFooters() throws Exception {
    PushOneCommit.Result pushed =
        pushFactory
            .create(
                admin.newIdent(),
                testRepo,
                "Fix the thing\n\n"
                    + "A bug: in prose is not a footer.\n\n"
                    + "Bug: 999\nis a line of the body.\n\n"
                    + "Bug: 123\n"
                    + "Fixed: b/456, 789\n"
                    + "bug: 123\n",
                "bug.txt",
                "x\n")
            .to("refs/for/master");
    pushed.assertOkStatus();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(pushed.getChange().getId().get()));
    assertThat(toolText(adminRestSession, "get_bugs_from_cl", args))
        .isEqualTo("{\"bugs\":[\"123\",\"b/456\",\"789\"]}");
    args.addProperty("change_id", pushChange());
    assertThat(toolText(adminRestSession, "get_bugs_from_cl", args)).isEqualTo("{\"bugs\":[]}");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void postDraftCommentSavesAPrivateDraft() throws Exception {
    String number = pushChange();
    String change = project.get() + "~" + number;
    JsonObject args =
        JsonParser.parseString("{\"path\":\"a.txt\",\"line\":2,\"message\":\"Draft me\"}")
            .getAsJsonObject();
    args.addProperty("change_id", change);
    for (String revision : new String[] {"current", "1"}) {
      args.addProperty("revision", revision);
      args.addProperty("line", 3);
      // Like a review: the patch set that was read, and a line the file has.
      JsonObject refused = toolResult(adminRestSession, "post_draft_comment", args);
      assertThat(refused.get("isError").getAsBoolean()).isTrue();
      assertThat(text(refused)).startsWith("Bad request: ");
    }
    args.remove("line");
    // Gerrit would save a draft on any path: only files of the revision, as for a review.
    for (String path : new String[] {"no/such/file", "README.md"}) {
      args.addProperty("path", path);
      JsonObject refused = toolResult(adminRestSession, "post_draft_comment", args);
      assertThat(refused.get("isError").getAsBoolean()).isTrue();
      assertThat(text(refused)).startsWith("Bad request: ");
    }
    args.addProperty("path", "a.txt");
    args.addProperty("line", 2);
    assertThat(toolText(adminRestSession, "post_draft_comment", args)).contains("Draft me");

    List<CommentInfo> drafts = gApi.changes().id(number).current().draftsAsList();
    assertThat(drafts.stream().map(c -> c.message).toList()).containsExactly("Draft me");
    assertThat(drafts.get(0).line).isEqualTo(2);
    assertThat(gApi.changes().id(number).commentsRequest().getAsList()).isEmpty();
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void publishDraftsPublishesTheDraftsOfTheRevision() throws Exception {
    String number = pushChange();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", project.get() + "~" + number);
    args.addProperty("revision", "1");
    JsonObject nothing = toolResult(adminRestSession, "publish_drafts", args);
    assertThat(nothing.get("isError").getAsBoolean()).isTrue();
    assertThat(text(nothing)).startsWith("Bad request: ");

    DraftInput draft = new DraftInput();
    draft.path = "a.txt";
    draft.line = 1;
    draft.message = "Now public";
    gApi.changes().id(number).current().createDraft(draft);
    args.addProperty("revision", "current");
    assertThat(toolResult(adminRestSession, "publish_drafts", args).get("isError").getAsBoolean())
        .isTrue();
    args.addProperty("revision", "1");
    // A reply to a comment on the old side of the diff sits on the parent commit.
    ReviewInput.CommentInput old = new ReviewInput.CommentInput();
    old.path = "a.txt";
    old.side = Side.PARENT;
    old.message = "On the old side";
    ReviewInput oldSide = new ReviewInput();
    oldSide.comments = ImmutableMap.of("a.txt", List.of(old));
    gApi.changes().id(number).current().review(oldSide);
    JsonObject reply =
        JsonParser.parseString("{\"path\":\"a.txt\",\"message\":\"Old side reply\"}")
            .getAsJsonObject();
    reply.addProperty("change_id", project.get() + "~" + number);
    reply.addProperty("revision", "1");
    reply.addProperty(
        "in_reply_to", gApi.changes().id(number).commentsRequest().getAsList().get(0).id);
    toolText(adminRestSession, "post_draft_comment", reply);
    assertThat(toolText(adminRestSession, "publish_drafts", args)).isEqualTo("{\"published\":2}");
    assertThat(
            gApi.changes().id(number).commentsRequest().getAsList().stream()
                .map(c -> c.message)
                .toList())
        .containsExactly("On the old side", "Now public", "Old side reply");
    assertThat(gApi.changes().id(number).current().draftsAsList()).isEmpty();
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void createChangeCreatesAnEmptyChangeAsTheCaller() throws Exception {
    JsonObject args = new JsonObject();
    args.addProperty("project", project.get());
    args.addProperty("branch", "master");
    args.addProperty("subject", "Created by an agent");
    JsonObject created =
        JsonParser.parseString(toolText(adminRestSession, "create_change", args)).getAsJsonObject();
    ChangeInfo info = gApi.changes().id(project.get(), created.get("_number").getAsInt()).get();
    assertThat(info.subject).isEqualTo("Created by an agent");
    assertThat(info.owner._accountId).isEqualTo(admin.id().get());
    assertThat(info.workInProgress).isNull();

    // A Change-Id of the caller's choice would let Gerrit tell whether a hidden change has it.
    args.addProperty("subject", "Mine\n\nChange-Id: I8473b95934b5732ac55d26311a706c9c2bde9940\n");
    JsonObject footer = toolResult(adminRestSession, "create_change", args);
    assertThat(footer.get("isError").getAsBoolean()).isTrue();
    assertThat(text(footer)).startsWith("Bad request: ");
    args.addProperty("subject", "\u0001change-id: I8473b95934b5732ac55d26311a706c9c2bde9940");
    assertThat(text(toolResult(adminRestSession, "create_change", args)))
        .startsWith("Bad request: ");
    // A change asked as work in progress is created quietly, on every Gerrit series.
    ProjectWatchInfo watch = new ProjectWatchInfo();
    watch.project = project.get();
    watch.notifyNewChanges = true;
    gApi.accounts().id(user.id().get()).setWatchedProjects(List.of(watch));
    sender.clear();
    args.addProperty("subject", "Quiet");
    args.addProperty("work_in_progress", true);
    toolText(adminRestSession, "create_change", args);
    assertThat(sender.getMessages()).isEmpty();
    args.remove("work_in_progress");

    // Gerrit drops such a line as a comment, and the change would get another subject.
    args.addProperty("subject", "Fix it\u2028#123 again");
    assertThat(text(toolResult(adminRestSession, "create_change", args)))
        .startsWith("Bad request: ");
    args.addProperty("subject", "Created by an agent");

    // Not without the right to upload changes for review.
    grantUseMcp();
    projectOperations
        .project(project)
        .forUpdate()
        .add(block(Permission.PUSH).ref("refs/for/*").group(REGISTERED_USERS))
        .update();
    args.addProperty("subject", "Not allowed");
    JsonObject denied = toolResult(userRestSession, "create_change", args);
    assertThat(denied.get("isError").getAsBoolean()).isTrue();
    assertThat(text(denied)).startsWith("Permission denied: ");
    assertThat(gApi.changes().query("message:\"Not allowed\"").get()).isEmpty();

    // A project the caller cannot see answers as one that does not exist.
    Project.NameKey hidden = projectOperations.newProject().create();
    ConfigInput state = new ConfigInput();
    state.state = ProjectState.HIDDEN;
    gApi.projects().name(hidden.get()).config(state);
    List<String> answers = new ArrayList<>();
    for (String name : new String[] {"no-such-project", hidden.get()}) {
      args.addProperty("project", name);
      JsonObject missing = toolResult(userRestSession, "create_change", args);
      assertThat(missing.get("isError").getAsBoolean()).isTrue();
      answers.add(text(missing).replace(name, "X"));
    }
    assertThat(answers).containsExactly("Not found: no visible project \"X\"", answers.get(0));
    args.addProperty("project", project.get());
    args.addProperty("branch", "no-such-branch");
    assertThat(toolResult(adminRestSession, "create_change", args).get("isError").getAsBoolean())
        .isTrue();
  }

  @Test
  public void getMostRecentClReturnsTheLastChangeOfAUser() throws Exception {
    gApi.changes().create(new ChangeInput(project.get(), "master", "Older subject"));
    gApi.changes().create(new ChangeInput(project.get(), "master", "Newer subject"));
    JsonObject args = new JsonObject();
    args.addProperty("user", admin.username());
    String recent = toolText(adminRestSession, "get_most_recent_cl", args);
    assertThat(recent).contains("Newer subject");
    assertThat(recent).doesNotContain("Older subject");
    args.addProperty("user", user.username());
    assertThat(toolText(adminRestSession, "get_most_recent_cl", args))
        .isEqualTo("{\"changes\":[]}");
    args.addProperty("user", "self\" OR is:open OR owner:\"x");
    assertThat(text(toolResult(adminRestSession, "get_most_recent_cl", args)))
        .startsWith("Bad request: ");
  }

  @Test
  public void queryChangesByDateAndFiltersBuildsTheQuery() throws Exception {
    gApi.changes().create(new ChangeInput(project.get(), "master", "Dated subject"));
    JsonObject args = new JsonObject();
    args.addProperty("start_date", "2000-01-01");
    args.addProperty("end_date", "2100-01-01");
    // Other tests merge changes on this server: look at this project only.
    args.addProperty("project", project.get());
    // Merged changes by default.
    assertThat(toolText(adminRestSession, "query_changes_by_date_and_filters", args))
        .isEqualTo("{\"changes\":[]}");
    args.addProperty("status", "open");
    args.addProperty("message_substring", "Dated");
    assertThat(toolText(adminRestSession, "query_changes_by_date_and_filters", args))
        .contains("Dated subject");
    args.addProperty("message_substring", "Absent");
    assertThat(toolText(adminRestSession, "query_changes_by_date_and_filters", args))
        .isEqualTo("{\"changes\":[]}");
    args.addProperty("end_date", "2000-01-02");
    args.addProperty("message_substring", "Dated");
    assertThat(toolText(adminRestSession, "query_changes_by_date_and_filters", args))
        .isEqualTo("{\"changes\":[]}");
    for (String[] bad :
        new String[][] {
          {"start_date", "yesterday"},
          {"start_date", "2026-02-30"},
          {"project", "^.*"},
          {"message_substring", "^1.2.3"},
          {"message_substring", "C:\\temp"},
          {"status", "open OR is:private"},
          {"project", "p\" OR is:open OR project:\"q"}
        }) {
      JsonObject wrong = args.deepCopy();
      wrong.addProperty(bad[0], bad[1]);
      assertThat(text(toolResult(adminRestSession, "query_changes_by_date_and_filters", wrong)))
          .startsWith("Bad request: ");
    }
  }

  @Test
  public void getRevisionCommitIsTheCommitOfTheRevision() throws Exception {
    JsonObject args = new JsonObject();
    args.addProperty("change_id", pushChange());
    String commit = toolText(adminRestSession, "get_revision_commit", args);
    assertThat(commit).isEqualTo(toolText(adminRestSession, "get_commit_message", args));
    assertThat(commit).contains("\"parents\"");
  }

  @Test
  public void getGitParentChangesReturnsTheDirectParents() throws Exception {
    String grandparent = pushChange();
    PushOneCommit.Result parent =
        pushFactory
            .create(admin.newIdent(), testRepo, "Parent", "p.txt", "p\n")
            .to("refs/for/master");
    parent.assertOkStatus();
    PushOneCommit.Result child =
        pushFactory
            .create(admin.newIdent(), testRepo, "Child", "c2.txt", "c\n")
            .to("refs/for/master");
    child.assertOkStatus();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(child.getChange().getId().get()));
    JsonArray parents =
        JsonParser.parseString(toolText(adminRestSession, "get_git_parent_changes", args))
            .getAsJsonObject()
            .getAsJsonArray("changes");
    assertThat(parents).hasSize(1);
    assertThat(parents.get(0).getAsJsonObject().get("_number").getAsInt())
        .isEqualTo(parent.getChange().getId().get());
    // Paged as a query: the page after the only parent is empty.
    args.addProperty("start", 1);
    assertThat(toolText(adminRestSession, "get_git_parent_changes", args))
        .isEqualTo("{\"changes\":[]}");
    args.remove("start");
    args.addProperty("change_id", grandparent);
    assertThat(toolText(adminRestSession, "get_git_parent_changes", args))
        .isEqualTo("{\"changes\":[]}");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void abandonChangeAbandonsAsTheCaller() throws Exception {
    grantUseMcp();
    String number = pushChange();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", project.get() + "~" + number);
    args.addProperty("message", "No longer needed");
    // Not the owner, not an administrator.
    assertThat(text(toolResult(userRestSession, "abandon_change", args)))
        .startsWith("Permission denied: ");
    assertThat(gApi.changes().id(number).get().status).isEqualTo(ChangeStatus.NEW);

    assertThat(toolText(adminRestSession, "abandon_change", args))
        .isEqualTo("{\"status\":\"ABANDONED\"}");
    ChangeInfo info = gApi.changes().id(number).get();
    assertThat(info.status).isEqualTo(ChangeStatus.ABANDONED);
    assertThat(Iterables.getLast(info.messages).message).contains("No longer needed");
    assertThat(text(toolResult(adminRestSession, "abandon_change", args))).startsWith("Conflict: ");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void revertToolsCreateRevertsOfMergedChanges() throws Exception {
    String number = pushChange();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", project.get() + "~" + number);
    // Only a merged change can be reverted.
    for (String tool : new String[] {"revert_change", "revert_submission"}) {
      assertThat(toolResult(adminRestSession, tool, args).get("isError").getAsBoolean()).isTrue();
    }
    gApi.changes().id(number).current().review(ReviewInput.approve());
    gApi.changes().id(number).current().submit();

    args.addProperty(
        "message", "Revert it\n\nChange-Id: I8473b95934b5732ac55d26311a706c9c2bde9940");
    for (String tool : new String[] {"revert_change", "revert_submission"}) {
      assertThat(text(toolResult(adminRestSession, tool, args))).startsWith("Bad request: ");
    }
    args.addProperty("message", "Revert it\n\nIt broke the build.");
    JsonObject revert =
        JsonParser.parseString(toolText(adminRestSession, "revert_change", args)).getAsJsonObject();
    ChangeInfo created = gApi.changes().id(project.get(), revert.get("_number").getAsInt()).get();
    assertThat(created.subject).isEqualTo("Revert it");
    assertThat(created.revertOf).isEqualTo(Integer.parseInt(number));
    assertThat(created.status).isEqualTo(ChangeStatus.NEW);

    args.remove("message");
    JsonArray reverts =
        JsonParser.parseString(toolText(adminRestSession, "revert_submission", args))
            .getAsJsonObject()
            .getAsJsonArray("revert_changes");
    assertThat(reverts).hasSize(1);
    assertThat(gApi.changes().query("revertof:" + number).get()).hasSize(2);
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void draftDeletionToolsDeleteOnlyTheCallersDrafts() throws Exception {
    grantUseMcp();
    String number = pushChange();
    List<String> ids = new ArrayList<>();
    for (String message : new String[] {"First draft", "Second draft", "Third draft"}) {
      DraftInput draft = new DraftInput();
      draft.path = "a.txt";
      draft.message = message;
      ids.add(gApi.changes().id(number).current().createDraft(draft).get().id);
    }
    JsonObject all = new JsonObject();
    all.addProperty("change_id", project.get() + "~" + number);
    JsonObject args = all.deepCopy();
    args.addProperty("draft_id", ids.get(0));
    // Another user has no such draft, and none at all.
    assertThat(text(toolResult(userRestSession, "delete_draft_comment", args)))
        .startsWith("Not found: ");
    assertThat(toolText(userRestSession, "delete_draft_comments", all))
        .isEqualTo("{\"deleted\":0,\"failed\":[]}");
    assertThat(gApi.changes().id(number).draftsAsList()).hasSize(3);

    toolText(adminRestSession, "delete_draft_comment", args);
    assertThat(gApi.changes().id(number).draftsAsList().stream().map(c -> c.message).toList())
        .containsExactly("Second draft", "Third draft");
    assertThat(text(toolResult(adminRestSession, "delete_draft_comment", args)))
        .startsWith("Not found: ");
    assertThat(toolText(adminRestSession, "delete_draft_comments", all))
        .isEqualTo("{\"deleted\":2,\"failed\":[]}");
    assertThat(gApi.changes().id(number).draftsAsList()).isEmpty();
  }

  @Test
  public void writeToolsAreRefusedByDefault() throws Exception {
    String change = pushChange();
    for (String tool : WRITE_TOOLS) {
      JsonObject args = new JsonObject();
      args.addProperty("change_id", change);
      args.addProperty("topic", "sneaky");
      RestResponse response = adminRestSession.post(ENDPOINT, toolCall(tool, args));
      assertThat(errorCode(response)).isEqualTo(JsonRpc.INVALID_PARAMS);
    }
    assertThat(gApi.changes().id(change).topic()).isEmpty();
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void writeToolsAreListedWhenEnabled() throws Exception {
    List<String> writable = new ArrayList<>();
    for (JsonElement tool : result(adminRestSession, "tools/list", null).getAsJsonArray("tools")) {
      JsonObject t = tool.getAsJsonObject();
      if (!t.getAsJsonObject("annotations").get("readOnlyHint").getAsBoolean()) {
        writable.add(t.get("name").getAsString());
      }
    }
    assertThat(writable).containsExactlyElementsIn(WRITE_TOOLS).inOrder();
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void writeToolsNeedTheProjectOfTheChange() throws Exception {
    // A number alone can name a change of another project on servers with imported changes.
    String number = pushChange();
    for (String id : new String[] {number, gApi.changes().id(number).get().changeId}) {
      JsonObject args = new JsonObject();
      args.addProperty("change_id", id);
      args.addProperty("topic", "wrong-change");
      JsonObject refused = toolResult(adminRestSession, "set_topic", args);
      assertThat(refused.get("isError").getAsBoolean()).isTrue();
      assertThat(text(refused)).startsWith("Bad request: ");
      assertThat(text(refused)).contains("project~number");
    }
    assertThat(gApi.changes().id(number).topic()).isEmpty();
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void setTopicSetsTheTopicAsTheCaller() throws Exception {
    grantUseMcp();
    String change = project.get() + "~" + pushChange();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", change);
    args.addProperty("topic", "my-feature");
    // The other user is neither the owner nor allowed to edit topics.
    JsonObject denied = toolResult(userRestSession, "set_topic", args);
    assertThat(denied.get("isError").getAsBoolean()).isTrue();
    assertThat(text(denied)).startsWith("Permission denied: ");
    assertThat(gApi.changes().id(change).topic()).isEmpty();

    assertThat(toolText(adminRestSession, "set_topic", args))
        .isEqualTo("{\"topic\":\"my-feature\"}");
    assertThat(gApi.changes().id(change).topic()).isEqualTo("my-feature");

    // Gerrit trims the topic, takes an empty one as a removal (not offered) and rewrites
    // control characters: such a topic would not be stored as it was given.
    for (String topic : new String[] {"\u0000", "release\ncandidate"}) {
      args.addProperty("topic", topic);
      JsonObject refused = toolResult(adminRestSession, "set_topic", args);
      assertThat(refused.get("isError").getAsBoolean()).isTrue();
      assertThat(text(refused)).startsWith("Bad request: ");
      assertThat(gApi.changes().id(change).topic()).isEqualTo("my-feature");
    }
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void setHashtagsAddsAndRemovesAsTheCaller() throws Exception {
    grantUseMcp();
    String change = project.get() + "~" + pushChange();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", change);
    JsonArray add = new JsonArray();
    add.add("backend");
    add.add("urgent");
    args.add("add", add);
    JsonObject denied = toolResult(userRestSession, "set_hashtags", args);
    assertThat(denied.get("isError").getAsBoolean()).isTrue();
    assertThat(text(denied)).startsWith("Permission denied: ");
    assertThat(gApi.changes().id(change).getHashtags()).isEmpty();

    assertThat(toolText(adminRestSession, "set_hashtags", args))
        .isEqualTo("{\"added\":[\"backend\",\"urgent\"],\"removed\":[]}");
    assertThat(gApi.changes().id(change).getHashtags()).containsExactly("backend", "urgent");

    args.remove("add");
    JsonArray remove = new JsonArray();
    remove.add("urgent");
    args.add("remove", remove);
    toolText(adminRestSession, "set_hashtags", args);
    assertThat(gApi.changes().id(change).getHashtags()).containsExactly("backend");

    // Asking for the same hashtag both ways would toggle it on every retry.
    args.add("add", JsonParser.parseString("[\"backend\"]"));
    args.add("remove", JsonParser.parseString("[\"backend\"]"));
    JsonObject both = toolResult(adminRestSession, "set_hashtags", args);
    assertThat(both.get("isError").getAsBoolean()).isTrue();
    assertThat(text(both)).startsWith("Bad request: ");

    // Nothing to do, or a hashtag Gerrit would store differently from what was asked.
    for (String invalid :
        new String[] {"[]", "[\"#tag\"]", "[\" tag\"]", "[\"a,b\"]", "[\"a\\nb\"]"}) {
      args.remove("remove");
      args.add("add", JsonParser.parseString(invalid));
      JsonObject refused = toolResult(adminRestSession, "set_hashtags", args);
      assertThat(refused.get("isError").getAsBoolean()).isTrue();
      assertThat(text(refused)).startsWith("Bad request: ");
    }
    assertThat(gApi.changes().id(change).getHashtags()).containsExactly("backend");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void workInProgressIsSetAndClearedAsTheCaller() throws Exception {
    grantUseMcp();
    String change = project.get() + "~" + pushChange();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", change);
    args.addProperty("message", "Still missing tests");
    JsonObject denied = toolResult(userRestSession, "set_work_in_progress", args);
    assertThat(denied.get("isError").getAsBoolean()).isTrue();
    assertThat(text(denied)).startsWith("Permission denied: ");
    assertThat(gApi.changes().id(change).get().workInProgress).isNull();

    assertThat(toolText(adminRestSession, "set_work_in_progress", args))
        .isEqualTo("{\"work_in_progress\":true}");
    ChangeInfo wip = gApi.changes().id(change).get();
    assertThat(wip.workInProgress).isTrue();
    assertThat(wip.messages.stream().anyMatch(m -> m.message.contains("Still missing tests")))
        .isTrue();
    // Gerrit refuses what is already done; the agent is told so.
    JsonObject again = toolResult(adminRestSession, "set_work_in_progress", args);
    assertThat(again.get("isError").getAsBoolean()).isTrue();
    assertThat(text(again)).startsWith("Conflict: ");

    args.addProperty("message", "Tests added");
    JsonObject deniedReady = toolResult(userRestSession, "set_ready_for_review", args);
    assertThat(deniedReady.get("isError").getAsBoolean()).isTrue();
    assertThat(text(deniedReady)).startsWith("Permission denied: ");
    assertThat(gApi.changes().id(change).get().workInProgress).isTrue();

    assertThat(toolText(adminRestSession, "set_ready_for_review", args))
        .isEqualTo("{\"work_in_progress\":false}");
    assertThat(gApi.changes().id(change).get().workInProgress).isNull();
    JsonObject readyAgain = toolResult(adminRestSession, "set_ready_for_review", args);
    assertThat(readyAgain.get("isError").getAsBoolean()).isTrue();
    assertThat(text(readyAgain)).startsWith("Conflict: ");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void addReviewerAddsAnAccount() throws Exception {
    String change = project.get() + "~" + pushChange();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", change);
    args.addProperty("reviewer", "nobody-by-that-name");
    JsonObject unknown = toolResult(adminRestSession, "add_reviewer", args);
    assertThat(unknown.get("isError").getAsBoolean()).isTrue();
    assertThat(text(unknown)).contains("nobody-by-that-name");
    assertThat(gApi.changes().id(change).get().reviewers).isEmpty();

    // Only one account at a time: a group would add, and give access to, all its members.
    args.addProperty("reviewer", "Registered Users");
    JsonObject group = toolResult(adminRestSession, "add_reviewer", args);
    assertThat(group.get("isError").getAsBoolean()).isTrue();
    assertThat(text(group)).startsWith("Not found: ");

    // Gerrit also matches full names: someone else than the user meant could be added.
    args.addProperty("reviewer", user.fullName());
    JsonObject byName = toolResult(adminRestSession, "add_reviewer", args);
    assertThat(byName.get("isError").getAsBoolean()).isTrue();
    assertThat(text(byName)).startsWith("Not found: ");

    // Gerrit resolves usernames before emails: a username shaped like someone's email address
    // must not be taken for that person.
    assertThat(
            accountCreator
                .create("jane@example.com", "impostor@example.com", "Impostor", null)
                .username())
        .isEqualTo("jane@example.com");
    args.addProperty("reviewer", "jane@example.com");
    JsonObject impostor = toolResult(adminRestSession, "add_reviewer", args);
    assertThat(impostor.get("isError").getAsBoolean()).isTrue();
    assertThat(text(impostor)).startsWith("Not found: ");
    assertThat(gApi.changes().id(change).get().reviewers).isEmpty();

    // Same with another case: Gerrit tells "Jane2@" from "jane2@" by default.
    assertThat(
            accountCreator
                .create("Jane2@example.com", "jane2@example.com", "Impostor 2", null)
                .username())
        .isEqualTo("Jane2@example.com");
    // Digits are an account number, never a username: Gerrit looks numbers up first.
    assertThat(accountCreator.create("424242", "digits@example.com", "Digits", null).username())
        .isEqualTo("424242");
    for (String reviewer : new String[] {"Jane2@example.com", "424242"}) {
      args.addProperty("reviewer", reviewer);
      JsonObject refused = toolResult(adminRestSession, "add_reviewer", args);
      assertThat(refused.get("isError").getAsBoolean()).isTrue();
      assertThat(text(refused)).startsWith("Not found: ");
    }
    assertThat(gApi.changes().id(change).get().reviewers).isEmpty();

    // Gerrit can fall back to a group named like the account number.
    String userId = Integer.toString(user.id().get());
    gApi.groups().create(userId);
    args.addProperty("reviewer", userId);
    JsonObject collision = toolResult(adminRestSession, "add_reviewer", args);
    assertThat(collision.get("isError").getAsBoolean()).isTrue();
    assertThat(text(collision)).startsWith("Conflict: ");
    assertThat(gApi.changes().id(change).get().reviewers).isEmpty();
    gApi.groups().id(userId).name("renamed-" + userId);

    args.addProperty("reviewer", user.email());
    toolText(adminRestSession, "add_reviewer", args);
    gApi.changes().id(change).reviewer(userId).remove();

    args.addProperty("reviewer", user.username());
    JsonObject added =
        JsonParser.parseString(toolText(adminRestSession, "add_reviewer", args)).getAsJsonObject();
    assertThat(
            added
                .getAsJsonArray("reviewers")
                .get(0)
                .getAsJsonObject()
                .get("_account_id")
                .getAsInt())
        .isEqualTo(user.id().get());
    assertThat(gApi.changes().id(change).reviewers().get(0)._accountId).isEqualTo(user.id().get());
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void postReviewCommentPublishesMessageVoteAndInlineComments() throws Exception {
    grantUseMcp();
    String change = project.get() + "~" + pushChange();
    JsonObject args =
        JsonParser.parseString(
                "{\"revision\":\"1\",\"message\":\"Looks"
                    + " close\",\"labels\":{\"Code-Review\":1},\"comments\":[{\"path\":\"a.txt\",\"line\":2,\"message\":\"Rename"
                    + " this\",\"unresolved\":true},{\"path\":\"c.txt\",\"message\":\"About the"
                    + " whole file\"}]}")
            .getAsJsonObject();
    args.addProperty("change_id", change);
    args.addProperty("revision", "1");
    JsonObject posted =
        JsonParser.parseString(toolText(userRestSession, "post_review_comment", args))
            .getAsJsonObject();
    assertThat(posted.getAsJsonObject("labels").get("Code-Review").getAsInt()).isEqualTo(1);

    ChangeInfo info = gApi.changes().id(change).get();
    assertThat(info.labels.get("Code-Review").all.stream().anyMatch(v -> v.value == 1)).isTrue();
    assertThat(info.messages.stream().anyMatch(m -> m.message.contains("Looks close"))).isTrue();
    List<CommentInfo> comments = gApi.changes().id(change).commentsRequest().getAsList();
    assertThat(comments).hasSize(2);
    CommentInfo inline =
        comments.stream().filter(c -> c.path.equals("a.txt")).findFirst().orElseThrow();
    assertThat(inline.line).isEqualTo(2);
    assertThat(inline.message).isEqualTo("Rename this");
    assertThat(inline.unresolved).isTrue();
    assertThat(inline.author._accountId).isEqualTo(user.id().get());

    // A second thread on the same line; both get the same reply, and both replies are kept.
    JsonObject second =
        JsonParser.parseString(
                "{\"comments\":[{\"path\":\"a.txt\",\"line\":2,\"message\":\"And test it\","
                    + "\"unresolved\":true}]}")
            .getAsJsonObject();
    second.addProperty("change_id", change);
    second.addProperty("revision", "1");
    toolText(userRestSession, "post_review_comment", second);
    String other =
        gApi.changes().id(change).commentsRequest().getAsList().stream()
            .filter(c -> c.message.equals("And test it"))
            .findFirst()
            .orElseThrow()
            .id;
    for (String parent : new String[] {inline.id, other}) {
      JsonObject reply =
          JsonParser.parseString(
                  "{\"comments\":[{\"path\":\"a.txt\",\"line\":2,\"message\":\"Done\","
                      + "\"unresolved\":false}]}")
              .getAsJsonObject();
      reply.addProperty("change_id", change);
      reply.addProperty("revision", "1");
      reply.getAsJsonArray("comments").get(0).getAsJsonObject().addProperty("in_reply_to", parent);
      toolText(adminRestSession, "post_review_comment", reply);
    }
    List<CommentInfo> done =
        gApi.changes().id(change).commentsRequest().getAsList().stream()
            .filter(c -> c.message.equals("Done"))
            .toList();
    assertThat(done.stream().map(c -> c.inReplyTo).toList()).containsExactly(inline.id, other);
    assertThat(done.stream().allMatch(c -> !c.unresolved)).isTrue();

    // A reply belongs to the patch set of its parent: on another one Gerrit would lose the
    // thread state, or refuse, depending on its version.
    gApi.changes().id(change).edit().modifyFile("a.txt", RawInputUtil.create("one\ntwo\nthree\n"));
    gApi.changes().id(change).edit().publish();
    JsonObject late =
        JsonParser.parseString(
                "{\"comments\":[{\"path\":\"a.txt\",\"line\":2,\"message\":\"Really?\"}]}")
            .getAsJsonObject();
    late.addProperty("change_id", change);
    late.addProperty("revision", "2");
    late.getAsJsonArray("comments").get(0).getAsJsonObject().addProperty("in_reply_to", other);
    JsonObject refused = toolResult(adminRestSession, "post_review_comment", late);
    assertThat(refused.get("isError").getAsBoolean()).isTrue();
    assertThat(text(refused)).startsWith("Bad request: ");
    late.addProperty("revision", "1");
    toolText(adminRestSession, "post_review_comment", late);
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void postReviewCommentPutsAReplyWhereItsParentIs() throws Exception {
    String change = project.get() + "~" + pushChange();
    CommentInput parent = new CommentInput();
    parent.path = "a.txt";
    parent.side = Side.PARENT;
    parent.message = "Why was the old file dropped?";
    parent.unresolved = true;
    ReviewInput review = new ReviewInput();
    review.comments = ImmutableMap.of("a.txt", List.of(parent));
    gApi.changes().id(change).current().review(review);
    String parentId = gApi.changes().id(change).commentsRequest().getAsList().get(0).id;

    JsonObject args =
        JsonParser.parseString(
                "{\"comments\":[{\"path\":\"a.txt\",\"line\":2,\"message\":\"It moved\"}]}")
            .getAsJsonObject();
    args.addProperty("change_id", change);
    args.addProperty("revision", "1");
    args.getAsJsonArray("comments").get(0).getAsJsonObject().addProperty("in_reply_to", parentId);
    toolText(adminRestSession, "post_review_comment", args);
    CommentInfo reply =
        gApi.changes().id(change).commentsRequest().getAsList().stream()
            .filter(c -> c.message.equals("It moved"))
            .findFirst()
            .orElseThrow();
    assertThat(reply.side).isEqualTo(Side.PARENT);
    // The parent is about the whole file: so is the reply, whatever line was given.
    assertThat(reply.line).isNull();
    assertThat(reply.unresolved).isTrue();
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void postReviewCommentLeavesDraftsAlone() throws Exception {
    String change = project.get() + "~" + pushChange();
    DraftInput draft = new DraftInput();
    draft.path = "a.txt";
    draft.line = 1;
    draft.message = "Not ready to be said";
    gApi.changes().id(change).current().createDraft(draft);

    JsonObject args =
        JsonParser.parseString(
                "{\"comments\":[{\"path\":\"a.txt\",\"line\":2,\"message\":\"Public\"}]}")
            .getAsJsonObject();
    args.addProperty("change_id", change);
    args.addProperty("revision", "1");
    toolText(adminRestSession, "post_review_comment", args);

    List<CommentInfo> published = gApi.changes().id(change).commentsRequest().getAsList();
    assertThat(published.stream().map(c -> c.message).toList()).containsExactly("Public");
    assertThat(
            gApi.changes().id(change).current().draftsAsList().stream()
                .map(c -> c.message)
                .toList())
        .containsExactly("Not ready to be said");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void postReviewCommentChecksLinesAgainstTheFile() throws Exception {
    String change = project.get() + "~" + pushChange();
    // a.txt is "one\ntwo\n": two lines, although Gerrit's diff counts a third, empty one.
    for (int line : new int[] {1, 2}) {
      JsonObject args =
          JsonParser.parseString(
                  "{\"comments\":[{\"path\":\"a.txt\",\"line\":" + line + ",\"message\":\"ok\"}]}")
              .getAsJsonObject();
      args.addProperty("change_id", change);
      args.addProperty("revision", "1");
      toolText(adminRestSession, "post_review_comment", args);
    }
    JsonObject past =
        JsonParser.parseString(
                "{\"comments\":[{\"path\":\"a.txt\",\"line\":3,\"message\":\"past the end\"}]}")
            .getAsJsonObject();
    past.addProperty("change_id", change);
    past.addProperty("revision", "1");
    JsonObject refused = toolResult(adminRestSession, "post_review_comment", past);
    assertThat(refused.get("isError").getAsBoolean()).isTrue();
    assertThat(text(refused)).startsWith("Bad request: ");

    // Lines of the commit message are those of its diff, which has headers the content lacks:
    // pseudo-files are not checked.
    JsonObject subject =
        JsonParser.parseString(
                "{\"comments\":[{\"path\":\"/COMMIT_MSG\",\"line\":7,\"message\":\"msg\"}]}")
            .getAsJsonObject();
    subject.addProperty("change_id", change);
    subject.addProperty("revision", "1");
    toolText(adminRestSession, "post_review_comment", subject);

    // A binary file has no lines to comment on, only the file.
    PushOneCommit.Result binary =
        pushFactory
            .create(admin.newIdent(), testRepo, "Binary", "image.bin", "\u0000\u0001\ndata\n")
            .to("refs/for/master");
    binary.assertOkStatus();
    JsonObject onBinary =
        JsonParser.parseString(
                "{\"comments\":[{\"path\":\"image.bin\",\"line\":1,\"message\":\"bin\"}]}")
            .getAsJsonObject();
    onBinary.addProperty("change_id", project.get() + "~" + binary.getChange().getId().get());
    onBinary.addProperty("revision", "1");
    JsonObject noLine = toolResult(adminRestSession, "post_review_comment", onBinary);
    assertThat(noLine.get("isError").getAsBoolean()).isTrue();
    assertThat(text(noLine)).startsWith("Bad request: ");
    onBinary.getAsJsonArray("comments").get(0).getAsJsonObject().remove("line");
    toolText(adminRestSession, "post_review_comment", onBinary);

    // Without a final newline the last line is a real one.
    PushOneCommit.Result unterminated =
        pushFactory
            .create(admin.newIdent(), testRepo, "No newline", "n.txt", "one\ntwo")
            .to("refs/for/master");
    unterminated.assertOkStatus();
    for (int line : new int[] {2, 3}) {
      JsonObject args =
          JsonParser.parseString(
                  "{\"comments\":[{\"path\":\"n.txt\",\"line\":" + line + ",\"message\":\"n\"}]}")
              .getAsJsonObject();
      args.addProperty("change_id", project.get() + "~" + unterminated.getChange().getId().get());
      args.addProperty("revision", "1");
      assertThat(
              toolResult(adminRestSession, "post_review_comment", args)
                  .get("isError")
                  .getAsBoolean())
          .isEqualTo(line == 3);
    }

    // A change that deletes a file of its parent: no line to comment on, only the file.
    pushFactory
        .create(admin.newIdent(), testRepo, "Create", "f.txt", "one\n")
        .to("refs/for/master")
        .assertOkStatus();
    PushOneCommit.Result child =
        pushFactory
            .create(admin.newIdent(), testRepo, "Edit", "f.txt", "two\n")
            .to("refs/for/master");
    child.assertOkStatus();
    String deletion = project.get() + "~" + child.getChange().getId().get();
    gApi.changes().id(deletion).edit().deleteFile("f.txt");
    gApi.changes().id(deletion).edit().publish();
    JsonObject deleted =
        JsonParser.parseString(
                "{\"comments\":[{\"path\":\"f.txt\",\"line\":1,\"message\":\"gone\"}]}")
            .getAsJsonObject();
    deleted.addProperty("change_id", deletion);
    deleted.addProperty("revision", "2");
    JsonObject gone = toolResult(adminRestSession, "post_review_comment", deleted);
    assertThat(gone.get("isError").getAsBoolean()).isTrue();
    assertThat(text(gone)).startsWith("Bad request: ");
    deleted.getAsJsonArray("comments").get(0).getAsJsonObject().remove("line");
    JsonObject onFile = toolResult(adminRestSession, "post_review_comment", deleted);
    assertWithMessage(text(onFile)).that(onFile.get("isError").getAsBoolean()).isFalse();
    assertThat(
            gApi.changes().id(deletion).commentsRequest().getAsList().stream()
                .map(c -> c.message)
                .toList())
        .containsExactly("gone");
    assertThat(gApi.changes().id(change).commentsRequest().getAsList()).hasSize(3);
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void postReviewCommentRefusesWhatGerritRefuses() throws Exception {
    String change = project.get() + "~" + pushChange();
    String[] invalid = {
      "{}",
      // A review names the patch set that was read: "current" may be a newer one.
      "{\"revision\":\"current\",\"message\":\"kept out\"}",
      "{\"revision\":\"current\",\"message\":\"kept out\",\"labels\":{\"Code-Review\":1}}",
      // A line the file does not have, or a line of a file the revision deletes.
      "{\"message\":\"kept out\",\"comments\":[{\"path\":\"a.txt\",\"line\":999,"
          + "\"message\":\"x\"}]}",
      "{\"comments\":[],\"labels\":{}}",
      "{\"comments\":[{\"path\":\"a.txt\",\"message\":\"x\",\"in_reply_to\":\"nope\"}]}",
      "{\"revision\":\"1\",\"labels\":{\"Code-Review\":5}}",
      "{\"revision\":\"1\",\"labels\":{\"No-Such-Label\":1}}",
      "{\"comments\":[{\"path\":\"no/such/file\",\"message\":\"x\"}]}",
      // Nothing of a refused review is published, not even its valid parts.
      "{\"revision\":\"1\",\"message\":\"kept out\",\"labels\":{\"Code-Review\":5}}",
      "{\"message\":\"kept out\",\"comments\":[{\"path\":\"no/such/file\","
          + "\"message\":\"x\"}]}",
    };
    for (String json : invalid) {
      JsonObject args = JsonParser.parseString(json).getAsJsonObject();
      args.addProperty("change_id", change);
      if (!args.has("revision")) {
        args.addProperty("revision", "1");
      }
      JsonObject refused = toolResult(adminRestSession, "post_review_comment", args);
      assertWithMessage(json).that(refused.get("isError").getAsBoolean()).isTrue();
      assertThat(text(refused)).startsWith("Bad request: ");
    }
    // A vote the caller may not cast: Gerrit refuses, and the message is not published either.
    grantUseMcp();
    JsonObject tooHigh =
        JsonParser.parseString(
                "{\"revision\":\"1\",\"message\":\"kept out\",\"labels\":{\"Code-Review\":2}}")
            .getAsJsonObject();
    tooHigh.addProperty("change_id", change);
    tooHigh.addProperty("revision", "1");
    JsonObject denied = toolResult(userRestSession, "post_review_comment", tooHigh);
    assertThat(denied.get("isError").getAsBoolean()).isTrue();
    assertThat(text(denied)).startsWith("Permission denied: ");
    assertThat(gApi.changes().id(change).get().labels.get("Code-Review").all).isNull();

    assertThat(gApi.changes().id(change).commentsRequest().getAsList()).isEmpty();
    assertThat(
            gApi.changes().id(change).get().messages.stream()
                .anyMatch(m -> m.message.contains("kept out")))
        .isFalse();
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void hiddenChangeIsNeitherReadNorWrittenByProjectAndNumber() throws Exception {
    grantUseMcp();
    Project.NameKey hidden = projectOperations.newProject().create();
    PushOneCommit.Result pushed =
        pushFactory
            .create(admin.newIdent(), cloneProject(hidden), "Hidden subject", "a.txt", "secret\n")
            .to("refs/for/master");
    pushed.assertOkStatus();
    String id = hidden.get() + "~" + pushed.getChange().getId().get();
    projectOperations
        .project(hidden)
        .forUpdate()
        .add(block(Permission.READ).ref("refs/*").group(REGISTERED_USERS))
        .update();
    for (String tool : new String[] {"get_change_details", "set_topic"}) {
      JsonObject args = new JsonObject();
      args.addProperty("change_id", id);
      if (tool.equals("set_topic")) {
        args.addProperty("topic", "leak");
      }
      JsonObject result = toolResult(userRestSession, tool, args);
      assertThat(result.get("isError").getAsBoolean()).isTrue();
      assertThat(text(result)).startsWith("Not found: ");
      assertThat(text(result)).doesNotContain("Hidden subject");
    }
    assertThat(gApi.changes().id(id).topic()).isEmpty();
  }

  @Test
  public void changeIsFoundByProjectAndNumberWhateverTheProjectName() throws Exception {
    // Gerrit reads "project~number" as URL-encoded: a "+" in it would become a space.
    Project.NameKey plus = projectOperations.newProject().name("lib+c++").create();
    PushOneCommit.Result pushed =
        pushFactory
            .create(admin.newIdent(), cloneProject(plus), "In a plus project", "a.txt", "a\n")
            .to("refs/for/master");
    pushed.assertOkStatus();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", plus.get() + "~" + pushed.getChange().getId().get());
    assertThat(toolText(adminRestSession, "get_change_details", args))
        .contains("In a plus project");
  }

  @Test
  public void revisionToolsDoNotRevealInvisibleChanges() throws Exception {
    grantUseMcp();
    Project.NameKey hidden = projectOperations.newProject().create();
    PushOneCommit.Result pushed =
        pushFactory
            .create(admin.newIdent(), cloneProject(hidden), "Hidden subject", "a.txt", "secret\n")
            .to("refs/for/master");
    pushed.assertOkStatus();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(pushed.getChange().getId().get()));
    args.addProperty("file_path", "a.txt");
    List<JsonObject> calls = new ArrayList<>();
    for (String tool : REVISION_TOOLS) {
      JsonObject toolArgs = args.deepCopy();
      if (!FILE_TOOLS.contains(tool)) {
        toolArgs.remove("file_path");
      }
      calls.add(toolArgs);
      // The same call succeeds while the project is readable.
      toolText(userRestSession, tool, toolArgs);
    }
    projectOperations
        .project(hidden)
        .forUpdate()
        .add(block(Permission.READ).ref("refs/*").group(REGISTERED_USERS))
        .update();
    for (int i = 0; i < REVISION_TOOLS.length; i++) {
      JsonObject result = toolResult(userRestSession, REVISION_TOOLS[i], calls.get(i));
      assertThat(result.get("isError").getAsBoolean()).isTrue();
      assertThat(text(result)).startsWith("Not found: ");
      assertThat(text(result)).doesNotContain("Hidden subject");
      assertThat(text(result)).doesNotContain("secret");
      assertThat(text(result)).doesNotContain(hidden.get());
    }
  }

  @Test
  public void getSelfReturnsTheCaller() throws Exception {
    grantUseMcp();
    JsonObject self = json(toolText(userRestSession, "get_self", new JsonObject()));
    assertThat(self.get("_account_id").getAsInt()).isEqualTo(user.id().get());
    assertThat(self.get("username").getAsString()).isEqualTo(user.username());
  }

  @Test
  @GerritConfig(name = "plugin.mcp.maxResults", value = "1")
  public void listProjectsShowsVisibleProjectsInPages() throws Exception {
    grantUseMcp();
    Project.NameKey second =
        projectOperations.newProject().name(project.get() + "-second").create();
    Project.NameKey hidden =
        projectOperations.newProject().name(project.get() + "-hidden").create();
    ConfigInput state = new ConfigInput();
    state.state = ProjectState.HIDDEN;
    gApi.projects().name(hidden.get()).config(state);

    JsonObject args = new JsonObject();
    args.addProperty("match", project.get());
    List<String> names = new ArrayList<>();
    for (int start = 0; start >= 0; ) {
      args.addProperty("start", start);
      JsonObject page = json(toolText(userRestSession, "list_projects", args));
      assertThat(page.getAsJsonArray("projects").size()).isEqualTo(1);
      names.add(page.getAsJsonArray("projects").get(0).getAsJsonObject().get("name").getAsString());
      start = page.has("next_start") ? page.get("next_start").getAsInt() : -1;
    }
    assertThat(names).containsExactly(project.get(), second.get()).inOrder();
  }

  @Test
  public void branchesTagsAndBranchFilesAreRead() throws Exception {
    grantUseMcp();
    pushFactory
        .create(admin.newIdent(), testRepo, "Merged", ImmutableMap.of("merged.txt", "on master\n"))
        .to("refs/heads/master")
        .assertOkStatus();
    gApi.projects().name(project.get()).branch("stable-1").create(new BranchInput());
    gApi.projects().name(project.get()).tag("v1.0").create(new TagInput());

    JsonObject args = new JsonObject();
    args.addProperty("project", project.get());
    assertThat(toolText(userRestSession, "list_branches", args))
        .contains("\"ref\":\"refs/heads/stable-1\"");
    assertThat(toolText(userRestSession, "list_tags", args)).contains("\"ref\":\"refs/tags/v1.0\"");
    args.addProperty("match", "STABLE");
    String stable = toolText(userRestSession, "list_branches", args);
    assertThat(stable).contains("refs/heads/stable-1");
    assertThat(stable).doesNotContain("refs/heads/master");
    args.remove("match");

    args.addProperty("branch", "master");
    args.addProperty("file_path", "merged.txt");
    assertThat(toolText(userRestSession, "get_branch_file_content", args)).isEqualTo("on master\n");
    args.addProperty("file_path", "/etc/passwd");
    assertThat(text(toolResult(userRestSession, "get_branch_file_content", args)))
        .startsWith("Bad request: ");
    // A ref that is no branch does not hold merged code.
    args.addProperty("file_path", "project.config");
    args.addProperty("branch", "refs/meta/config");
    assertThat(text(toolResult(adminRestSession, "get_branch_file_content", args)))
        .startsWith("Not found: ");
    args.addProperty("file_path", "merged.txt");
    args.addProperty("branch", "no-such-branch");
    assertThat(text(toolResult(userRestSession, "get_branch_file_content", args)))
        .startsWith("Not found: ");

    // A project the caller cannot see answers as one that does not exist.
    ConfigInput state = new ConfigInput();
    state.state = ProjectState.HIDDEN;
    gApi.projects().name(project.get()).config(state);
    args.addProperty("branch", "master");
    for (String tool :
        List.of("list_branches", "list_tags", "get_branch_file_content", "get_project_config")) {
      JsonObject call = args.deepCopy();
      if (!tool.equals("get_branch_file_content")) {
        call.remove("branch");
        call.remove("file_path");
      }
      List<String> answers = new ArrayList<>();
      for (String name : new String[] {"no-such-project", project.get()}) {
        call.addProperty("project", name);
        JsonObject missing = toolResult(userRestSession, tool, call);
        assertThat(missing.get("isError").getAsBoolean()).isTrue();
        answers.add(text(missing).replace(name, "X"));
      }
      assertThat(answers).containsExactly("Not found: no visible project \"X\"", answers.get(0));
    }
  }

  @Test
  public void blameMergeabilityAndPatchOfARevision() throws Exception {
    String number = pushChange();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", project.get() + "~" + number);
    JsonObject mergeable = json(toolText(adminRestSession, "get_mergeable", args));
    assertThat(mergeable.get("mergeable").getAsBoolean()).isTrue();

    String abandoned = pushChange();
    gApi.changes().id(abandoned).abandon();
    JsonObject closed = new JsonObject();
    closed.addProperty("change_id", project.get() + "~" + abandoned);
    assertThat(text(toolResult(adminRestSession, "get_mergeable", closed)))
        .startsWith("Conflict: ");

    String patch = toolText(adminRestSession, "get_patch", args);
    assertThat(patch).contains("Subject: [PATCH] Add files");
    assertThat(patch).contains("diff --git a/a.txt b/a.txt");
    assertThat(patch).contains("+two");

    args.addProperty("file_path", "a.txt");
    JsonArray blame =
        json(toolText(adminRestSession, "get_file_blame", args)).getAsJsonArray("blame");
    assertThat(blame.size()).isEqualTo(1);
    JsonObject entry = blame.get(0).getAsJsonObject();
    assertThat(entry.get("author").getAsString()).isEqualTo(admin.fullName());
    assertThat(entry.getAsJsonArray("ranges").toString()).isEqualTo("[{\"start\":1,\"end\":2}]");
  }

  @Test
  public void includedInListsTheBranchesOfAMergedChange() throws Exception {
    String number = pushChange();
    JsonObject args = new JsonObject();
    args.addProperty("change_id", project.get() + "~" + number);
    assertThat(json(toolText(adminRestSession, "get_included_in", args)).getAsJsonArray("branches"))
        .isEmpty();
    gApi.changes().id(number).current().review(ReviewInput.approve());
    gApi.changes().id(number).current().submit();
    assertThat(
            json(toolText(adminRestSession, "get_included_in", args))
                .getAsJsonArray("branches")
                .toString())
        .isEqualTo("[\"master\"]");
  }

  @Test
  public void accountsAndGroupsAreSearched() throws Exception {
    JsonObject args = new JsonObject();
    args.addProperty("query", "email:" + user.email());
    JsonArray accounts =
        json(toolText(adminRestSession, "query_accounts", args)).getAsJsonArray("accounts");
    assertThat(accounts.size()).isEqualTo(1);
    assertThat(accounts.get(0).getAsJsonObject().get("_account_id").getAsInt())
        .isEqualTo(user.id().get());
    args.addProperty("query", "nosuchoperator:x");
    assertThat(text(toolResult(adminRestSession, "query_accounts", args)))
        .startsWith("Bad request: ");

    JsonObject match = new JsonObject();
    match.addProperty("match", "administr");
    assertThat(toolText(adminRestSession, "list_groups", match))
        .contains("\"name\":\"Administrators\"");

    JsonObject group = new JsonObject();
    group.addProperty("group", "Administrators");
    JsonArray members =
        json(toolText(adminRestSession, "get_group_members", group)).getAsJsonArray("members");
    assertThat(members.toString()).contains("\"_account_id\":" + admin.id().get());
    group.addProperty("group", "no-such-group");
    assertThat(text(toolResult(adminRestSession, "get_group_members", group)))
        .isEqualTo("Not found: no visible group \"no-such-group\"");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.maxDiffBytes", value = "450")
  public void accountPagesCutBySizeSkipNobody() throws Exception {
    JsonObject args = new JsonObject();
    args.addProperty("query", "is:active");
    List<Integer> ids = new ArrayList<>();
    for (int start = 0; start >= 0; ) {
      args.addProperty("start", start);
      JsonObject page = json(toolText(adminRestSession, "query_accounts", args));
      for (JsonElement account : page.getAsJsonArray("accounts")) {
        ids.add(account.getAsJsonObject().get("_account_id").getAsInt());
      }
      start = page.has("next_start") ? page.get("next_start").getAsInt() : -1;
    }
    assertThat(ids).containsNoDuplicates();
    assertThat(ids).containsAtLeast(admin.id().get(), user.id().get());
    assertThat(ids.size()).isEqualTo(gApi.accounts().query("is:active").get().size());
  }

  @Test
  public void projectConfigAndServerInfoAreRead() throws Exception {
    grantUseMcp();
    JsonObject args = new JsonObject();
    args.addProperty("project", project.get());
    JsonObject asAdmin = json(toolText(adminRestSession, "get_project_config", args));
    assertThat(asAdmin.getAsJsonObject("config").has("submit_type")).isTrue();
    assertThat(asAdmin.getAsJsonArray("labels").toString()).contains("\"name\":\"Code-Review\"");
    assertThat(asAdmin.has("submit_requirements")).isTrue();
    // Without access to the project's configuration, the public part is still returned.
    JsonObject asUser = json(toolText(userRestSession, "get_project_config", args));
    assertThat(asUser.getAsJsonObject("config").has("submit_type")).isTrue();

    JsonObject server = json(toolText(userRestSession, "get_server_info", new JsonObject()));
    assertThat(server.get("gerrit_version").getAsString()).isNotEmpty();
    assertThat(server.get("write_tools").getAsBoolean()).isFalse();
    assertThat(server.get("max_results").getAsInt()).isEqualTo(50);
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void changeEditIsWrittenAndPublished() throws Exception {
    grantUseMcp();
    String number = pushChange();
    JsonObject change = new JsonObject();
    change.addProperty("change_id", project.get() + "~" + number);
    assertThat(toolText(adminRestSession, "get_change_edit", change))
        .isEqualTo("{\"exists\":false}");
    assertThat(text(toolResult(adminRestSession, "publish_edit", change)))
        .isEqualTo("Not found: you have no change edit on this change");
    assertThat(text(toolResult(adminRestSession, "delete_change_edit", change)))
        .isEqualTo("Not found: you have no change edit on this change");

    JsonObject put = change.deepCopy();
    put.addProperty("file_path", "a.txt");
    put.addProperty("content", "one\ntwo\nthree\n");
    assertThat(toolText(adminRestSession, "put_file_in_edit", put))
        .isEqualTo("{\"written\":\"a.txt\"}");
    put.addProperty("file_path", "empty.txt");
    put.addProperty("content", "");
    assertThat(toolText(adminRestSession, "put_file_in_edit", put))
        .isEqualTo("{\"written\":\"empty.txt\"}");
    put.addProperty("file_path", "/COMMIT_MSG");
    assertThat(text(toolResult(adminRestSession, "put_file_in_edit", put)))
        .startsWith("Bad request: ");
    // A file in place of a directory would delete all the directory holds.
    put.addProperty("file_path", "dir");
    assertThat(text(toolResult(adminRestSession, "put_file_in_edit", put)))
        .isEqualTo("Conflict: \"dir\" is a directory");
    // Nor in place of a directory that only the edit has.
    put.addProperty("file_path", "fresh/only-in-edit.txt");
    toolText(adminRestSession, "put_file_in_edit", put);
    put.addProperty("file_path", "fresh");
    assertThat(text(toolResult(adminRestSession, "put_file_in_edit", put)))
        .isEqualTo("Conflict: \"fresh\" is a directory");
    delete("fresh/only-in-edit.txt", change);
    JsonObject delete = change.deepCopy();
    delete.addProperty("file_path", "c.txt");
    assertThat(toolText(adminRestSession, "delete_file_in_edit", delete))
        .isEqualTo("{\"deleted\":\"c.txt\"}");

    JsonObject replacement = new JsonObject();
    replacement.addProperty("file_path", "dir/b.txt");
    replacement.addProperty("start_line", 1);
    replacement.addProperty("start_character", 0);
    replacement.addProperty("end_line", 1);
    replacement.addProperty("end_character", 1);
    replacement.addProperty("replacement", "B");
    JsonArray replacements = new JsonArray();
    replacements.add(replacement);
    JsonObject fix = change.deepCopy();
    fix.add("replacements", replacements);
    fix.addProperty("revision", "current");
    assertThat(text(toolResult(adminRestSession, "apply_fix", fix))).startsWith("Bad request: ");
    fix.addProperty("revision", "1");
    // Gerrit would apply a range that goes backwards, or two that overlap, to other text.
    JsonObject backwards = fix.deepCopy();
    backwards.getAsJsonArray("replacements").get(0).getAsJsonObject().addProperty("start_line", 2);
    assertThat(text(toolResult(adminRestSession, "apply_fix", backwards)))
        .isEqualTo("Bad request: a range ends before it starts");
    JsonObject twice = fix.deepCopy();
    twice.getAsJsonArray("replacements").add(replacement.deepCopy());
    assertThat(text(toolResult(adminRestSession, "apply_fix", twice)))
        .isEqualTo("Bad request: ranges of one file must not overlap");
    assertThat(json(toolText(adminRestSession, "apply_fix", fix)).has("commit")).isTrue();

    JsonObject edit =
        json(toolText(adminRestSession, "get_change_edit", change)).getAsJsonObject("edit");
    assertThat(edit.get("base_patch_set_number").getAsInt()).isEqualTo(1);
    // Against the patch set being edited, so that the deletion of c.txt shows.
    assertThat(edit.getAsJsonObject("files").keySet())
        .containsExactly("/COMMIT_MSG", "a.txt", "c.txt", "dir/b.txt", "empty.txt");
    assertThat(edit.getAsJsonObject("files").getAsJsonObject("c.txt").get("status").getAsString())
        .isEqualTo("D");
    // An edit belongs to its author: another user has none on this change.
    assertThat(toolText(userRestSession, "get_change_edit", change))
        .isEqualTo("{\"exists\":false}");
    assertThat(gApi.changes().id(number).get().revisions).hasSize(1);

    assertThat(toolText(adminRestSession, "publish_edit", change))
        .isEqualTo("{\"published\":true}");
    Map<String, FileInfo> files = gApi.changes().id(number).current().files();
    assertThat(files.keySet()).containsExactly("/COMMIT_MSG", "a.txt", "dir/b.txt", "empty.txt");
    assertThat(gApi.changes().id(number).current().file("a.txt").content().asString())
        .isEqualTo("one\ntwo\nthree\n");
    assertThat(gApi.changes().id(number).current().file("dir/b.txt").content().asString())
        .isEqualTo("B\n");
    assertThat(toolText(adminRestSession, "get_change_edit", change))
        .isEqualTo("{\"exists\":false}");

    // Patch set 1 is no longer the one to fix.
    assertThat(text(toolResult(adminRestSession, "apply_fix", fix))).startsWith("Conflict: ");

    put.addProperty("file_path", "a.txt");
    put.addProperty("content", "discarded\n");
    toolText(adminRestSession, "put_file_in_edit", put);
    assertThat(toolText(adminRestSession, "delete_change_edit", change))
        .isEqualTo("{\"deleted\":true}");
    assertThat(gApi.changes().id(number).edit().get().isPresent()).isFalse();
    assertThat(gApi.changes().id(number).get().revisions).hasSize(2);
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void messageRebaseCherryPickAndMove() throws Exception {
    String number = pushChange();
    ChangeInfo pushed = gApi.changes().id(number).get();
    JsonObject change = new JsonObject();
    change.addProperty("change_id", project.get() + "~" + number);

    JsonObject message = change.deepCopy();
    message.addProperty("message", "A better subject\n\nChange-Id: " + pushed.changeId + "\n");
    assertThat(toolText(adminRestSession, "set_commit_message", message))
        .isEqualTo("{\"updated\":true}");
    assertThat(gApi.changes().id(number).get().subject).isEqualTo("A better subject");
    message.addProperty("message", "Without the footer");
    assertThat(
            toolResult(adminRestSession, "set_commit_message", message)
                .get("isError")
                .getAsBoolean())
        .isTrue();

    // The branch moves on: the change can be rebased.
    testRepo.reset("origin/master");
    pushFactory
        .create(admin.newIdent(), testRepo, "Ahead", ImmutableMap.of("ahead.txt", "ahead\n"))
        .to("refs/heads/master")
        .assertOkStatus();
    JsonObject rebase = change.deepCopy();
    rebase.addProperty("base", number);
    assertThat(text(toolResult(adminRestSession, "rebase_change", rebase)))
        .startsWith("Bad request: ");
    // Digits shaped like a SHA-1 are a change number to Gerrit.
    rebase.addProperty("base", "0".repeat(40 - number.length()) + number);
    assertThat(text(toolResult(adminRestSession, "rebase_change", rebase)))
        .startsWith("Bad request: ");
    rebase.remove("base");
    assertThat(json(toolText(adminRestSession, "rebase_change", rebase)).get("_number").getAsInt())
        .isEqualTo(Integer.parseInt(number));
    assertThat(gApi.changes().id(number).get().revisions).hasSize(3);
    assertThat(text(toolResult(adminRestSession, "rebase_change", rebase)))
        .startsWith("Conflict: ");

    gApi.projects().name(project.get()).branch("stable").create(new BranchInput());
    JsonObject pick = change.deepCopy();
    pick.addProperty("destination", "stable");
    pick.addProperty("message", "Picked\n\nChange-Id: I0000000000000000000000000000000000000000");
    assertThat(text(toolResult(adminRestSession, "cherry_pick_change", pick)))
        .startsWith("Bad request: ");
    pick.remove("message");
    // The caller's unpublished edit is not a revision to cherry-pick.
    gApi.changes().id(number).edit().modifyFile("draft.txt", RawInputUtil.create("unfinished"));
    for (String edit : new String[] {"edit", "0"}) {
      pick.addProperty("revision", edit);
      assertThat(text(toolResult(adminRestSession, "cherry_pick_change", pick)))
          .startsWith("Not found: ");
    }
    pick.remove("revision");
    gApi.changes().id(number).edit().delete();
    // The cherry-pick of a private change would be public.
    gApi.changes().id(number).setPrivate(true);
    assertThat(text(toolResult(adminRestSession, "cherry_pick_change", pick)))
        .startsWith("Conflict: ");
    gApi.changes().id(number).setPrivate(false);
    // Onto its own branch, the picked patch set would become the latest one again.
    pick.addProperty("destination", "master");
    assertThat(text(toolResult(adminRestSession, "cherry_pick_change", pick)))
        .isEqualTo("Bad request: the change is on that branch already");
    assertThat(gApi.changes().id(number).get().revisions).hasSize(3);
    pick.addProperty("destination", "no-such-branch");
    assertThat(text(toolResult(adminRestSession, "cherry_pick_change", pick)))
        .isEqualTo("Not found: no visible branch \"no-such-branch\"");
    pick.addProperty("destination", "stable");
    JsonObject picked = json(toolText(adminRestSession, "cherry_pick_change", pick));
    assertThat(picked.get("branch").getAsString()).isEqualTo("stable");
    assertThat(picked.get("_number").getAsInt()).isNotEqualTo(Integer.parseInt(number));

    JsonObject move = change.deepCopy();
    move.addProperty("destination", "no-such-branch");
    assertThat(text(toolResult(adminRestSession, "move_change", move)))
        .isEqualTo("Not found: no visible branch \"no-such-branch\"");
    // Gerrit would take a tag, by its full name, for a branch.
    gApi.projects().name(project.get()).tag("v0").create(new TagInput());
    move.addProperty("destination", "refs/tags/v0");
    assertThat(text(toolResult(adminRestSession, "move_change", move))).startsWith("Not found: ");
    // Gerrit would take a Git revision expression for a branch.
    move.addProperty("destination", "stable~0");
    assertThat(text(toolResult(adminRestSession, "move_change", move))).startsWith("Not found: ");
    String other = pushChange();
    gApi.projects().name(project.get()).branch("other").create(new BranchInput());
    move.addProperty("change_id", project.get() + "~" + other);
    move.addProperty("destination", "other");
    assertThat(toolText(adminRestSession, "move_change", move))
        .isEqualTo("{\"branch\":\"refs/heads/other\"}");
    assertThat(gApi.changes().id(other).get().branch).isEqualTo("other");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void attentionPrivacyReviewedMarkAndStar() throws Exception {
    String number = pushChange();
    JsonObject change = new JsonObject();
    change.addProperty("change_id", project.get() + "~" + number);

    JsonObject attention = change.deepCopy();
    attention.addProperty("user", user.fullName());
    attention.addProperty("reason", "Your turn");
    assertThat(text(toolResult(adminRestSession, "add_to_attention_set", attention)))
        .startsWith("Not found: ");
    attention.addProperty("user", user.username());
    // Not someone of the change yet.
    assertThat(text(toolResult(adminRestSession, "add_to_attention_set", attention)))
        .startsWith("Bad request: ");
    gApi.changes().id(number).addReviewer(user.email());
    gApi.changes().id(number).attention(user.email()).remove(new AttentionSetInput("reset"));
    assertThat(
            json(toolText(adminRestSession, "add_to_attention_set", attention))
                .get("_account_id")
                .getAsInt())
        .isEqualTo(user.id().get());
    assertThat(gApi.changes().id(number).get().attentionSet).containsKey(user.id().get());
    assertThat(toolText(adminRestSession, "remove_from_attention_set", attention))
        .isEqualTo("{\"removed\":\"" + user.id().get() + "\"}");
    assertThat(gApi.changes().id(number).get().attentionSet).isEmpty();

    JsonObject privacy = change.deepCopy();
    privacy.addProperty("private", true);
    assertThat(toolText(adminRestSession, "set_private", privacy)).isEqualTo("{\"private\":true}");
    assertThat(gApi.changes().id(number).get().isPrivate).isTrue();
    privacy.addProperty("private", false);
    assertThat(toolText(adminRestSession, "set_private", privacy)).isEqualTo("{\"private\":false}");
    assertThat(gApi.changes().id(number).get().isPrivate).isNull();

    JsonObject reviewed = change.deepCopy();
    reviewed.addProperty("file_path", "a.txt");
    reviewed.addProperty("reviewed", true);
    assertThat(toolText(adminRestSession, "mark_file_reviewed", reviewed))
        .isEqualTo("{\"reviewed\":true}");
    assertThat(gApi.changes().id(number).current().reviewed()).containsExactly("a.txt");

    JsonObject star = change.deepCopy();
    star.addProperty("starred", true);
    assertThat(toolText(adminRestSession, "star_change", star)).isEqualTo("{\"starred\":true}");
    assertThat(gApi.changes().query("is:starred").get()).hasSize(1);
    star.addProperty("starred", false);
    assertThat(toolText(adminRestSession, "star_change", star)).isEqualTo("{\"starred\":false}");
    assertThat(gApi.changes().query("is:starred").get()).isEmpty();
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void branchesAndTagsAreCreated() throws Exception {
    grantUseMcp();
    JsonObject branch = new JsonObject();
    branch.addProperty("project", project.get());
    branch.addProperty("branch", "stable-2");
    assertThat(text(toolResult(userRestSession, "create_branch", branch)))
        .startsWith("Permission denied: ");
    assertThat(toolText(adminRestSession, "create_branch", branch))
        .isEqualTo("{\"created\":\"stable-2\"}");
    assertThat(gApi.projects().name(project.get()).branch("stable-2").get().revision)
        .isEqualTo(gApi.projects().name(project.get()).branch("master").get().revision);
    assertThat(text(toolResult(adminRestSession, "create_branch", branch)))
        .startsWith("Conflict: ");

    branch.addProperty("branch", "refs/remotes/origin/release");
    assertThat(text(toolResult(adminRestSession, "create_branch", branch)))
        .startsWith("Bad request: ");
    branch.addProperty("branch", "/slashed");
    assertThat(text(toolResult(adminRestSession, "create_branch", branch)))
        .startsWith("Bad request: ");
    assertThat(toolText(adminRestSession, "list_branches", projectOnly(branch)))
        .doesNotContain("slashed");

    // Without a revision, from the branch HEAD points to, even when a tag has its name.
    gApi.projects().name(project.get()).tag("master").create(new TagInput());
    pushFactory
        .create(admin.newIdent(), testRepo, "Newer", ImmutableMap.of("newer.txt", "newer\n"))
        .to("refs/heads/master")
        .assertOkStatus();
    branch.addProperty("branch", "from-head");
    toolText(adminRestSession, "create_branch", branch);
    assertThat(gApi.projects().name(project.get()).branch("from-head").get().revision)
        .isEqualTo(gApi.projects().name(project.get()).branch("master").get().revision);
    // Nor does a tag named HEAD stand for HEAD when it is said.
    gApi.projects().name(project.get()).tag("HEAD").create(new TagInput());
    pushFactory
        .create(admin.newIdent(), testRepo, "Newest", ImmutableMap.of("newest.txt", "newest\n"))
        .to("refs/heads/master")
        .assertOkStatus();
    branch.addProperty("branch", "from-said-head");
    branch.addProperty("revision", "HEAD");
    toolText(adminRestSession, "create_branch", branch);
    assertThat(gApi.projects().name(project.get()).branch("from-said-head").get().revision)
        .isEqualTo(gApi.projects().name(project.get()).branch("master").get().revision);
    // A branch by its full name is not looked up as a tag when it is missing.
    branch.addProperty("branch", "from-missing");
    branch.addProperty("revision", "refs/heads/no-such-branch");
    assertThat(text(toolResult(adminRestSession, "create_branch", branch)))
        .startsWith("Not found: ");

    JsonObject tag = new JsonObject();
    tag.addProperty("project", project.get());
    tag.addProperty("tag", "v2.0");
    tag.addProperty("revision", "stable-2");
    tag.addProperty("message", "Release 2.0");
    assertThat(text(toolResult(userRestSession, "create_tag", tag)))
        .startsWith("Permission denied: ");
    assertThat(toolText(adminRestSession, "create_tag", tag)).isEqualTo("{\"created\":\"v2.0\"}");
    assertThat(gApi.projects().name(project.get()).tag("v2.0").get().message)
        .isEqualTo("Release 2.0");

    // Only what the caller can see by name, not any Git revision expression.
    tag.addProperty("tag", "v2.1");
    tag.addProperty("revision", "stable-2~0");
    assertThat(text(toolResult(adminRestSession, "create_tag", tag))).startsWith("Not found: ");
    tag.addProperty("revision", "v2.0");
    assertThat(toolText(adminRestSession, "create_tag", tag)).isEqualTo("{\"created\":\"v2.1\"}");
    // A ref that is no branch, as a change edit is, is nothing to tag.
    JsonObject meta = new JsonObject();
    meta.addProperty("project", project.get());
    meta.addProperty("tag", "from-meta");
    meta.addProperty("revision", "refs/meta/config");
    assertThat(text(toolResult(adminRestSession, "create_tag", meta))).startsWith("Not found: ");
    // Nor is the HEAD of a project that only holds permissions: it is that same ref.
    ProjectInput permissions = new ProjectInput();
    permissions.name = name("permissions-only");
    permissions.permissionsOnly = true;
    gApi.projects().create(permissions);
    meta.addProperty("project", permissions.name);
    meta.remove("revision");
    assertThat(text(toolResult(adminRestSession, "create_tag", meta))).startsWith("Not found: ");
    assertThat(gApi.projects().name(permissions.name).tags().get()).isEmpty();

    tag.addProperty("project", "no-such-project");
    assertThat(text(toolResult(adminRestSession, "create_tag", tag)))
        .isEqualTo("Not found: no visible project \"no-such-project\"");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void changesAreSubmittedRestoredAndDeleted() throws Exception {
    grantUseMcp();
    String number = pushChange();
    JsonObject submit = new JsonObject();
    submit.addProperty("change_id", project.get() + "~" + number);
    submit.addProperty("revision", "current");
    assertThat(text(toolResult(adminRestSession, "submit_change", submit)))
        .startsWith("Bad request: ");
    submit.addProperty("revision", "1");
    // Not approved yet.
    assertThat(text(toolResult(adminRestSession, "submit_change", submit)))
        .startsWith("Conflict: ");
    gApi.changes().id(number).current().review(ReviewInput.approve());
    assertThat(text(toolResult(userRestSession, "submit_change", submit)))
        .startsWith("Permission denied: ");
    assertThat(gApi.changes().id(number).get().status).isEqualTo(ChangeStatus.NEW);
    assertThat(toolText(adminRestSession, "submit_change", submit))
        .isEqualTo("{\"status\":\"MERGED\"}");
    assertThat(gApi.changes().id(number).get().status).isEqualTo(ChangeStatus.MERGED);

    testRepo.reset("origin/master");
    String other = pushChange();
    JsonObject change = new JsonObject();
    change.addProperty("change_id", project.get() + "~" + other);
    assertThat(text(toolResult(adminRestSession, "restore_change", change)))
        .startsWith("Conflict: ");
    gApi.changes().id(other).abandon();
    assertThat(text(toolResult(userRestSession, "restore_change", change)))
        .startsWith("Permission denied: ");
    assertThat(toolText(adminRestSession, "restore_change", change))
        .isEqualTo("{\"status\":\"NEW\"}");
    assertThat(gApi.changes().id(other).get().status).isEqualTo(ChangeStatus.NEW);

    assertThat(text(toolResult(userRestSession, "delete_change", change)))
        .startsWith("Permission denied: ");
    assertThat(toolText(adminRestSession, "delete_change", change))
        .isEqualTo("{\"deleted\":\"" + project.get() + "~" + other + "\"}");
    assertThat(gApi.changes().query("change:" + other).get()).isEmpty();
    // A merged change stays.
    change.addProperty("change_id", project.get() + "~" + number);
    assertThat(toolResult(adminRestSession, "delete_change", change).get("isError").getAsBoolean())
        .isTrue();
  }

  @Test
  @GerritConfig(name = "plugin.mcp.writeTools", value = "true")
  public void votesReviewersAndCommentsAreDeleted() throws Exception {
    grantUseMcp();
    String number = pushChange();
    JsonObject change = new JsonObject();
    change.addProperty("change_id", project.get() + "~" + number);
    ReviewInput review = ReviewInput.approve();
    CommentInput comment = new CommentInput();
    comment.path = "a.txt";
    comment.line = 1;
    comment.message = "The password is hunter2";
    review.comments = ImmutableMap.of("a.txt", List.of(comment));
    gApi.changes().id(number).current().review(review);
    gApi.changes().id(number).addReviewer(user.email());

    JsonObject vote = change.deepCopy();
    vote.addProperty("user", admin.username());
    vote.addProperty("label", "Code-Review");
    assertThat(text(toolResult(userRestSession, "delete_vote", vote)))
        .startsWith("Permission denied: ");
    assertThat(toolText(adminRestSession, "delete_vote", vote))
        .isEqualTo("{\"label\":\"Code-Review\",\"user\":\"" + admin.id().get() + "\"}");
    assertThat(gApi.changes().id(number).reviewer(admin.email()).votes().get("Code-Review"))
        .isEqualTo((short) 0);

    JsonObject reviewer = change.deepCopy();
    reviewer.addProperty("user", user.email());
    assertThat(toolText(adminRestSession, "remove_reviewer", reviewer))
        .isEqualTo("{\"removed\":\"" + user.id().get() + "\"}");
    assertThat(gApi.changes().id(number).reviewers().stream().map(r -> r._accountId).toList())
        .doesNotContain(user.id().get());
    assertThat(text(toolResult(adminRestSession, "remove_reviewer", reviewer)))
        .startsWith("Not found: ");

    String id = gApi.changes().id(number).commentsAsList().get(0).id;
    JsonObject delete = change.deepCopy();
    delete.addProperty("comment_id", id);
    delete.addProperty("reason", "Leaked a secret");
    assertThat(text(toolResult(userRestSession, "delete_comment", delete)))
        .startsWith("Permission denied: ");
    String removed = toolText(adminRestSession, "delete_comment", delete);
    assertThat(removed).contains("Leaked a secret");
    assertThat(removed).doesNotContain("hunter2");
    assertThat(gApi.changes().id(number).commentsAsList().get(0).message).doesNotContain("hunter2");
    delete.addProperty("comment_id", "no-such-comment");
    assertThat(text(toolResult(adminRestSession, "delete_comment", delete)))
        .startsWith("Not found: ");
  }

  @Test
  @GerritConfig(name = "plugin.mcp.maxDiffBytes", value = "80")
  public void longOutputIsTruncatedWithANotice() throws Exception {
    int number =
        gApi.changes().create(new ChangeInput(project.get(), "master", "A subject")).get()._number;
    JsonObject args = new JsonObject();
    args.addProperty("change_id", Integer.toString(number));
    String text = toolText(adminRestSession, "get_change_details", args);
    assertThat(text).contains("\n[truncated: ");
    assertThat(text).endsWith("limit is 80 bytes]");
  }

  /** Pushes a change adding a.txt, c.txt and dir/b.txt; returns its number as a string. */
  private String pushChange() throws Exception {
    PushOneCommit.Result pushed =
        pushFactory
            .create(
                admin.newIdent(),
                testRepo,
                "Add files",
                ImmutableMap.of("a.txt", "one\ntwo\n", "c.txt", "c\n", "dir/b.txt", "b\n"))
            .to("refs/for/master");
    pushed.assertOkStatus();
    return Integer.toString(pushed.getChange().getId().get());
  }

  private static List<String> paths(JsonArray files) {
    List<String> paths = new ArrayList<>();
    for (JsonElement file : files) {
      paths.add(file.getAsJsonObject().get("path").getAsString());
    }
    return paths;
  }

  private void grantUseMcp() {
    projectOperations
        .allProjectsForUpdate()
        .add(allowCapability("mcp-useMcp").group(REGISTERED_USERS))
        .update();
  }

  private static JsonObject rpc(String method, JsonObject params) {
    JsonObject request = new JsonObject();
    request.addProperty("jsonrpc", "2.0");
    request.addProperty("id", 1);
    request.addProperty("method", method);
    if (params != null) {
      request.add("params", params);
    }
    return request;
  }

  private static JsonObject toolCall(String name, JsonObject args) {
    JsonObject params = new JsonObject();
    params.addProperty("name", name);
    params.add("arguments", args);
    return rpc("tools/call", params);
  }

  private static JsonObject result(RestSession session, String method, JsonObject params)
      throws Exception {
    RestResponse response = session.post(ENDPOINT, rpc(method, params));
    response.assertOK();
    JsonObject reply = JsonParser.parseString(response.getEntityContent()).getAsJsonObject();
    assertThat(reply.get("id").getAsInt()).isEqualTo(1);
    assertThat(reply.has("error")).isFalse();
    return reply.getAsJsonObject("result");
  }

  private static JsonObject toolResult(RestSession session, String name, JsonObject args)
      throws Exception {
    JsonObject params = new JsonObject();
    params.addProperty("name", name);
    params.add("arguments", args);
    return result(session, "tools/call", params);
  }

  private static String toolText(RestSession session, String name, JsonObject args)
      throws Exception {
    JsonObject result = toolResult(session, name, args);
    assertThat(result.get("isError").getAsBoolean()).isFalse();
    return text(result);
  }

  private void delete(String path, JsonObject change) throws Exception {
    JsonObject args = change.deepCopy();
    args.addProperty("file_path", path);
    toolText(adminRestSession, "delete_file_in_edit", args);
  }

  private static JsonObject projectOnly(JsonObject args) {
    JsonObject only = new JsonObject();
    only.add("project", args.get("project"));
    return only;
  }

  private static JsonObject json(String text) {
    return JsonParser.parseString(text).getAsJsonObject();
  }

  private static String text(JsonObject toolResult) {
    JsonObject content = toolResult.getAsJsonArray("content").get(0).getAsJsonObject();
    assertThat(content.get("type").getAsString()).isEqualTo("text");
    return content.get("text").getAsString();
  }

  private static int errorCode(RestResponse response) throws Exception {
    return JsonParser.parseString(response.getEntityContent())
        .getAsJsonObject()
        .getAsJsonObject("error")
        .get("code")
        .getAsInt();
  }
}
