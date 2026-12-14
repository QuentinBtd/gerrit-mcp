#!/usr/bin/env python3
"""Verify identity, documentation and absence of bundled Gerrit or third-party classes."""

import sys
import zipfile

REQUIRED = {
    "Gerrit-PluginName": "mcp",
    "Gerrit-ApiType": "plugin",
    "Gerrit-ReloadMode": "restart",
    "Gerrit-Module": "io.github.quentinbtd.gerrit.mcp.Module",
    "Gerrit-HttpModule": "io.github.quentinbtd.gerrit.mcp.HttpModule",
}


def main(path, version, release):
    with zipfile.ZipFile(path) as jar:
        raw = jar.read("META-INF/MANIFEST.MF").decode().replace("\r\n ", "")
        manifest = dict(line.split(": ", 1) for line in raw.splitlines() if ": " in line)
        for key, value in {
            **REQUIRED,
            "Implementation-Version": "v" + version,
            "Gerrit-ApiVersion": release,
        }.items():
            if manifest.get(key) != value:
                raise SystemExit(f"incorrect {key}: {manifest.get(key)!r}")
        names = set(jar.namelist())
        for name in [
            "LICENSE",
            "NOTICE",
            "Documentation/about.md",
            "Documentation/config.md",
            "claude-desktop/manifest.json",
            "claude-desktop/server/index.js",
            "io/github/quentinbtd/gerrit/mcp/Module.class",
            "io/github/quentinbtd/gerrit/mcp/HttpModule.class",
        ]:
            if name not in names:
                raise SystemExit(f"missing {name}")
        foreign = [
            n for n in names if n.endswith(".class") and not n.startswith("io/github/quentinbtd/gerrit/mcp/")
        ]
        if foreign:
            raise SystemExit(f"foreign classes bundled: {foreign[:5]}")
    print(f"{path}: verified ({version}, Gerrit {release})")


if __name__ == "__main__":
    main(*sys.argv[1:])
