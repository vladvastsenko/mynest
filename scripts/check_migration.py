"""Exercise Room migration SQL on SQLite against the generated v2 schema (not device SQLCipher)."""
import json
import re
import sqlite3
from pathlib import Path
schemas = Path("app/schemas/fi.vladi.mynest.data.NestDatabase")
def database(v):
    db = sqlite3.connect(":memory:")
    db.execute("PRAGMA foreign_keys=ON")
    for e in json.loads((schemas/f"{v}.json").read_text())["database"]["entities"]:
        db.execute(e["createSql"].replace("${TABLE_NAME}", e["tableName"]))
        for idx in e.get("indices", []):
            db.execute(idx["createSql"].replace("${TABLE_NAME}", e["tableName"]))
    return db
migrated=database(1)
migrated.execute("INSERT INTO households VALUES ('default','Preserve me')")
code=Path("app/src/main/java/fi/vladi/mynest/data/NestDatabase.kt").read_text()
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code):
    migrated.execute(sql)
fresh=database(3)
tables=[r[0] for r in fresh.execute("SELECT name FROM sqlite_master WHERE type='table'")]
for table in tables:
    for pragma in ("table_info","foreign_key_list","index_list"):
        a=migrated.execute(f"PRAGMA {pragma}({table})").fetchall()
        b=fresh.execute(f"PRAGMA {pragma}({table})").fetchall()
        assert sorted(a)==sorted(b),(table,pragma,a,b)
assert migrated.execute("SELECT displayName FROM households").fetchone()==("Preserve me",)
migrated.execute("INSERT INTO assets VALUES ('a','Asset','','','','','', '',NULL,'EUR','','')")
migrated.execute("INSERT INTO assets VALUES ('b','Asset 2','','','','','', '',NULL,'EUR','','')")
migrated.execute("INSERT INTO documents VALUES ('d','Document','image/jpeg','hash',1,'photo','','','')")
migrated.execute("INSERT INTO document_chunks VALUES ('d',0,X'01')")
migrated.execute("INSERT INTO asset_documents VALUES ('a','d')")
migrated.execute("INSERT INTO asset_documents VALUES ('b','d')")
migrated.execute("INSERT INTO warranties VALUES ('w','a',12,'2027-01-01',30,'')")
migrated.execute("DELETE FROM assets WHERE id='a'")
assert migrated.execute("SELECT count(*) FROM documents").fetchone()==(1,)
assert migrated.execute("SELECT count(*) FROM asset_documents").fetchone()==(1,)
assert migrated.execute("SELECT count(*) FROM warranties").fetchone()==(0,)
migrated.execute("DELETE FROM documents WHERE id='d'")
assert migrated.execute("SELECT count(*) FROM document_chunks").fetchone()==(0,)
assert migrated.execute("SELECT count(*) FROM asset_documents").fetchone()==(0,)
assert migrated.execute("PRAGMA foreign_key_check").fetchall()==[]
print("Migration 1->3, preserved household and shared-document deletion semantics verified")
