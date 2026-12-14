# Gerrit MCP plugin

A [Model Context Protocol](https://modelcontextprotocol.io) server built into Gerrit. AI agents
(Claude Code, Gemini CLI, Codex, ...) connect to one URL with the user's Gerrit HTTP
credentials: nothing to install or configure on the user's machine. Java 21, no bundled
dependency, Apache-2.0.

**Unreleased.** Builds and passes its unit and in-process acceptance tests against Gerrit
**3.15.0**, **3.14.4**, **3.13.10** and **3.12.11**. See [compatibility](docs/compatibility.md).

## How it works

- The plugin serves `https://<gerrit>/a/plugins/mcp/mcp`, the MCP **Streamable HTTP** transport
  in stateless mode: each `POST` carries one JSON-RPC message and gets one `application/json`
  response. There is no session and no SSE stream (`GET` answers `405`).
- Gerrit authenticates the request like any other `/a/` URL. The plugin contains no
  authentication code.
- Tools call the Gerrit Java API as the authenticated user, so project visibility and ACLs
  apply exactly as in the web UI and the REST API. Results are Gerrit REST API JSON entities,
  except diffs and file contents, which are plain text.
- A Gerrit error (not found, permission denied, bad query) is returned as a tool result with
  `isError: true` and a clear message, so the agent can react to it.

### Tools

| Tool | Purpose |
| --- | --- |
| `query_changes` | Search changes with a Gerrit query (`status:open owner:self`), with paging. |
| `get_change_details` | One change: status, owner, reviewers, votes, current revision, commit message, history. |
| `get_commit_message` | Commit message, author and parents of a revision (patch set), the current one by default. |
| `list_change_files` | Files modified by a revision, with their status and line counts, with paging. |
| `get_file_diff` | Unified diff of one file in a revision. |
| `get_file_content` | Content of any text file of the repository at a revision. |
| `list_change_comments` | Published inline comments of a change. |
| `get_related_changes` | Relation chain of a revision: its descendants and ancestors. |
| `suggest_reviewers` | Accounts and groups Gerrit suggests as reviewers of a change. |
| `changes_submitted_together` | Changes that would be submitted together with a change. |
| `list_draft_comments` | The caller's own unpublished draft comments on a change. |
| `get_bugs_from_cl` | Bug identifiers from the footers of the commit message (`Bug:`, `Fixed:`…). |
| `get_most_recent_cl` | The change of a user that was updated last. |
| `query_changes_by_date_and_filters` | Changes updated in a range of dates, by project, message and status. |
| `get_revision_commit` | Commit of a revision: SHA-1, parents, author, message. |
| `get_git_parent_changes` | Changes that are the direct git parents of a change. |

Write tools are offered only when the administrator sets `plugin.mcp.writeTools = true` and
restarts Gerrit. They act as the calling user, within that user's Gerrit permissions, and
only take a change named as `project~number`; a review or a draft must name the patch set it
is about
(Gerrit still copies a vote to later patch sets when the label is configured to):

| Tool | Purpose |
| --- | --- |
| `set_topic` | Set the topic of a change. |
| `set_hashtags` | Add and remove hashtags of a change. |
| `set_work_in_progress` | Mark a change as work in progress. |
| `set_ready_for_review` | Mark a work-in-progress change as ready for review. |
| `add_reviewer` | Add one user as a reviewer of a change. |
| `post_review_comment` | Publish a review: message, label votes and comments on files. |
| `post_draft_comment` | Save one comment on a file as a private draft. |
| `publish_drafts` | Publish the caller's draft comments on a revision. |
| `create_change` | Create a new, empty change on a branch. |
| `abandon_change` | Abandon an open change. |
| `revert_change` | Create a change that reverts a merged change. |
| `revert_submission` | Create changes that revert a merged change and those submitted with it. |
| `delete_draft_comment` | Delete one of the caller's draft comments. |
| `delete_draft_comments` | Delete all the caller's draft comments on a change. |

Submit, restore, deletions (of a topic, a reviewer, a published comment) and administration
are out of scope. Every tool carries the MCP `readOnlyHint` annotation, so clients can ask for
confirmation before a write.

## Install

No release is published yet. Build the JAR matching the server's series and copy it under the
name `mcp.jar`:

```sh
mise trust && mise install
mise run build -- 3.14
cp dist/mcp-0.0.0-gerrit-3.14.jar "$GERRIT_SITE/plugins/mcp.jar"
```

Then grant the **Use MCP** capability (`mcp-useMcp`) to the groups allowed to use the endpoint:
**Browse → Repositories → All-Projects → Access → Global Capabilities**. Administrators always
have it.

## Configuration

In `$GERRIT_SITE/etc/gerrit.config` (defaults shown):

```ini
[plugin "mcp"]
    enabled = true
    writeTools = false
    maxResults = 50
    maxDiffBytes = 200000
```

Output beyond these limits is cut and says so. Details:
[configuration](src/main/resources/Documentation/config.md), also served by Gerrit under
**Plugins → mcp**.

## Connecting an agent

Create an HTTP password in Gerrit (**Settings → HTTP Credentials**), then encode
`username:http-password` in Base64:

```sh
printf '%s' 'jdoe:the-http-password' | base64
```

Claude Code:

```sh
claude mcp add --transport http gerrit https://review.example.org/a/plugins/mcp/mcp \
  --header "Authorization: Basic <base64 user:http-password>"
```

Claude Desktop: sign in to Gerrit, download `https://review.example.org/plugins/mcp/bundle` and
open the file (or **Settings → Extensions → Install Extension**). This bundle is named after
the server and already knows its URL, so bundles of several Gerrit servers install side by
side; Claude Desktop only asks for your username and your HTTP password, and keeps the
password in the operating system's keychain. The name is a short form of the host: when
two servers get the same one, or to choose it yourself, add `?name=prod` (lowercase letters,
digits and hyphens). The URL must use `https`. The bundle is a small local
relay to the endpoint above and holds no credential.

Each release also carries a generic `mcp-<version>-claude-desktop.mcpb`, which asks for the
URL too. Claude Desktop keeps one extension per bundle name, so use it for a single server.

Gemini CLI (`~/.gemini/settings.json`):

```json
{
  "mcpServers": {
    "gerrit": {
      "httpUrl": "https://review.example.org/a/plugins/mcp/mcp",
      "headers": { "Authorization": "Basic <base64 user:http-password>" }
    }
  }
}
```

Codex (`~/.codex/config.toml`):

```toml
[mcp_servers.gerrit]
url = "https://review.example.org/a/plugins/mcp/mcp"
http_headers = { Authorization = "Basic <base64 user:http-password>" }
```

## Security

- **The HTTP credential is the user.** Whoever holds it can do everything that user can do in
  Gerrit over HTTP and Git, not only what this plugin exposes. Keep it out of shared
  configuration files and revoke it in Gerrit when it leaks. Where Gerrit offers several
  authentication tokens per account, create one for the agent. On Gerrit 3.12 an account has a
  single HTTP password: generating a new one replaces the one your Git client already uses.
- **The capability limits who may use MCP**, not what they see: a user with `mcp-useMcp` reaches
  through MCP exactly what Gerrit already lets them read. Without it the endpoint answers `403`.
- Anonymous requests get `401`. Requests carrying an `Origin` header other than the origin of
  `gerrit.canonicalWebUrl` get `403`, so a web page cannot drive the endpoint with a browser
  session. Without `gerrit.canonicalWebUrl`, every request carrying an `Origin` is refused;
  command-line agents do not send one.
- Tool results contain text written by other users (commit messages, comments). Agents must
  treat it as data, not instructions.
- **Write tools are off by default.** Once enabled, an agent can vote, comment, add
  reviewers, create, abandon and revert changes in the user's name, wherever that user may: text planted in a change could talk
  an agent into it. Enable them knowingly and keep confirmation prompts on in the agent.
- Use HTTPS: Basic credentials are only encoded, not encrypted.

Report vulnerabilities as described in [SECURITY.md](SECURITY.md).

## Development

See [development](docs/development.md) and [CONTRIBUTING.md](CONTRIBUTING.md).

The tool set follows the use cases of the Python
[gerrit-mcp-server](https://gerrit.googlesource.com/gerrit-mcp-server); no code was ported.
