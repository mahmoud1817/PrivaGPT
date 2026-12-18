"""Host SQLite regression against committed Room JSON and actual Kotlin migration SQL."""
import json
import re
import sqlite3
from pathlib import Path

root = Path(__file__).resolve().parents[3]
schemas = root / "app/schemas/com.privagpt.mobile.data.db.PrivaDatabase"
kotlin = (root / "app/src/main/java/com/privagpt/mobile/data/db/PrivaDatabase.kt").read_text()
steps = {}
for version in (1, 2, 3):
    body = kotlin.split(f"val MIGRATION_{version}_{version + 1}:", 1)[1].split("\n        }", 1)[0]
    steps[version] = [
        long or short
        for long, short in re.findall(r'db\.execSQL\(\s*(?:"""(.*?)"""|"([^"]*)")', body, re.S)
    ]
    assert steps[version], version


def schema(db, version):
    items = json.loads((schemas / f"{version}.json").read_text())["database"]["entities"]
    for entity in items:
        db.execute(entity["createSql"].replace("${TABLE_NAME}", entity["tableName"]))
        for index in entity.get("indices", []):
            db.execute(index["createSql"].replace("${TABLE_NAME}", entity["tableName"]))
        for trigger in entity.get("contentSyncTriggers", []):
            db.execute(trigger)
    return [item["tableName"] for item in items]


def snapshot(db, names):
    return {
        name: tuple(db.execute(f"PRAGMA {pragma}('{name}')").fetchall() for pragma in
                    ("table_info", "foreign_key_list", "index_list"))
        for name in names
    }


reference = sqlite3.connect(":memory:")
names = schema(reference, 4)
expected = snapshot(reference, names)

for version in (1, 2, 3):
    db = sqlite3.connect(":memory:")
    db.execute("PRAGMA foreign_keys=ON")
    schema(db, version)
    db.execute("INSERT INTO rag_documents VALUES (1,'fixture','fixture',10,1,0)")
    db.execute("INSERT INTO rag_chunks (id,docId,chunkIndex,content,embeddingBytes,tokenCount) VALUES (1,1,0,'fixture',X'',1)")
    if version >= 2:
        db.execute("INSERT INTO chat_sessions VALUES (1,'fixture','local','test',0,0)")
        for idx, text in enumerate(("retained", "\U0001f4ce clean", "\u00f0\u0178\u201c\u017d historical"), 1):
            db.execute("INSERT INTO chat_messages VALUES (?,1,'user',?,'local','test',NULL,0,0,0,0)", (idx, text))
    if version >= 3:
        db.execute("INSERT INTO rag_source_parts (docId,paragraphIndex,partIndex,text) VALUES (1,0,0,'retained')")
    for start in range(version, 4):
        for sql in steps[start]:
            db.execute(sql)
    assert snapshot(db, names) == expected, version
    assert db.execute("PRAGMA foreign_key_check").fetchall() == []
    assert db.execute("SELECT content,sourcePage,sourceParagraphIndex FROM rag_chunks").fetchall() == [("fixture", None, None)]
    if version >= 3:
        assert db.execute("SELECT text,sourcePage FROM rag_source_parts").fetchall() == [("retained", None)]
    if version >= 2:
        assert db.execute("SELECT content,hasImageAttachment FROM chat_messages ORDER BY id").fetchall() == [
            ("retained", 0), ("\U0001f4ce clean", 0), ("\u00f0\u0178\u201c\u017d historical", 0)]
        next_id = 4
    else:
        db.execute("INSERT INTO chat_sessions VALUES (1,'new','local','test',0,0)")
        next_id = 1
    db.execute(
        "INSERT INTO chat_messages (id,sessionId,role,content,modeLabel,modelLabel,tokensPerSec,latencyMs,hasScreenContext,hasRagContext,createdAtMs) "
        "VALUES (?,1,'user','default','local','test',NULL,0,0,0,0)", (next_id,)
    )
    db.execute(
        "INSERT INTO chat_messages (id,sessionId,role,content,modeLabel,modelLabel,tokensPerSec,latencyMs,hasScreenContext,hasRagContext,createdAtMs,hasImageAttachment) "
        "VALUES (?,1,'user','image','local','test',NULL,0,0,0,0,1)", (next_id + 1,)
    )
    assert db.execute("SELECT content,hasImageAttachment FROM chat_messages WHERE id >= ? ORDER BY id", (next_id,)).fetchall() == [
        ("default", 0), ("image", 1)]
    db.execute("DELETE FROM chat_sessions WHERE id=1")
    assert db.execute("SELECT COUNT(*) FROM chat_messages").fetchone() == (0,)
    db.execute("DELETE FROM rag_documents WHERE id=1")
    assert db.execute("SELECT COUNT(*) FROM rag_chunks").fetchone() == (0,)
    assert db.execute("SELECT COUNT(*) FROM rag_source_parts").fetchone() == (0,)
    print(f"PASS {version} -> 4: schema parity, retained rows, foreign keys and cascade")
