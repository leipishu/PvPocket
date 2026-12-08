#!/usr/bin/env python3
"""Lay down legacy/1.20.1/src from src/, once.

This is a bootstrap, not a build step. After it runs, the legacy tree is ordinary source that is
edited in place: no gen-src, no rename table, no //? markers. Nothing in either Gradle root calls
this script again.

What it does, per file:

  1. resolves every //? if block for 1.20.1, so only the branch that holds there survives
  2. applies 1.20.1-bootstrap.tsv (whole-word renames, same engine as gen.py)
  3. rewrites the two mixin configs' compatibilityLevel from JAVA_21 to JAVA_17
  4. maps the loader directories: neoforge -> forge, client-neoforge -> client-forge

It does NOT write META-INF/mods.toml or pack.mcmeta. Those are Forge 1.20.1 files with no
counterpart in src/, and their schema differs (1.20.1 says `mandatory`, not `type = "required"`),
so they are hand-written and left alone.

Usage:
    python scripts/port/seed-legacy-1.20.1.py            # refuses to overwrite an existing tree
    python scripts/port/seed-legacy-1.20.1.py --force    # re-seed, discarding local edits

Exit code: 0 written, 1 refused, 2 bad invocation.
"""
import argparse
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

from gen import TEXT_SUFFIXES, load_table, resolve_blocks  # noqa: E402

TARGET = "1.20.1"

# One cell of the version axis: the loader directory names differ because 1.20.1 uses Forge.
DIRECTORY_MAP = {
    "neoforge": "forge",
    "client-neoforge": "client-forge",
}

# Files under src/ that must not be copied: their 1.20.1 counterpart is hand-written.
SKIP = {
    "neoforge/resources/META-INF/neoforge.mods.toml",
}

# Data directories the loader reads under a different name. 1.20.1 looks structures up in
# data/<ns>/structures; a mismatch is silent, the template manager just reports it missing.
PATH_MAP = [
    ("main/resources/data/pvpocket/structure/", "main/resources/data/pvpocket/structures/"),
]

# JSON cannot carry //? markers, so the one value that differs per version is rewritten here.
JSON_FIXUPS = [
    ('"compatibilityLevel": "JAVA_21"', '"compatibilityLevel": "JAVA_17"'),
]


def mapped_path(relative):
    """src/<set>/<kind>/... -> <set>/<kind>/... with loader and data-directory renames applied."""
    relative = relative.replace("\\", "/")
    for old, new in PATH_MAP:
        if relative.startswith(old):
            relative = new + relative[len(old):]
            break
    parts = relative.split("/")
    parts[0] = DIRECTORY_MAP.get(parts[0], parts[0])
    return os.path.join(*parts)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--src", default=None)
    parser.add_argument("--out", default=None)
    parser.add_argument("--table", default=None)
    parser.add_argument("--force", action="store_true")
    args = parser.parse_args()

    repo = os.path.abspath(os.path.join(HERE, "..", ".."))
    src = args.src or os.path.join(repo, "src")
    out = args.out or os.path.join(repo, "legacy", TARGET, "src")
    table_path = args.table or os.path.join(HERE, "%s-bootstrap.tsv" % TARGET)

    if os.path.isdir(out) and os.listdir(out) and not args.force:
        print("[seed] %s 已存在，拒绝覆盖（要重来加 --force）" % out)
        return 1

    table = load_table(table_path)
    written = 0
    skipped = 0
    for root, _, names in os.walk(src):
        for name in names:
            source = os.path.join(root, name)
            relative = os.path.relpath(source, src).replace("\\", "/")
            if relative in SKIP:
                skipped += 1
                continue
            destination = os.path.join(out, mapped_path(relative))
            os.makedirs(os.path.dirname(destination), exist_ok=True)
            if os.path.splitext(name)[1].lower() in TEXT_SUFFIXES:
                with open(source, encoding="utf-8", newline="") as handle:
                    text = handle.read()
                text = resolve_blocks(text, TARGET, relative)
                for pattern, replacement in table:
                    text = pattern.sub(replacement, text)
                for old, new in JSON_FIXUPS:
                    text = text.replace(old, new)
                with open(destination, "w", encoding="utf-8", newline="") as handle:
                    handle.write(text)
            else:
                with open(source, "rb") as handle:
                    data = handle.read()
                with open(destination, "wb") as handle:
                    handle.write(data)
            written += 1

    print("[seed] %d file(s) -> %s (%d skipped, %d rename(s), target %s)"
          % (written, out, skipped, len(table), TARGET))
    return 0


if __name__ == "__main__":
    sys.exit(main())
