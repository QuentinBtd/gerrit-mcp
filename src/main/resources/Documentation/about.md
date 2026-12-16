A Model Context Protocol (MCP) server built into Gerrit, so AI agents can read code reviews
with nothing to install on the user's machine.

## What users get

- An MCP endpoint at `/a/plugins/@PLUGIN@/mcp` (Streamable HTTP transport, stateless).
- Tools to search changes and read their details, files, diffs, comments and relation chain,
  and to browse projects, branches, accounts and groups.
- Optionally, when the administrator enables them (see [configuration](config.md)), tools to
  act on changes: comment, vote, edit files, rebase, submit, abandon, delete and more.
- Every tool runs as the authenticated user through the Gerrit API: project visibility and
  ACLs apply exactly as in the web UI.

Agents connect with the endpoint URL and the user's Gerrit HTTP credentials, for example:

```sh
claude mcp add --transport http gerrit https://review.example.org/a/plugins/@PLUGIN@/mcp \
  --header "Authorization: Basic <base64 of user:http-password>"
```

Claude Desktop users install [this server's bundle](../bundle) instead (sign in first): it
is named after this server, knows its URL and asks only for the username and HTTP password.

## Access

Authentication is Gerrit's own; the plugin has none. Using the endpoint requires the global
capability **Use MCP** (`@PLUGIN@-useMcp`), which administrators grant to groups in the
`All-Projects` access screen. Administrators always have it.

See [configuration](config.md).
