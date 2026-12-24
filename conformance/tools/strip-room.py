#!/usr/bin/env python3
"""Room's annotations off data/db/Entities.kt, so the oracle can compile the entities without the SDK.

    python3 -I conformance/tools/strip-room.py Entities.kt out.kt
"""
import sys

ROOM = ("Entity", "ColumnInfo", "PrimaryKey", "ForeignKey", "Index", "Ignore")


def skip_string(s, i):
    """The index after the string literal opening at i."""
    if s.startswith('"""', i):
        return s.index('"""', i + 3) + 3
    i += 1
    while s[i] != '"':
        i += 2 if s[i] == "\\" else 1
    return i + 1


def strip(s):
    out, i = [], 0
    while i < len(s):
        # Comments and strings are copied as they are: they may hold parentheses and at signs.
        if s.startswith("//", i):
            j = s.find("\n", i)
            j = len(s) if j < 0 else j
            out.append(s[i:j])
            i = j
        elif s.startswith("/*", i):
            j = s.index("*/", i + 2) + 2
            out.append(s[i:j])
            i = j
        elif s[i] == '"':
            j = skip_string(s, i)
            out.append(s[i:j])
            i = j
        elif s[i] == "@" and any(s.startswith(name, i + 1) for name in ROOM):
            i += 1
            while i < len(s) and s[i].isalnum():
                i += 1
            if i < len(s) and s[i] == "(":
                depth = 0
                while True:
                    if s[i] == '"':
                        i = skip_string(s, i)
                        continue
                    depth += {"(": 1, ")": -1}.get(s[i], 0)
                    i += 1
                    if depth == 0:
                        break
        else:
            out.append(s[i])
            i += 1
    return "".join(line for line in "".join(out).splitlines(True) if not line.startswith("import androidx.room"))


with open(sys.argv[1], encoding="utf-8") as f:
    text = strip(f.read())
if "@ColumnInfo" in text or "data class NodeEntity" not in text:
    sys.exit("strip-room: Entities.kt is not what this expects")
with open(sys.argv[2], "w", encoding="utf-8") as f:
    f.write(text)
