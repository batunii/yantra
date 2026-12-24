#!/usr/bin/env python3
"""Random smart-list rules for the Kotlin oracle → conformance/tools/filter-sources.json.

The oracle writes what `parseFilter` + `FilterSerializer` (data/filter/Filter.kt) make of each, and
what `applyOnCreateFor` derives, into conformance/meta/filters-random.json. The seed is fixed, so the
same rules come out every time. Most are rules an app would write; the rest are the things a newer
build or a hand could: unknown kinds, extra and duplicate keys, wrong types, odd numbers, cut-off
text. Numbers that Kotlin reads but cannot write back (NaN, Infinity, 1e999) are left out: Android
throws on saving those.

    python3 -I conformance/tools/make-filters.py [count] [out.json]
"""
import json
import os
import random
import sys

rng = random.Random(20261224)


def q(s):
    return json.dumps(s, ensure_ascii=rng.random() < 0.15)


WORDS = ["invoice", "a b", "Café", "\U0001F600", 'quo"te', "back\\slash", "50%", "x_y", "", " ", "tab\there", "Dublin"]
NUMBERS = ["0", "1", "-1", "5", "30", "5.0", "5.5", "-0", "-0.0", "1e3", "1E+2", "10e-1", "1e-1", "007", "+5", "-007",
           ".5", "5.", "1.50", "1e30", "2147483647", "2147483648", "-2147483649", "1798070400000",
           "9223372036854775807", "9223372036854775808", "18446744073709551615", "18446744073709551616",
           "0.1000000000000000055", "123456789.125", "0.0009999", "10000000.0", "1d", "2.5e-10", "1e-400"]
BARE = ["true", "false", "TRUE", "False", "bare", "NULL", "-", "1_000", "0x10", "1e", "-e3", "(", "é"]
QUOTED_NUMBERS = ['"5"', '" 5 "', '"1e3"', '"1e+"', '"1d"', '"0x1p3"', '"5x"', '""', '"\\t5"', '"-e3"', '"100e-2"',
                  '"101e-2"', '"0e99"', '"-9223372036854775808"', '"1."', '".5e1f"', '"1 2"', '"\\"5\\""', '"TrUe"']


def junk(depth=0):
    r = rng.random()
    if depth < 2 and r < 0.12:
        return obj([(rng.choice(["a", "b", "kind", "newer", "filters"]), junk(depth + 1)) for _ in range(rng.randrange(3))])
    if depth < 2 and r < 0.2:
        return "[" + ",".join(junk(depth + 1) for _ in range(rng.randrange(3))) + "]"
    if r < 0.45:
        return rng.choice(NUMBERS)
    if r < 0.6:
        return rng.choice(QUOTED_NUMBERS)
    if r < 0.75:
        return rng.choice(BARE)
    if r < 0.85:
        return "null"
    return q(rng.choice(WORDS))


def obj(pairs):
    sp = " " if rng.random() < 0.05 else ""
    return "{" + sp + ",".join(q(k) + ":" + sp + v for k, v in pairs) + sp + "}"


def maybe(pairs, key, value, chance=0.5):
    if rng.random() < chance:
        pairs.append((key, value()))


def boolean():
    return rng.choice(["true", "false"])


def one_of(*values):
    return lambda: q(rng.choice(values))


def day():
    pairs = []
    maybe(pairs, "rel", one_of("day", "weekday", "week_start", "week_end", "month_start", "month_end"), 0.7)
    maybe(pairs, "n", lambda: str(rng.randrange(-3, 8)))
    maybe(pairs, "date", one_of("2026-12-24", "2027-01-31", "soon"), 0.3)
    return obj(mutate(pairs))


def mutate(pairs):
    """What a newer build or a hand might do to one object."""
    if rng.random() > 0.2:
        return pairs
    pairs = list(pairs)
    for _ in range(rng.randrange(1, 3)):
        r = rng.random()
        if pairs and r < 0.4:
            i = rng.randrange(len(pairs))
            pairs[i] = (pairs[i][0], junk())
        elif pairs and r < 0.55:
            del pairs[rng.randrange(len(pairs))]
        elif pairs and r < 0.65:
            k, _ = rng.choice(pairs)
            pairs.append((k, junk()))
        elif r < 0.75 and pairs:
            rng.shuffle(pairs)
        else:
            pairs.insert(rng.randrange(len(pairs) + 1), (rng.choice(["extra", "sort", "z", "newer"]), junk()))
    return pairs


