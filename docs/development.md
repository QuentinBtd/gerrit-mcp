# Development

The toolchain is pinned in `.mise.toml` (Java Temurin 21, Bazelisk, formatters and linters) and
`.bazelversion`. Exact Gerrit releases and checksums live in `tools/gerrit-releases.json`.

```sh
mise trust && mise install
mise run setup
mise run hooks:install
mise run fmt
mise run lint
mise run test                      # unit tests, Gerrit 3.14
mise run test:integration          # in-process acceptance tests, Gerrit 3.14
mise run test:matrix               # both, every supported series
mise run build -- 3.14             # dist/mcp-<version>-gerrit-3.14.jar
mise run verify                    # everything CI requires
```

Tasks delegate to `tools/scripts` so local and CI runs share one implementation. Select a
Gerrit series in direct Bazel invocations with `--config=gerrit-3.12|3.13|3.14|3.15`; the
3.15 config also switches to JDK 25, which that series requires.

## Layout

- `McpServlet`: the endpoint. HTTP checks (enabled, Origin, authentication, capability,
  method), then JSON-RPC dispatch of `initialize`, `ping`, `tools/list` and `tools/call`.
- `JsonRpc`: parsing and validation of JSON-RPC messages, protocol errors.
- `ToolRegistry`, `Tool`, `Schema`: the tools, their argument schemas and validation, and the
  conversion of Gerrit errors into tool errors.
- One class per tool (`QueryChanges`, `GetChangeDetails`).

The JAR bundles no dependency: JSON is handled with the Gson that Gerrit provides, and
`tools/scripts/check_jar.py` fails the build if a foreign class is packaged.

## Adding a tool

Write the failing acceptance test in `McpIT` first, then implement `Tool` and register it in
`ToolRegistry`. Call Gerrit through `GerritApi` only, so that the calling user's permissions
apply. Descriptions and schemas are read by language models: say what the tool returns, how
results are limited, and give examples of valid arguments.
