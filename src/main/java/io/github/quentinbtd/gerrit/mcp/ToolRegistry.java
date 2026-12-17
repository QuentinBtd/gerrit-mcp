package io.github.quentinbtd.gerrit.mcp;

import com.google.common.flogger.FluentLogger;
import com.google.gerrit.extensions.restapi.AuthException;
import com.google.gerrit.extensions.restapi.BadRequestException;
import com.google.gerrit.extensions.restapi.ResourceConflictException;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.extensions.restapi.RestApiException;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Singleton
final class ToolRegistry {
  private static final FluentLogger logger = FluentLogger.forEnclosingClass();

  private final Map<String, Tool> tools = new LinkedHashMap<>();
  private final McpConfig config;

  @Inject
  ToolRegistry(
      McpConfig config,
      QueryChanges queryChanges,
      GetChangeDetails getChangeDetails,
      GetCommitMessage getCommitMessage,
      ListChangeFiles listChangeFiles,
      GetFileDiff getFileDiff,
      GetFileContent getFileContent,
      ListChangeComments listChangeComments,
      GetRelatedChanges getRelatedChanges,
      SuggestReviewers suggestReviewers,
      ChangesSubmittedTogether changesSubmittedTogether,
      ListDraftComments listDraftComments,
      GetBugsFromCl getBugsFromCl,
      GetMostRecentCl getMostRecentCl,
      QueryChangesByDateAndFilters queryChangesByDateAndFilters,
      GetRevisionCommit getRevisionCommit,
      GetGitParentChanges getGitParentChanges,
      GetSelf getSelf,
      ListProjects listProjects,
      ListBranches listBranches,
      ListTags listTags,
      GetBranchFileContent getBranchFileContent,
      GetFileBlame getFileBlame,
      GetMergeable getMergeable,
      GetIncludedIn getIncludedIn,
      GetPatch getPatch,
      QueryAccounts queryAccounts,
      ListGroups listGroups,
      GetGroupMembers getGroupMembers,
      GetProjectConfig getProjectConfig,
      GetServerInfo getServerInfo,
      GetChangeEdit getChangeEdit,
      SetTopic setTopic,
      SetHashtags setHashtags,
      SetWorkInProgress setWorkInProgress,
      SetReadyForReview setReadyForReview,
      AddReviewer addReviewer,
      PostReviewComment postReviewComment,
      PostDraftComment postDraftComment,
      PublishDrafts publishDrafts,
      CreateChange createChange,
      AbandonChange abandonChange,
      RevertChange revertChange,
      RevertSubmission revertSubmission,
      DeleteDraftComment deleteDraftComment,
      DeleteDraftComments deleteDraftComments,
      PutFileInEdit putFileInEdit,
      DeleteFileInEdit deleteFileInEdit,
      ApplyFix applyFix,
      PublishEdit publishEdit,
      DeleteChangeEdit deleteChangeEdit,
      SetCommitMessage setCommitMessage,
      RebaseChange rebaseChange,
      CherryPickChange cherryPickChange,
      MoveChange moveChange,
      AddToAttentionSet addToAttentionSet,
      RemoveFromAttentionSet removeFromAttentionSet,
      SetPrivate setPrivate,
      MarkFileReviewed markFileReviewed,
      StarChange starChange,
      CreateBranch createBranch,
      CreateTag createTag,
      SubmitChange submitChange,
      RestoreChange restoreChange,
      DeleteChange deleteChange,
      DeleteVote deleteVote,
      RemoveReviewer removeReviewer,
      DeleteComment deleteComment) {
    this.config = config;
    for (Tool tool :
        List.of(
            queryChanges,
            getChangeDetails,
            getCommitMessage,
            listChangeFiles,
            getFileDiff,
            getFileContent,
            listChangeComments,
            getRelatedChanges,
            suggestReviewers,
            changesSubmittedTogether,
            listDraftComments,
            getBugsFromCl,
            getMostRecentCl,
            queryChangesByDateAndFilters,
            getRevisionCommit,
            getGitParentChanges,
            getSelf,
            listProjects,
            listBranches,
            listTags,
            getBranchFileContent,
            getFileBlame,
            getMergeable,
            getIncludedIn,
            getPatch,
            queryAccounts,
            listGroups,
            getGroupMembers,
            getProjectConfig,
            getServerInfo,
            getChangeEdit,
            setTopic,
            setHashtags,
            setWorkInProgress,
            setReadyForReview,
            addReviewer,
            postReviewComment,
            postDraftComment,
            publishDrafts,
            createChange,
            abandonChange,
            revertChange,
            revertSubmission,
            deleteDraftComment,
            deleteDraftComments,
            putFileInEdit,
            deleteFileInEdit,
            applyFix,
            publishEdit,
            deleteChangeEdit,
            setCommitMessage,
            rebaseChange,
            cherryPickChange,
            moveChange,
            addToAttentionSet,
            removeFromAttentionSet,
            setPrivate,
            markFileReviewed,
            starChange,
            createBranch,
            createTag,
            submitChange,
            restoreChange,
            deleteChange,
            deleteVote,
            removeReviewer,
            deleteComment)) {
      if (tool.readOnly() || config.writeTools) {
        tools.put(tool.name(), tool);
      }
    }
  }

