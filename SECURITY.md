# Security policy

This plugin is unreleased and has not been audited.
Report vulnerabilities privately to the repository owner (GitHub **Security → Report a
vulnerability**) rather than in a public issue, and never include credentials or change data.
Include the exact Gerrit patch release and plugin revision.

The plugin adds one servlet. It relies on Gerrit for authentication, requires the `mcp-useMcp`
capability on every request, refuses foreign `Origin` headers, and reaches Gerrit data only
through the Gerrit Java API as the calling user. See the Security section of the
[README](README.md).
