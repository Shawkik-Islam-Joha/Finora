#!/usr/bin/env bash
# CI-only synthetic fixture on the disposable emulator, after upgrade.sh cleanup.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$(adb -e shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
package=com.shawkikjoha.finora
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
adb -e install -t app/build/outputs/apk/debug/app-debug.apk
adb -e install -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -e shell am instrument -w -e keepFixture yes -e class "$package.BackupTest#encryptedLedger" \
    "$package.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r' | tee "$tmp/result"
grep -Fxq 'OK (1 test)' "$tmp/result"
adb -e exec-out run-as "$package" cat cache/backup-test/example.zip > "$tmp/backup.zip"
adb -e shell am instrument -w -e keepFixture yes -e class "$package.CsvExportTest#selectedLedger" \
    "$package.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r' | tee "$tmp/csv-result"
grep -Fxq 'OK (1 test)' "$tmp/csv-result"
adb -e exec-out run-as "$package" cat cache/csv-test/result.csv > "$tmp/filtered.csv"
adb -e uninstall "$package.test"
adb -e uninstall "$package"
cd "$tmp"
reader="$(command -v 7z || command -v 7zz)"
if "$reader" t -pwrong backup.zip >/dev/null 2>&1; then exit 1; fi
"$reader" x -psynthetic-backup-test backup.zip >/dev/null
python3 - <<'PY'
import csv, hashlib, json, pathlib
manifest = json.loads(pathlib.Path('manifest.json').read_text())
for name, meta in manifest['files'].items():
    data = pathlib.Path(name).read_bytes()
    assert len(data) == meta['bytes'] and hashlib.sha256(data).hexdigest() == meta['sha256']
tx = json.loads(pathlib.Path('transactions.json').read_text())['transactions']
with open('transactions.csv', encoding='utf-8', newline='') as f:
    csv_rows = list(csv.DictReader(f))
assert len(tx) == len(csv_rows) == 2
assert {r['id']:r['amountMinor'] for r in tx} == {r['id']:int(r['amount_bdt'].replace('.','')) for r in csv_rows}
print("Independent AES ZIP, entry hashes and CSV reconciliation passed")
from decimal import Decimal
with open('filtered.csv', encoding='utf-8', newline='') as f:
    records = list(csv.DictReader(f, strict=True))
rows = {r['id']:r for r in records}
assert len(rows) == len(records) == 10004
assert records[0]['id'] == 'incoming' and records[-1]['id'] == 'salary'
assert rows['incoming']['destination'] == 'সঞ্চয়' and rows['outgoing']['destination'] == 'Cash'
assert rows['loan']['linked'] == 'true' and rows['loan']['role'] == 'PRINCIPAL'
assert rows['tea-0']['category'] == 'Food, tea' and rows['tea-0']['note'] == 'চা, "দুধ"\nline'
assert all(rows[k]['note'].startswith("'") for k in ('loan', 'tea-1', 'tea-2', 'tea-3', 'tea-4'))
assert sum(Decimal(r['amount_bdt']) for r in records if r['kind']=='EXPENSE') == Decimal('12500.00')
assert sum(Decimal(r['amount_bdt']) for r in records if r['kind']=='INCOME') == Decimal('987.65')
assert sum(r['kind']=='TRANSFER' for r in records) == 2
print("Filtered CSV passed 10004-row reconciliation, transfer, Unicode, quoting and formula checks")
PY
