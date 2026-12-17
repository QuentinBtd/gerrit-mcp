# Compatibility

| Gerrit exact release | Java | Bazel JAR | Unit tests | In-process acceptance tests | Packaged server |
| --- | --- | --- | --- | --- | --- |
| 3.15.0 | 25 (JAR targets Java 21) | passed | passed | passed | not tested |
| 3.14.4 | 21 | passed | passed | passed | not tested |
| 3.13.10 | 21 | passed | passed | passed | not tested |
| 3.12.11 | 21 | passed | passed | passed | not tested |

3.14 is the reference series. Use the JAR built for the server's series: the manifest carries
the matching `Gerrit-ApiVersion`. Exact releases and artifact checksums are pinned in
`tools/gerrit-releases.json`. Passing these exact releases does not prove every patch release
of a series.

All four series expose `javax.servlet` to plugins and ship Gson, so one source tree serves
them all and the JAR bundles no dependency. The official MCP Java SDK is not used: its servlet
transports need `jakarta.servlet` 6, Jackson and Reactor, none of which Gerrit provides.

"Packaged server" means the built JAR loaded into a real Gerrit of that release and driven by a
real MCP client. It has not been done yet for any series.
