#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
cd "$ROOT"
version="${MCP_PLUGIN_VERSION:-$(plugin_version)}"
bash tools/scripts/build.sh all
python3 -I - "$version" <<'PY'
import json, pathlib, subprocess, sys, zipfile
v=sys.argv[1]
p=pathlib.Path('dist')
r=json.load(open('tools/gerrit-releases.json'))
info={'plugin':'mcp','version':v,'sourceRevision':subprocess.check_output(['git','rev-parse','HEAD'],text=True).strip(),'gerrit':r['series'],'builder':'Bazel '+pathlib.Path('.bazelversion').read_text().strip()}
(p/f'mcp-{v}-build-info.json').write_text(json.dumps(info,indent=2)+'\n')
(p/f'mcp-{v}-THIRD-PARTY.txt').write_text('mcp: Apache-2.0. No third-party code is bundled. Gerrit API is neverlink and is not redistributed.\n')
# Claude Desktop bundle: stored and dated 1980 so that a rebuild gives the same bytes.
m=json.load(open('src/main/resources/claude-desktop/manifest.json'))
m['version']=v
with zipfile.ZipFile(p/f'mcp-{v}-claude-desktop.mcpb','w') as z:
    for name,data in (('manifest.json',json.dumps(m,indent=2)+'\n'),('server/index.js',pathlib.Path('src/main/resources/claude-desktop/server/index.js').read_text())):
        i=zipfile.ZipInfo(name,(1980,1,1,0,0,0))
        i.external_attr=0o644<<16
        z.writestr(i,data)
PY
(
  cd dist
  sha256sum mcp-"$version"-gerrit-*.jar mcp-"$version"-claude-desktop.mcpb mcp-"$version"-build-info.json mcp-"$version"-THIRD-PARTY.txt >"mcp-$version.sha256"
)
