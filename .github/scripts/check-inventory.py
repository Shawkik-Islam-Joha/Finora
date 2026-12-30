"""Fail when the schema or preference declarations outgrow the M6 inventory."""
import json
import re
from pathlib import Path

root = Path(__file__).resolve().parents[2]
source = root / "app/src/main/java/com/shawkikjoha/finora"
schema = root / "app/schemas/com.shawkikjoha.finora.data.local.database.FinoraDatabase/10.json"
doc = (root / "docs/M6-DATA.md").read_text(encoding="utf-8")
tables, prefs = doc.split("## Preferences inventory")
expected = {e["tableName"]: ", ".join(e["primaryKey"]["columnNames"])
            for e in json.loads(schema.read_text())["database"]["entities"]}
recorded = dict(re.findall(r"^\| ([a-z_]+) \| ([^|]+) \|", tables, re.M))
if expected != recorded:
    raise SystemExit("Room inventory mismatch: " + str(expected.items() ^ recorded.items()))

keys = set()
stores = set()
for path in source.rglob("*.kt"):
    code = path.read_text(encoding="utf-8")
    stores.update(re.findall(r'preferencesDataStore\(\s*name\s*=\s*"([^"]+)"', code))
    keys.update(re.findall(r'(\w+)PreferencesKey\(\s*"([^"]+)"\s*\)', code))
listed = re.findall(r"^\| ([a-z_]+) \| ([^|]+) \| ([^|]+) \|", prefs, re.M)
documented = {(kind.lower().replace(" ", ""), key) for store, key, kind in listed}
actual = {(kind.lower(), key) for kind, key in keys}
store_diff = stores ^ {store for store, key, kind in listed}
if actual != documented or store_diff:
    raise SystemExit(f"Preference inventory mismatch: stores={store_diff}, keys={actual ^ documented}")
print(f"Inventory matches {len(expected)} tables and {len(actual)} preference declarations.")
