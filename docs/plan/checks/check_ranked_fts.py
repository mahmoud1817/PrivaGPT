"""SQLite FTS4 regression on schema and DAO SQL from production, not a mock."""
import json
import re
import sqlite3
import statistics

import time
from pathlib import Path

root = Path(__file__).resolve().parents[3]
dao = (root / "app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt").read_text()
rank = re.search(r'const val RAG_FTS_RANK = """(.*?)"""', dao, re.S)[1]
queries = re.findall(r'(SELECT rag_chunks\.\*, ranked\.lexicalRank FROM \(.*?ORDER BY ranked\.lexicalRank DESC, rag_chunks\.id ASC)', dao, re.S)
assert len(queries) == 2
queries = [x.replace('""" + RAG_FTS_RANK + """', rank) for x in queries]
schema_path = next((root / "app/schemas").glob("*/4.json"))
entities = json.loads(schema_path.read_text())["database"]["entities"]
old_where = """FROM rag_chunks JOIN rag_chunks_fts ON rag_chunks.id = rag_chunks_fts.rowid
WHERE rag_chunks_fts MATCH :ftsQuery AND rag_chunks.docId IN (:docIds)
ORDER BY rag_chunks.id ASC LIMIT :limit"""
values = dict(ftsQuery='"مدة*" OR "مده*" OR "الضمان*"', docIds=2, limit=32, phrase="مدة الضمان",
              term1="مدة", alt1="مده", term2="الضمان", alt2="")
values.update({f"{k}{i}": "" for k in ("term", "alt") for i in range(3, 7)})

