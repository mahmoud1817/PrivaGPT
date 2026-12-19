"""Host SQLite regression against committed Room JSON and actual Kotlin migration SQL."""
import json
import re
import sqlite3
from pathlib import Path

root = Path(__file__).resolve().parents[3]
schemas = root / "app/schemas/com.privagpt.mobile.data.db.PrivaDatabase"
kotlin = (root / "app/src/main/java/com/privagpt/mobile/data/db/PrivaDatabase.kt").read_text(encoding="utf-8")
steps = {}
for version in (1, 2, 3, 4, 5):
    body = kotlin.split(f"val MIGRATION_{version}_{version + 1}:", 1)[1].split("\n        }", 1)[0]
    steps[version] = [
        long or short
        for long, short in re.findall(r'db\.execSQL\(\s*(?:"""(.*?)"""|"([^"]*)")', body, re.S)
    ]
    assert steps[version], version


def schema(db, version):
    items = json.loads((schemas / f"{version}.json").read_text(encoding="utf-8"))["database"]["entities"]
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


def fts_and_triggers(db):
    fts_sql = db.execute(
        "SELECT sql FROM sqlite_master WHERE type='table' AND name='rag_chunks_fts'"
    ).fetchone()
    triggers = db.execute(
        "SELECT name, sql FROM sqlite_master WHERE type='trigger' ORDER BY name"
    ).fetchall()
    return fts_sql, triggers


reference = sqlite3.connect(":memory:")
names = schema(reference, 6)
expected = snapshot(reference, names)
expected_fts_and_triggers = fts_and_triggers(reference)

VOCALIZED_ARABIC = "مُدَّةُ الضَّمَانِ سَبْعَةُ أَشْهُرٍ."

for version in (1, 2, 3, 4, 5):
    db = sqlite3.connect(":memory:")
    db.execute("PRAGMA foreign_keys=ON")
    schema(db, version)
    db.execute("INSERT INTO rag_documents VALUES (1,'fixture','fixture',40,2,0)")
    db.execute(
        "INSERT INTO rag_chunks (id,docId,chunkIndex,content,embeddingBytes,tokenCount) "
        "VALUES (1,1,0,'fixture',X'',1)"
    )
    db.execute(
        "INSERT INTO rag_chunks (id,docId,chunkIndex,content,embeddingBytes,tokenCount) "
        "VALUES (2,1,1,?,X'',4)",
        (VOCALIZED_ARABIC,),
    )
    if version >= 2:
        db.execute("INSERT INTO chat_sessions VALUES (1,'fixture','local','test',0,0)")
        for idx, text in enumerate(("retained", "\U0001f4ce clean", "\u00f0\u0178\u201c\u017d historical"), 1):
            db.execute(
                "INSERT INTO chat_messages "
                "(id,sessionId,role,content,modeLabel,modelLabel,tokensPerSec,latencyMs,hasScreenContext,hasRagContext,createdAtMs) "
                "VALUES (?,1,'user',?,'local','test',NULL,0,0,0,0)",
                (idx, text),
            )
    if version >= 3:
        db.execute("INSERT INTO rag_source_parts (docId,paragraphIndex,partIndex,text) VALUES (1,0,0,'retained')")
    for start in range(version, 6):
        for sql in steps[start]:
            db.execute(sql)
    assert snapshot(db, names) == expected, version
    assert fts_and_triggers(db) == expected_fts_and_triggers, version
    assert db.execute("PRAGMA foreign_key_check").fetchall() == []
    rows = db.execute(
        "SELECT id,content,sourcePage,sourceParagraphIndex,searchContent FROM rag_chunks ORDER BY id"
    ).fetchall()
    assert rows[0][:4] == (1, "fixture", None, None), rows
    assert rows[1][:4] == (2, VOCALIZED_ARABIC, None, None), rows
    assert "مده" in rows[1][4] and "الضمان" in rows[1][4] and "اشهر" in rows[1][4], rows[1][4]
    fts_hits = db.execute(
        "SELECT rowid FROM rag_chunks_fts WHERE rag_chunks_fts MATCH '\"مده*\" \"الضمان*\"'"
    ).fetchall()
    assert fts_hits == [(2,)], (version, fts_hits)
    if version >= 3:
        assert db.execute("SELECT text,sourcePage FROM rag_source_parts").fetchall() == [("retained", None)]
    if version >= 2:
        assert db.execute(
            "SELECT content,hasImageAttachment,documentAttachmentName FROM chat_messages ORDER BY id"
        ).fetchall() == [
            ("retained", 0, None),
            ("\U0001f4ce clean", 0, None),
            ("\u00f0\u0178\u201c\u017d historical", 0, None),
        ]
        next_id = 4
    else:
        db.execute("INSERT INTO chat_sessions VALUES (1,'new','local','test',0,0)")
        next_id = 1
    db.execute(
        "INSERT INTO chat_messages (id,sessionId,role,content,modeLabel,modelLabel,tokensPerSec,latencyMs,hasScreenContext,hasRagContext,createdAtMs) "
        "VALUES (?,1,'user','default','local','test',NULL,0,0,0,0)", (next_id,)
    )
    db.execute(
        "INSERT INTO chat_messages (id,sessionId,role,content,modeLabel,modelLabel,tokensPerSec,latencyMs,hasScreenContext,hasRagContext,createdAtMs,hasImageAttachment,documentAttachmentName) "
        "VALUES (?,1,'user','image','local','test',NULL,0,0,0,0,1,'doc.pdf')", (next_id + 1,)
    )
    assert db.execute(
        "SELECT content,hasImageAttachment,documentAttachmentName FROM chat_messages WHERE id >= ? ORDER BY id",
        (next_id,),
    ).fetchall() == [("default", 0, None), ("image", 1, "doc.pdf")]
    db.execute("DELETE FROM chat_sessions WHERE id=1")
    assert db.execute("SELECT COUNT(*) FROM chat_messages").fetchone() == (0,)
    db.execute("DELETE FROM rag_documents WHERE id=1")
    assert db.execute("SELECT COUNT(*) FROM rag_chunks").fetchone() == (0,)
    assert db.execute("SELECT COUNT(*) FROM rag_source_parts").fetchone() == (0,)
    print(f"PASS {version} -> 6: schema parity, vocalized Arabic FTS4 rebuild, retained rows, foreign keys and cascade")