  /** The tools/list result. */
  JsonObject list() {
    JsonArray list = new JsonArray();
    for (Tool tool : tools.values()) {
      JsonObject entry = new JsonObject();
      entry.addProperty("name", tool.name());
      entry.addProperty("description", tool.description());
      entry.add("inputSchema", tool.inputSchema());
      JsonObject annotations = new JsonObject();
      annotations.addProperty("readOnlyHint", tool.readOnly());
      entry.add("annotations", annotations);
      list.add(entry);
    }
    JsonObject result = new JsonObject();
    result.add("tools", list);
    return result;
  }

  boolean has(String name) {
    return tools.containsKey(name);
  }

  /** The tools/call result. A failure of the tool is a result with isError, not an exception. */
  JsonObject call(String name, JsonObject args) {
    Tool tool = tools.get(name);
    String text;
    boolean failed = false;
    try {
      Schema.validate(tool.inputSchema(), args);
      if (!tool.readOnly()) {
        Lookup.requireProject(args);
      }
      Object value = tool.call(args);
      // Text (a diff, a file) is returned as is; anything else as a REST-like JSON entity.
      if (value instanceof Truncation.Cut cut) {
        text = Truncation.truncate(cut, config.maxDiffBytes);
      } else {
        text = value instanceof String string ? string : Tool.GSON.toJson(value);
        text = Truncation.truncate(text, config.maxDiffBytes);
      }
    } catch (RestApiException e) {
      failed = true;
      text = Truncation.truncate(label(e) + ": " + e.getMessage(), config.maxDiffBytes);
    } catch (RuntimeException e) {
      logger.atSevere().withCause(e).log("MCP tool %s failed", name);
      failed = true;
      text =
          Truncation.truncate(
              "Internal error while running " + name + "; see the Gerrit error log",
              config.maxDiffBytes);
    }
    JsonObject content = new JsonObject();
    content.addProperty("type", "text");
    content.addProperty("text", text);
    JsonArray contents = new JsonArray();
    contents.add(content);
    JsonObject result = new JsonObject();
    result.add("content", contents);
    result.addProperty("isError", failed);
    return result;
  }

  private static String label(RestApiException e) {
    if (e instanceof AuthException) {
      return "Permission denied";
    } else if (e instanceof ResourceNotFoundException) {
      return "Not found";
    } else if (e instanceof BadRequestException) {
      return "Bad request";
    } else if (e instanceof ResourceConflictException) {
      return "Conflict";
    }
    return "Gerrit error";
  }
}
