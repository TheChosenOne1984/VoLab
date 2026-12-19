"""Checks the Play Store limits of docs/store/listing.*.md: name 30, short description 80, full description 4000."""
import pathlib
import re
import sys

LIMITS = {"App-Name": 30, "App name": 30, "Kurzbeschreibung": 80, "Short": 80, "Vollständige": 4000, "Full": 4000}
ok = True
for path in sorted(pathlib.Path(__file__).parent.glob("listing.*.md")):
    sections = re.split(r"^## ", path.read_text(encoding="utf-8"), flags=re.M)[1:]
    for sec in sections:
        title, _, body = sec.partition("\n")
        limit = next((v for k, v in LIMITS.items() if title.startswith(k)), None)
        if limit is None:
            continue
        text = body.strip()
        status = "ok" if len(text) <= limit else "ZU LANG"
        ok &= len(text) <= limit
        print(f"{path.name}: {title.split(' (')[0]}: {len(text)}/{limit} {status}")
sys.exit(0 if ok else 1)
