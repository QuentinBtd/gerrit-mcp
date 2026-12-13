# Contributing

Use Java 21 and the pinned tools in `.mise.toml`. Install mise, then `mise trust`,
`mise install`, `mise run setup` and `mise run hooks:install`.
Run `mise run verify` before proposing a change. See [development](docs/development.md).

Write one failing behavior test, execute RED, implement minimally, execute GREEN.
Never use real account data or credentials in tests.
Use Conventional Commits (`feat:`, `fix:`, `docs:`, `test:`, `ci:`); PR titles should be
Conventional Commits too. English code, docs, commit subjects and PR descriptions.

CI runs on every PR and push to `main` (formatting/lint, Conventional Commits, unit tests,
all-series build and acceptance). Runs start automatically for maintainers; PRs from forks or
first-time contributors wait for **Approve workflows to run** (GitHub's default policy).
Publishing, merging and releasing require separate authorization.
