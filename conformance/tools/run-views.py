#!/usr/bin/env python3
"""Runs the SQL Android's FilterCompiler wrote (from the oracle's `views` command) against the tables
Room exports, and writes what each rule shows.

    python3 -I conformance/tools/run-views.py asked.json out.json
"""
import json
import os
import sqlite3
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SCHEMAS = os.path.join(HERE, "..", "..", "app", "schemas", "ie.shoonya.yantra.data.db.AppDatabase")


def schema():
    latest = max((f for f in os.listdir(SCHEMAS) if f.endswith(".json")), key=lambda f: int(f[:-5]))
    with open(os.path.join(SCHEMAS, latest), encoding="utf-8") as f:
        return {e["tableName"]: e for e in json.load(f)["database"]["entities"]}


ENTITIES = schema()


def database(rows):
    db = sqlite3.connect(":memory:")
    for name, entity in ENTITIES.items():
        db.execute(entity["createSql"].replace("${TABLE_NAME}", name))
        for index in entity.get("indices", []):
            db.execute(index["createSql"].replace("${TABLE_NAME}", name))
    for table, list_of in rows.items():
        # What no rule reads, but the table insists on.
        need = {f["columnName"]: ("" if f["affinity"] == "TEXT" else 0)
                for f in ENTITIES[table]["fields"] if f.get("notNull")}
        for row in list_of:
            full = {**need, **{k: v for k, v in row.items() if v is not None}}
            db.execute("INSERT OR REPLACE INTO %s (%s) VALUES (%s)"
                       % (table, ",".join(full), ",".join("?" * len(full))), list(full.values()))
    return db


def ask(db, sql, args):
    cursor = db.execute(sql, args)
    at = [c[0] for c in cursor.description].index("id")
    return [row[at] for row in cursor.fetchall()]


with open(sys.argv[1], encoding="utf-8") as f:
    worlds = json.load(f)
asked = shown = 0
for world in worlds:
    db = database(world.pop("rows"))
    for view in world["views"]:
        view["ids"] = ask(db, view.pop("sql"), view.pop("args"))
        sql, args = view.pop("doneSql", None), view.pop("doneArgs", None)
        if sql is not None:
            view["doneIds"] = ask(db, sql, args)
        asked += 1
        shown += 1 if view["ids"] else 0
    db.close()
with open(sys.argv[2], "w", encoding="utf-8") as f:
    json.dump(worlds, f, ensure_ascii=False, separators=(",", ":"))
    f.write("\n")
print("%d views of %d workspaces, %d with something in them" % (asked, len(worlds), shown))
