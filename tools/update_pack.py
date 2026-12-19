#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Regenerate the packwiz pack in pack/ so it points at a released Glyphwright jar.

Usage: tools/update_pack.py <version> <path-to-jar>
Players' launchers run packwiz-installer before each launch; it reads pack/pack.toml from main,
downloads the jar listed here, checks its sha256, and replaces the old version.
"""
import hashlib
import pathlib
import sys

REPO = "Dvrkstvr/glyphwright"
MC_VERSION = "1.21.1"
NEOFORGE_VERSION = "21.1.268"


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def main() -> None:
    version, jar_path = sys.argv[1], pathlib.Path(sys.argv[2])
    pack = pathlib.Path(__file__).resolve().parent.parent / "pack"
    (pack / "mods").mkdir(parents=True, exist_ok=True)

    jar_name = f"glyphwright-{version}.jar"
    mod_toml = (
        'name = "Glyphwright"\n'
        f'filename = "{jar_name}"\n'
        'side = "both"\n'
        "\n"
        "[download]\n"
        f'url = "https://github.com/{REPO}/releases/download/v{version}/{jar_name}"\n'
        'hash-format = "sha256"\n'
        f'hash = "{sha256(jar_path.read_bytes())}"\n'
    )
    (pack / "mods" / "glyphwright.pw.toml").write_text(mod_toml, newline="\n")

    index_toml = (
        'hash-format = "sha256"\n'
        "\n"
        "[[files]]\n"
        'file = "mods/glyphwright.pw.toml"\n'
        f'hash = "{sha256(mod_toml.encode())}"\n'
        "metafile = true\n"
    )
    (pack / "index.toml").write_text(index_toml, newline="\n")

    pack_toml = (
        'name = "Glyphwright"\n'
        'author = "Dvrkstvr"\n'
        f'version = "{version}"\n'
        'pack-format = "packwiz:1.1.0"\n'
        "\n"
        "[index]\n"
        'file = "index.toml"\n'
        'hash-format = "sha256"\n'
        f'hash = "{sha256(index_toml.encode())}"\n'
        "\n"
        "[versions]\n"
        f'minecraft = "{MC_VERSION}"\n'
        f'neoforge = "{NEOFORGE_VERSION}"\n'
    )
    (pack / "pack.toml").write_text(pack_toml, newline="\n")
    print(f"pack/ now points at {jar_name}")


if __name__ == "__main__":
    main()
