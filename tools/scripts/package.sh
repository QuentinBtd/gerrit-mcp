#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
cd "$ROOT"
version="${MCP_PLUGIN_VERSION:-$(plugin_version)}"
bash tools/scripts/build.sh all
python3 -I - "$version" <<'PY'
import json, pathlib, subprocess, sys
v=sys.argv[1]
p=pathlib.Path('dist')
r=json.load(open('tools/gerrit-releases.json'))
info={'plugin':'mcp','version':v,'sourceRevision':subprocess.check_output(['git','rev-parse','HEAD'],text=True).strip(),'gerrit':r['series'],'builder':'Bazel '+pathlib.Path('.bazelversion').read_text().strip()}
(p/f'mcp-{v}-build-info.json').write_text(json.dumps(info,indent=2)+'\n')
(p/f'mcp-{v}-THIRD-PARTY.txt').write_text('mcp: Apache-2.0. No third-party code is bundled. Gerrit API is neverlink and is not redistributed.\n')
PY
(
  cd dist
  sha256sum mcp-"$version"-gerrit-*.jar mcp-"$version"-build-info.json mcp-"$version"-THIRD-PARTY.txt >"mcp-$version.sha256"
)
