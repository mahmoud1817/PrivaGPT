"""Strict UTF-8 and common raw mojibake guard for Android source and JVM fixtures."""
import re
from pathlib import Path

root = Path(__file__).resolve().parents[3]
suffixes = {".kt", ".java", ".txt", ".json", ".xml", ".md", ".properties", ".csv"}
suspicious = re.compile(
    r"[\x80-\x9f\ufffd]|(?:[\u00c3\u00c2\u00d8\u00d9\u00d0\u00d1]"
    r"[\x80-\xbf\u0152\u0160\u0178\u2010-\u2027\u20ac\u2122])"
    r"|(?:\u00e2[\x80-\x9f\u20ac])|(?:\u00f0[\x80-\x9f\u0178])|(?:\u00ef\u00bb\u00bf)"
)
counts = {}
issues = []
for path in ("app/src/main/java", "app/src/test"):
    files = sorted(p for p in (root / path).rglob("*") if p.is_file() and p.suffix in suffixes)
    counts[path] = len(files)
    for file in files:
        try:
            content = file.read_bytes().decode("utf-8", errors="strict")
        except UnicodeDecodeError as error:
            issues.append(f"{file.relative_to(root)}: invalid UTF-8 at byte {error.start}")
            continue
        if content.startswith("\ufeff"):
            issues.append(f"{file.relative_to(root)}: unexpected BOM")
        for i, line in enumerate(content.split("\n"), 1):
            if suspicious.search(line):
                issues.append(f"{file.relative_to(root)}:{i}: common raw mojibake/control marker")
assert all(counts.values()), counts
if issues:
    raise SystemExit("\n".join(issues))
print("PASS strict UTF-8/no common raw mojibake:", counts)