def make_db(count, position, answer="مدة الضمان سبعة أشهر."):
    db = sqlite3.connect(":memory:")
    for table in ("rag_documents", "rag_chunks", "rag_chunks_fts"):
        spec = next(e for e in entities if e["tableName"] == table)
        db.execute(spec["createSql"].replace("${TABLE_NAME}", table))
        for index in spec.get("indices", []):
            db.execute(index["createSql"].replace("${TABLE_NAME}", table))
        for trigger in spec.get("contentSyncTriggers", []):
            db.execute(trigger.replace("${TABLE_NAME}", table))
    for did in (1, 2):
        db.execute("INSERT INTO rag_documents(id,title,sourceUri,charCount,chunkCount,createdAtMs) VALUES (?,?,?,0,0,0)",
                   (did, f"File {did}", f"fixture:{did}"))
    for did, size in [(1, 70), (2, count)]:
        for i in range(size):
            body = "مدة الضمان تسعة أشهر." if did == 1 else (
                answer if i == position else f"بند عام عن الضمان بلا تحديد. رقم {i}")
            db.execute("INSERT INTO rag_chunks(docId,chunkIndex,content,embeddingBytes,tokenCount,sourcePage,sourceParagraphIndex) VALUES (?,?,?,zeroblob(512),5,?,?)",
                       (did, i, body, i // 3 + 1, i))
    if db.execute("SELECT count(*) FROM rag_chunks_fts WHERE rag_chunks_fts MATCH ?", (values["ftsQuery"],)).fetchone()[0] == 0:
        db.execute("INSERT INTO rag_chunks_fts(rag_chunks_fts) VALUES ('rebuild')")
    db.row_factory = sqlite3.Row
    return db

for size, position in [(41, 0),(41,20),(41,40),(2049,2048)]:
    db = make_db(size, position)
    old = db.execute("SELECT rag_chunks.* " + old_where, values).fetchall()
    new = db.execute(queries[1], values).fetchall()
    assert len(new) == 32 and {row["docId"] for row in new} == {2}
    assert any(x["sourceParagraphIndex"] == position and x["sourcePage"] == position // 3 + 1 for x in new[:4])
    assert any(x["chunkIndex"] == position for x in old) == (position < 32)
    print(f"{size} chunks, answer {position+1}: baseline {'found' if position < 32 else 'excluded'}, ranked top 4 found with source")
    if size == 2049:
        old_sql = "SELECT rag_chunks.* " + old_where
        for tag, sql in (("baseline",old_sql),("ranked",queries[1])):
            times=[]
            for _ in range(30):
                t=time.perf_counter_ns()
                db.execute(sql, values).fetchall()
                times.append((time.perf_counter_ns()-t)/1e6)
            print(f"host SQL {tag} p50 {statistics.median(times):.3f} ms (30 runs, 32 materialized vectors per run)")
    db.close()

# Coverage-only: different order, no exact contiguous phrase, excluded older conflict.
db = make_db(101, 100, "سبعة أشهر هي مدة هذا الضمان.")
hit = db.execute(queries[1], values).fetchone()
assert hit["chunkIndex"] == 100 and hit["lexicalRank"] == 2
assert db.execute(queries[0], values).fetchone()["lexicalRank"] == 9
print("PASS relevance before LIMIT, non-phrase coverage, scoped conflicts, provenance and bounded SQL result")

# Definite article in the question must not keep a bare noun out of the SQL shortlist.
db.close()
db = make_db(101, 100, "مدة ضمان الجهاز سبعة أشهر.")
stem_values = dict(values, ftsQuery='"مدة*" OR "مده*" OR "الضمان*" OR "ضمان*"', alt2="ضمان")
bare = db.execute(queries[1], stem_values).fetchall()
assert bare[0]["chunkIndex"] == 100 and bare[0]["docId"] == 2
print("PASS Arabic article/bare-noun shortlist with 100 earlier-ID decoys")
db.close()

# Equal scores used to fill the entire SQL shortlist with identical passages.
pre_dedup = [q.replace("MIN(candidate.id)", "candidate.id")
             .replace("GROUP BY candidate.content COLLATE BINARY", "") for q in queries]
decoy = "مدة الضمان مذكورة في عقد منفصل."
answer = "مدة الضمان سبعة أشهر."
for size, position in ((41, 0), (41, 20), (41, 40), (2049, 2048)):
    db = make_db(size, position, answer)
    db.execute("UPDATE rag_chunks SET content=? WHERE docId=2 AND chunkIndex!=?", (decoy, position))
    old = db.execute(pre_dedup[1], values).fetchall()
    assert len(old) == 32 and {r["lexicalRank"] for r in old} == {9}
    assert any(r["content"] == answer for r in old) == (position < 32)
    result = db.execute(queries[1], values).fetchall()
    assert len(result) == 2 and {r["docId"] for r in result} == {2}
    evidence = next(r for r in result if r["content"] == answer)
    assert evidence["sourceParagraphIndex"] == position and evidence["sourcePage"] == position // 3 + 1
    assert sum(r["content"] == decoy for r in result) == 1
    assert {r["content"] for r in db.execute(queries[0], values)} == {
        "مدة الضمان تسعة أشهر.", decoy, answer
    }
    assert db.execute("SELECT COUNT(*) FROM rag_chunks WHERE docId=2").fetchone()[0] == size
    print(f"PASS equal-rank duplicates: {size} paragraphs, answer {position+1}, correct scope and original location")
    if size == 2049:
        for tag, sql in (("before", pre_dedup[1]), ("dedup", queries[1])):
            times = []
            for _ in range(30):
                t = time.perf_counter_ns()
                db.execute(sql, values).fetchall()
                times.append((time.perf_counter_ns()-t)/1e6)
            print(f"host duplicate fixture {tag} p50 {statistics.median(times):.3f} ms")
    db.close()

# Same content in two documents: grouping chooses an actual row inside the current scope.
db = make_db(41, 40, answer)
db.execute("UPDATE rag_chunks SET content=? WHERE docId=1 AND chunkIndex=7", (answer,))
all_hits = db.execute(queries[0], values).fetchall()
assert [(r["docId"], r["sourceParagraphIndex"]) for r in all_hits if r["content"] == answer] == [(1, 7)]
scoped_hits = db.execute(queries[1], values).fetchall()
assert [(r["docId"], r["sourceParagraphIndex"]) for r in scoped_hits if r["content"] == answer] == [(2, 40)]
print("PASS identical content in two files keeps an actual citation and switches it after narrowing scope")
db.close()

# Legacy FTS rows need no rebuild: first-digit prefix covers mixed scripts;
# parameterized GLOB counts a whole code, without dropping its leading zeroes.
db = make_db(43, 40, "التذكرة ٠0۷ مؤكدة.")
for i in range(40):
    db.execute("UPDATE rag_chunks SET content=? WHERE docId=2 AND chunkIndex=?",
               (f"التذكرة مرفقة للصف رقم {i+100}", i))
db.execute("UPDATE rag_chunks SET content='التذكرة ٧ ملغاة.' WHERE docId=2 AND chunkIndex=41")
db.execute("UPDATE rag_chunks SET content='التذكرة ٠٠٧٠ غير مؤكدة.' WHERE docId=2 AND chunkIndex=42")
db.execute("UPDATE rag_chunks SET content='التذكرة 007 ملغاة.' WHERE docId=1 AND chunkIndex=0")
boundary = "[^0-9٠-٩۰-۹]"
args = dict(values, ftsQuery='"التذكرة*" OR "0*" OR "٠*" OR "۰*"', phrase="",
            term1="التذكرة", alt1="", term2="007",
            alt2="*" + boundary + "[0٠۰][0٠۰][7٧۷]" + boundary + "*")
hits = db.execute(queries[1], args).fetchall()
assert hits[0]["content"] == "التذكرة ٠0۷ مؤكدة." and hits[0]["lexicalRank"] == 9
assert {r["docId"] for r in hits} == {2}
assert all(r["lexicalRank"] < 8 for r in hits[1:])
args.update(ftsQuery='"التذكرة*" OR "7*" OR "٧*" OR "۷*"', term2="٧",
            alt2="*" + boundary + "[7٧۷]" + boundary + "*")
hits = db.execute(queries[1], args).fetchall()
assert hits[0]["content"] == "التذكرة ٧ ملغاة." and hits[0]["lexicalRank"] == 9
print("PASS legacy FTS4 mixed-script codes, meaningful zeroes, nearby ids and scoped exclusions")
db.close()