def clause(depth=0):
    kinds = ["done", "in_progress", "type", "prop", "prop", "prop", "has_label", "in_workspace", "in_list",
             "title", "has_subtasks", "is_subtask", "time_spent", "unknown"]
    if depth < 3:
        kinds += ["all", "all", "any", "not"]
    kind = rng.choice(kinds)
    wrapped = kind in ("title", "has_subtasks", "is_subtask", "time_spent")
    pairs = []
    if kind in ("all", "any"):
        pairs.append(("filters", "[" + ",".join(clause(depth + 1) for _ in range(rng.randrange(4))) + "]"))
    elif kind == "not":
        pairs.append(("filter", clause(depth + 1)))
    elif kind in ("done", "in_progress", "has_subtasks", "is_subtask"):
        pairs.append(("value", boolean()))
    elif kind == "type":
        pairs.append(("value", q(rng.choice(["task", "note"]))))
    elif kind == "prop":
        pairs.append(("defId", q(rng.choice(["builtin-due", "builtin-deadline", "builtin-priority", "builtin-assignee", "d"]))))
        pairs.append(("op", q(rng.choice(["eq", "neq", "lt", "lte", "gt", "gte", "is_set", "not_set"]))))
        maybe(pairs, "text", lambda: q(rng.choice(WORDS + ["High", "sai"])), 0.25)
        maybe(pairs, "number", lambda: rng.choice(["5", "5.0", "0.5", "1.0E7", "1.25E-4", "-3.0", "-0.0"]), 0.15)
        maybe(pairs, "date", lambda: rng.choice(["1798070400000", "0", "7"]), 0.2)
        maybe(pairs, "bool", boolean, 0.1)
        maybe(pairs, "dateRel", one_of("today_start", "today_end"), 0.2)
        maybe(pairs, "day", day, 0.2)
        maybe(pairs, "me", boolean, 0.1)
    elif kind == "has_label":
        pairs.append(("labelId", q(rng.choice([":label:bug", "w:label:work-trips", "bare"]))))
    elif kind == "in_workspace":
        pairs.append(("workspaceId", q(rng.choice(["", "w1", "w2"]))))
        maybe(pairs, "slug", one_of("owner/name", "Org/Repo", ""))
    elif kind == "in_list":
        pairs.append(("listId", q(rng.choice(["l1", "l2"]))))
    elif kind == "title":
        pairs.append(("contains", q(rng.choice(WORDS))))
        maybe(pairs, "not", boolean)
    elif kind == "time_spent":
        pairs.append(("op", q(rng.choice(["eq", "gt", "gte", "lt"]))))
        pairs.append(("minutes", rng.choice(["0", "30", "90"])))
    else:
        kind = rng.choice(["moon_phase", "tagged", "Title", ""])
        pairs = [(rng.choice(["a", "value", "phase", "n"]), junk()) for _ in range(rng.randrange(4))]

    pairs = mutate([("kind", q(kind))] + pairs)
    out = obj(pairs)
    # The newer kinds are written wrapped, sometimes bare; other things turn up under `newer` too.
    if rng.random() < (0.8 if wrapped else 0.04):
        beside = "[" + (clause(depth + 1) if rng.random() < 0.08 else "") + "]"
        outer = [("kind", q("all")), ("filters", beside), ("newer", out)]
        return obj(mutate(outer))
    return out


def rule():
    r = rng.random()
    if r < 0.45:
        top = [obj([("kind", q("type")), ("value", q("task"))])] + [clause(1) for _ in range(rng.randrange(1, 4))]
        text = obj([("kind", q("all")), ("filters", "[" + ",".join(top) + "]")])
    else:
        text = clause()
    if rng.random() < 0.04:
        cut = rng.randrange(len(text) + 1)
        text = text[:cut] + rng.choice(["", "}", ",", "]", '"', " x", "\\", "/*c*/"]) + (text[cut:] if rng.random() < 0.5 else "")
    return text


count = int(sys.argv[1]) if len(sys.argv) > 1 else 400
out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "filter-sources.json")
with open(out, "w", encoding="utf-8") as f:
    json.dump([rule() for _ in range(count)], f, indent=1, ensure_ascii=True)
    f.write("\n")
print(count, "rules")
