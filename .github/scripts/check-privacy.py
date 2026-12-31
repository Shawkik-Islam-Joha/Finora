"""Check the packaged source policy separately from runtime permission tests."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path("app/src/main")
android = "{http://schemas.android.com/apk/res/android}"
app = ET.parse(root / "AndroidManifest.xml").getroot().find("application")
for key, value in {
    "allowBackup": "false",
    "fullBackupContent": "@xml/backup_rules",
    "dataExtractionRules": "@xml/data_extraction_rules",
}.items():
    if app.get(android + key) != value:
        raise SystemExit(f"Unexpected application {key}")

domains = {"root", "file", "database", "sharedpref", "external",
           "device_root", "device_file", "device_database", "device_sharedpref"}
legacy = ET.parse(root / "res/xml/backup_rules.xml").getroot()
modern = ET.parse(root / "res/xml/data_extraction_rules.xml").getroot()
for policy in (legacy, modern.find("cloud-backup"), modern.find("device-transfer")):
    if policy is None or policy.findall("include") or {
        node.get("domain") for node in policy.findall("exclude") if node.get("path") == "."
    } != domains:
        raise SystemExit("Incomplete automatic backup exclusions")

# A source guard complements the runtime marker checks on disposable emulators.
logging = re.compile(r"\b(?:Log|Timber|System\.(?:out|err))\.|\b(?:printStackTrace|println|print)\s*\(")
for path in (root / "java").rglob("*.kt"):
    if logging.search(path.read_text()):
        raise SystemExit(f"Review production logging in {path}")
print("Checked legacy, cloud and device-transfer exclusions and production logging calls")
