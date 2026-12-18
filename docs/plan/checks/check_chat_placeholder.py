"""Host regression for the exact conditional-delete SQL in the production Room DAO."""
import re
import sqlite3
from pathlib import Path

root = Path(__file__).resolve().parents[3]
dao = root / "app/src/main/java/com/privagpt/mobile/data/db/PrivaDao.kt"
query = re.search(
    r'@Query\(\s*"""([^"]*)"""\s*\)\s*suspend fun deleteEmptyAssistantPlaceholder',
    dao.read_text(), flags=re.S,
).group(1).strip()
with sqlite3.connect(":memory:") as db:
    db.execute("CREATE TABLE chat_messages (id INTEGER PRIMARY KEY, sessionId INTEGER NOT NULL, "
               "role TEXT NOT NULL, content TEXT NOT NULL)")
    original = [
        (1, 1, 'assistant', ''), (2, 1, 'assistant', ' \t\r\n\xa0 '),
        (3, 1, 'user', ''), (4, 1, 'assistant', 'Useful partial reply'),
        (5, 2, 'assistant', ''), (6, 1, 'assistant', 'Privacy setting changed'),
    ]
    db.executemany("INSERT INTO chat_messages VALUES (?,?,?,?)", original)
    for session, message, expected in [(1, 1, 1), (1, 2, 1), (1, 3, 0), (1, 4, 0),
                                       (1, 5, 0), (1, 6, 0), (1, 1, 0), (1, 999, 0)]:
        assert db.execute(query, {'sessionId': session, 'messageId': message}).rowcount == expected
    assert db.execute("SELECT * FROM chat_messages ORDER BY id").fetchall() == original[2:]
print("PASS conditional assistant-placeholder cleanup: 8 DAO SQL cases, existing replies/users retained")
