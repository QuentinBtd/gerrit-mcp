# Configuration

Settings go in `$GERRIT_SITE/etc/gerrit.config`, in the `plugin.@PLUGIN@` section. They are
read from the configuration Gerrit loaded when it started: restart Gerrit after a change.
Reloading the plugin is not enough.

```ini
[plugin "@PLUGIN@"]
    enabled = true
    writeTools = false
    maxResults = 50
    maxDiffBytes = 200000
```

`plugin.@PLUGIN@.enabled`
:   When `false`, the endpoint answers `404 Not Found` to every request. Default: `true`.

`plugin.@PLUGIN@.writeTools`
:   When `true`, the tools that change something are offered too: comment, vote, manage draft
    comments, reviewers and the attention set, create, edit, rebase, cherry-pick, move, submit,
    abandon, restore, revert and delete changes, create branches and tags, and remove a
    published comment.
    They act as the calling user, within that user's Gerrit permissions. When `false`, they
    are not listed and calling one is refused. Default: `false`.

`plugin.@PLUGIN@.maxResults`
:   Maximum number of entries in one page of a paged list (for example changes of a search).
    Tools say when a result was cut and how to get the next page. Minimum `1`. Default: `50`.

`plugin.@PLUGIN@.maxDiffBytes`
:   Maximum size in bytes of the text a tool returns in one call. Searches return fewer
    whole entries (at least one) and say how to get the next page; other output is cut and ends with a
    `[truncated: ...]` line added on top of the limit. Minimum `1`. Default: `200000`.

## Capability

`@PLUGIN@-useMcp` (**Use MCP**)
:   Required to use the endpoint; requests without it get `403 Forbidden`. Grant it to a group
    under **Global Capabilities** in the `All-Projects` access screen. Administrators always
    have it.
