"""Audit compiled resources and the SQLCipher AAR without assembling any APK."""
from pathlib import Path
import json
import struct
import zipfile
import xml.etree.ElementTree as ET

app = Path("app")
ns = "{http://schemas.android.com/apk/res/android}"
manifests = sorted((app / "build/intermediates").glob("merged_manifest*/debug/**/AndroidManifest.xml"))
assert manifests, "Merged app manifest missing"
for p in manifests:
    root = ET.parse(p).getroot()
    assert root.find("application").get(ns+"allowBackup") == "false", p
    permissions = {e.get(ns+"name") for e in root if e.tag.startswith("uses-permission")}
    assert {"android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "com.android.vending.BILLING"} <= permissions, (p, permissions)
    assert not permissions.intersection({"com.google.android.gms.permission.AD_ID","android.permission.ACCESS_ADSERVICES_AD_ID","android.permission.FOREGROUND_SERVICE"})
print("Merged app manifest: network for billing and ads; AD_ID removed; backup disabled")
schema = app / "schemas/fi.vladi.mynest.data.NestDatabase/16.json"
db = json.loads(schema.read_text(encoding="utf-8"))["database"]
assert db["version"] == 16 and db["identityHash"]
assert {e["tableName"] for e in db["entities"]} == {"households", "assets", "warranties", "documents", "document_chunks", "asset_documents", "calendar_events", "receipts", "receipt_lines", "vehicles", "vehicle_logs", "vehicle_plans", "vehicle_documents", "stock_products", "stock_batches", "stock_movements", "shopping_items", "stock_receipt_imports", "care_plans", "care_materials", "care_logs", "manual_expenses", "expense_labels", "expense_budgets", "restore_journal", "incomes", "confirmed_purchases", "shopping_preferences", "home_meters", "meter_readings", "home_payments", "pets", "pet_records", "medicines", "medicine_photos", "asset_categories"}
import re
backup_code = (app/"src/main/java/fi/vladi/mynest/security/BackupStore.kt").read_text()
snapshot_tables = re.findall(r'"([a-z_]+)"',backup_code.split("val backupTables=listOf(")[1].split(")")[0])
assert len(snapshot_tables)==len(set(snapshot_tables))
assert set(snapshot_tables)=={e["tableName"] for e in db["entities"]}-{"restore_journal"}
positions={name:i for i,name in enumerate(snapshot_tables)}
for e in db["entities"]:
    for fk in e.get("foreignKeys",[]):
        assert positions[fk["table"]] < positions[e["tableName"]],(e["tableName"],fk)
assert "BACKUP_SCHEMA=16" in backup_code
print("Backup covers every user table, foreign-key order verified")
print("Room schema exported:", schema)
print("MYNEST_SCHEMA=" + json.dumps(json.loads(schema.read_text(encoding="utf-8")), ensure_ascii=False))
reports = sorted((app / "build/test-results/testDebugUnitTest").glob("TEST-*.xml"))
assert reports, "No JVM test reports"
suites = [ET.parse(p).getroot() for p in reports]
tests = sum(int(s.get("tests", 0)) for s in suites)
failures = sum(int(s.get("failures", 0)) + int(s.get("errors", 0)) for s in suites)
skipped = sum(int(s.get("skipped", 0)) for s in suites)
assert tests >= 6 and failures == 0 and skipped == 0, (tests, failures, skipped)
print(f"JVM tests: {tests} passed, {failures} failed, {skipped} skipped")
aar_dir = Path.home() / ".gradle/caches/modules-2/files-2.1/net.zetetic/sqlcipher-android/4.21.0"
aars = sorted(aar_dir.rglob("*.aar"))
assert aars, "SQLCipher AAR not found"
with zipfile.ZipFile(aars[0]) as z:
    libs = [n for n in z.namelist() if n.startswith("jni/arm64-v8a/") and n.endswith(".so")]
    assert any(n.endswith("/libsqlcipher.so") for n in libs), libs
    for name in libs:
        raw = z.read(name)
        assert raw[:6] == b"\x7fELF\x02\x01", name
        phoff = struct.unpack_from("<Q", raw, 32)[0]
        entsize, count = struct.unpack_from("<HH", raw, 54)
        aligns = []
        for i in range(count):
            at = phoff + entsize * i
            kind, flags, offset, vaddr, _, _, _, align = struct.unpack_from("<IIQQQQQQ", raw, at)
            if kind == 1:
                assert align >= 16384 and offset % 16384 == vaddr % 16384, (name, align)
                aligns.append(align)
        assert aligns, name
        print(f"ARM64 ELF {name}: PT_LOAD alignment {min(aligns)} bytes")
models = app / "build/generated/ocr-assets"
model_meta = json.loads((models/"ocr-models.json").read_text())
assert len(model_meta["sha256"]) == 25
assert set(model_meta["size"]) == set(model_meta["sha256"])
assert {p.stem for p in (models/"tessdata").glob("*.traineddata")} == set(model_meta["bundled"]) == {"rus","eng","deu","fra"}
assert all(10000 < n <= 20*1024*1024 for n in model_meta["size"].values())
print("OCR assets: four bundled, 21 optional; all 25 pinned hashes and sizes")
assert not list((app / "build/outputs").rglob("*.apk"))
assert not list((app / "build/outputs").rglob("*.aab"))
print("No APK or AAB produced")
