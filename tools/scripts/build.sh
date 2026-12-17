#!/usr/bin/env bash
# Canonical Bazel build.
source "$(dirname "$0")/lib.sh"
cd "$ROOT"
series=("${@:-3.14}")
[[ "${1:-}" == all ]] && series=("${SERIES_ALL[@]}")
mkdir -p dist
for s in "${series[@]}"; do
  check_series "$s"
  bazel build --config="gerrit-$s" --repo_env=MCP_PLUGIN_VERSION="${MCP_PLUGIN_VERSION:-}" //:mcp_deploy.jar
  version="${MCP_PLUGIN_VERSION:-$(plugin_version)}"
  out="dist/mcp-$version-gerrit-$s.jar"
  cp -f bazel-bin/mcp_deploy.jar "$out"
  python3 -I tools/scripts/check_jar.py "$out" "$version" "$(gerrit_release "$s")" >&2
  printf '%s\n' "$ROOT/$out"
done
