"""Exercise Room migration SQL on SQLite against the generated v16 schema (not device SQLCipher)."""
import json
import re
import sqlite3
from pathlib import Path
schemas = Path("app/schemas/fi.vladi.mynest.data.NestDatabase")
def database(v):
    db = sqlite3.connect(":memory:")
    db.execute("PRAGMA foreign_keys=ON")
    for e in json.loads((schemas/f"{v}.json").read_text())["database"]["entities"]:
        db.execute(e["createSql"].replace("${TABLE_NAME}", e["tableName"]))
        for idx in e.get("indices", []):
            db.execute(idx["createSql"].replace("${TABLE_NAME}", e["tableName"]))
    return db
migrated=database(1)
migrated.execute("INSERT INTO households VALUES ('default','Preserve me')")
code=Path("app/src/main/java/fi/vladi/mynest/data/NestDatabase.kt").read_text()
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code):
    migrated.execute(sql)
fresh=database(16)
tables=[r[0] for r in fresh.execute("SELECT name FROM sqlite_master WHERE type='table'")]
for table in tables:
    for pragma in ("table_info","foreign_key_list","index_list"):
        a=migrated.execute(f"PRAGMA {pragma}({table})").fetchall()
        b=fresh.execute(f"PRAGMA {pragma}({table})").fetchall()
        assert sorted(a)==sorted(b),(table,pragma,a,b)
assert migrated.execute("SELECT displayName FROM households").fetchone()==("Preserve me",)
migrated.execute("INSERT INTO assets VALUES ('a','Asset','','','','','', '',NULL,'EUR','','')")
migrated.execute("INSERT INTO assets VALUES ('b','Asset 2','','','','','', '',NULL,'EUR','','')")
migrated.execute("INSERT INTO documents VALUES ('d','Document','image/jpeg','hash',1,'photo','','','')")
migrated.execute("INSERT INTO document_chunks VALUES ('d',0,X'01')")
migrated.execute("INSERT INTO asset_documents VALUES ('a','d')")
migrated.execute("INSERT INTO asset_documents VALUES ('b','d')")
migrated.execute("INSERT INTO warranties VALUES ('w','a',12,'2027-01-01',30,'')")
migrated.execute("DELETE FROM assets WHERE id='a'")
assert migrated.execute("SELECT count(*) FROM documents").fetchone()==(1,)
assert migrated.execute("SELECT count(*) FROM asset_documents").fetchone()==(1,)
assert migrated.execute("SELECT count(*) FROM warranties").fetchone()==(0,)
migrated.execute("DELETE FROM documents WHERE id='d'")
assert migrated.execute("SELECT count(*) FROM document_chunks").fetchone()==(0,)
assert migrated.execute("SELECT count(*) FROM asset_documents").fetchone()==(0,)
assert migrated.execute("PRAGMA foreign_key_check").fetchall()==[]
print("Migration 1->12, preserved household and shared-document deletion semantics verified")

# Verify the direct upgrade of an existing populated v2 installation, too.
v2=database(2)
v2.execute("INSERT INTO households VALUES ('default','Existing household')")
v2.execute("INSERT INTO assets VALUES ('a','Existing asset','','','','','', '',NULL,'EUR','','')")
v2.execute("INSERT INTO warranties VALUES ('w','a',12,'2027-01-01',30,'')")
v2.execute("INSERT INTO documents VALUES ('d','Existing PDF','application/pdf','hash',1,'insurance','','2027-01-01','')")
v2.execute("INSERT INTO asset_documents VALUES ('a','d')")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_2_3")[1].split("val MIGRATION_3_4")[0]):
    v2.execute(sql)
assert v2.execute("SELECT title FROM assets").fetchone()==("Existing asset",)
assert v2.execute("SELECT title FROM documents").fetchone()==("Existing PDF",)
assert v2.execute("SELECT count(*) FROM warranties").fetchone()==(1,)
assert v2.execute("SELECT count(*) FROM asset_documents").fetchone()==(1,)
v2.execute("INSERT INTO calendar_events VALUES ('e','Appointment','2026-12-10','09:00','assets','a','monthly','0,60','')")
assert v2.execute("SELECT reminders FROM calendar_events").fetchone()==("0,60",)
assert not v2.execute("PRAGMA foreign_key_check").fetchall()
print("Direct migration 2->3 preserves assets, documents, warranty and links; calendar inserts verified")

v3=database(3)
v3.execute("INSERT INTO documents VALUES ('d','Receipt','image/jpeg','hash',1,'receipt','','','')")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_3_4")[1].split("val MIGRATION_4_5")[0]):
    v3.execute(sql)
v3.execute("INSERT INTO receipts VALUES ('d','Store','2026-12-10','EUR',350)")
v3.execute("INSERT INTO receipt_lines VALUES ('d',0,'Milk','2',175,350)")
assert v3.execute("SELECT totalMinor FROM receipts").fetchone()==(350,)
v3.execute("DELETE FROM documents WHERE id='d'")
assert v3.execute("SELECT count(*) FROM receipts").fetchone()==(0,)
assert v3.execute("SELECT count(*) FROM receipt_lines").fetchone()==(0,)
print("Migration 3->4 and receipt/document deletion semantics verified")

v4=database(4)
v4.execute("INSERT INTO documents VALUES ('d','Receipt','image/jpeg','hash',1,'receipt','','','')")
v4.execute("INSERT INTO receipts VALUES ('d','Store','2026-12-10','EUR',350)")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_4_5")[1].split("val MIGRATION_5_6")[0]):
    v4.execute(sql)
v4.execute("INSERT INTO vehicles VALUES ('v','Car','car','','',NULL,'','','')")
v4.execute("INSERT INTO vehicle_logs VALUES ('l','v','fuel','2026-12-10',100,'Fuel','','10',1,350,'EUR','d')")
v4.execute("INSERT INTO vehicle_plans VALUES ('p','v','oil','Oil','2027-01-01',1000,12,10000,7,'')")
v4.execute("INSERT INTO vehicle_documents VALUES ('v','d')")
v4.execute("DELETE FROM vehicles WHERE id='v'")
assert v4.execute("SELECT count(*) FROM vehicle_logs").fetchone()==(0,)
assert v4.execute("SELECT count(*) FROM vehicle_plans").fetchone()==(0,)
assert v4.execute("SELECT count(*) FROM receipts").fetchone()==(1,)
assert v4.execute("SELECT count(*) FROM documents").fetchone()==(1,)
assert not v4.execute("PRAGMA foreign_key_check").fetchall()
print("Migration 4->5 preserves shared receipts and documents after vehicle deletion")

v5=database(5)
v5.execute("INSERT INTO households VALUES ('default','Existing home')")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_5_6")[1].split("val MIGRATION_6_7")[0]):
    v5.execute(sql)
v5.execute("INSERT INTO stock_products VALUES ('p','Milk','food','fridge','L','1','123')")
v5.execute("INSERT INTO stock_batches VALUES ('b','p','2026-12-10','2026-12-20','2',3)")
v5.execute("INSERT INTO stock_movements VALUES ('m','p','b','2026-12-10','2')")
assert v5.execute("SELECT displayName FROM households").fetchone()==("Existing home",)
v5.execute("DELETE FROM stock_products WHERE id='p'")
assert v5.execute("SELECT count(*) FROM stock_batches").fetchone()==(0,)
assert v5.execute("SELECT count(*) FROM stock_movements").fetchone()==(0,)
print("Migration 5->6 and stock foreign keys verified")

v6=database(6)
v6.execute("INSERT INTO stock_products VALUES ('p','Milk','food','fridge','L','1','123')")
v6.execute("INSERT INTO stock_batches VALUES ('b','p','2026-12-10','2026-12-20','2',3)")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_6_7")[1].split("val MIGRATION_7_8")[0]):
    v6.execute(sql)
v6.execute("INSERT INTO shopping_items VALUES ('s','Milk','1','L','p',0)")
v6.execute("INSERT INTO stock_receipt_imports VALUES ('d:0','d',0,'b','hash')")
assert v6.execute("SELECT quantity FROM stock_batches").fetchone()==("2",)
try:
    v6.execute("INSERT INTO stock_receipt_imports VALUES ('d:0','d',0,'b2','hash')")
    raise AssertionError("Replay accepted")
except sqlite3.IntegrityError:
    pass
v6.execute("DELETE FROM stock_products WHERE id='p'")
assert v6.execute("SELECT productId FROM shopping_items").fetchone()==(None,)
assert v6.execute("SELECT count(*) FROM stock_receipt_imports").fetchone()==(1,)
assert not v6.execute("PRAGMA foreign_key_check").fetchall()
print("Migration 6->7, linked shopping preservation and receipt replay constraint verified")

v7=database(7)
v7.execute("INSERT INTO documents VALUES ('d','Receipt','image/jpeg','hash',1,'receipt','','','')")
v7.execute("INSERT INTO stock_products VALUES ('p','Filter','','','pc','0',NULL)")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_7_8")[1].split("val MIGRATION_8_9")[0]):
    v7.execute(sql)
v7.execute("INSERT INTO care_plans VALUES ('c','Filter','','',NULL,'2027-01-01',NULL,6,7,'',1)")
v7.execute("INSERT INTO care_materials VALUES ('c','p','1')")
v7.execute("INSERT INTO care_logs VALUES ('l','c','Filter',NULL,'2026-12-10','',500,'EUR','d','Filter')")
v7.execute("DELETE FROM care_plans WHERE id='c'")
assert v7.execute("SELECT planId FROM care_logs").fetchone()==(None,)
assert v7.execute("SELECT count(*) FROM care_materials").fetchone()==(0,)
assert v7.execute("SELECT count(*) FROM documents").fetchone()==(1,)
assert not v7.execute("PRAGMA foreign_key_check").fetchall()
print("Migration 7->8 preserves completed care history and original documents")

v8=database(8)
v8.execute("INSERT INTO shopping_items VALUES ('s','Milk','2','L',NULL,0)")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_8_9")[1].split("val MIGRATION_9_10")[0]):
    v8.execute(sql)
assert v8.execute("SELECT title,quantity,listName FROM shopping_items").fetchone()==("Milk","2","")
v8.execute("UPDATE shopping_items SET listName='Weekend' WHERE id='s'")
assert v8.execute("SELECT listName FROM shopping_items").fetchone()==("Weekend",)
print("Migration 8->9 preserves existing shopping entries and named groups")

v9=database(9)
v9.execute("INSERT INTO documents VALUES ('d','Receipt','image/jpeg','hash',1,'receipt','','','')")
v9.execute("INSERT INTO shopping_items VALUES ('s','Milk','2','L',NULL,0,'Weekend')")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_9_10")[1].split("val MIGRATION_10_11")[0]):
    v9.execute(sql)
v9.execute("INSERT INTO manual_expenses VALUES ('m','Cost','2026-12-10','EUR',100,'personal','','d','','')")
v9.execute("INSERT INTO expense_labels VALUES ('asset:a','assets','d',0)")
v9.execute("INSERT INTO expense_budgets VALUES ('2026-12','EUR','',10000)")
assert v9.execute("SELECT listName FROM shopping_items").fetchone()==("Weekend",)
try:
    v9.execute("INSERT INTO manual_expenses VALUES ('m2','Cost','2026-12-10','EUR',100,'personal','','d','','')")
    raise AssertionError("Duplicate document expense accepted")
except sqlite3.IntegrityError:
    pass
v9.execute("DELETE FROM documents WHERE id='d'")
assert v9.execute("SELECT documentId,minor FROM manual_expenses").fetchone()==(None,100)
assert v9.execute("SELECT receiptId FROM expense_labels").fetchone()==(None,)
assert not v9.execute("PRAGMA foreign_key_check").fetchall()
print("Migration 9->10 preserves shopping, manual expense and receipt association deletion semantics")

v10=database(10)
v10.execute("INSERT INTO manual_expenses VALUES ('m','Cost','2026-12-10','EUR',100,'personal','',NULL,'','')")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_10_11")[1].split("val MIGRATION_11_12")[0]):
    v10.execute(sql)
v10.commit()
v10.execute("BEGIN")
v10.execute("DELETE FROM manual_expenses")
v10.execute("INSERT INTO restore_journal VALUES ('pending',X'0102')")
v10.rollback()
assert v10.execute("SELECT minor FROM manual_expenses").fetchone()==(100,)
assert v10.execute("SELECT count(*) FROM restore_journal").fetchone()==(0,)
print("Migration 10->11 and atomic restore journal rollback verified")

v11=database(11)
v11.execute("INSERT INTO manual_expenses VALUES ('m','Cost','2026-12-10','EUR',100,'personal','',NULL,'','')")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_11_12")[1].split("val MIGRATION_12_13")[0]):
    v11.execute(sql)
v11.execute("INSERT INTO incomes VALUES ('i','Salary','2026-12-10','EUR',500,'salary','')")
assert v11.execute("SELECT minor FROM manual_expenses").fetchone()==(100,)
assert v11.execute("SELECT minor FROM incomes").fetchone()==(500,)
print("Migration 11->12 preserves expenses and supports independent income")

v12=database(12)
v12.execute("INSERT INTO shopping_items VALUES ('s','Milk','2','L',NULL,0,'Weekend')")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_12_13")[1].split("val MIGRATION_13_14")[0]):
    v12.execute(sql)
v12.execute("INSERT INTO confirmed_purchases VALUES ('s','Milk','2026-12-10','2','L')")
v12.execute("DELETE FROM shopping_items WHERE id='s'")
assert v12.execute("SELECT title,quantity FROM confirmed_purchases").fetchone()==("Milk","2")
print("Migration 12->13 preserves shopping and independent purchase history")

v13=database(13)
v13.execute("INSERT INTO confirmed_purchases VALUES ('old','Milk','2026-12-10','2','L')")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_13_14")[1].split("val MIGRATION_14_15")[0]):
    v13.execute(sql)
v13.execute("INSERT INTO home_meters VALUES ('m','Water','m3','')")
v13.execute("INSERT INTO meter_readings VALUES ('r','m','2026-12-10','100')")
v13.execute("DELETE FROM home_meters WHERE id='m'")
assert v13.execute("SELECT count(*) FROM meter_readings").fetchone()==(0,)
assert v13.execute("SELECT title FROM confirmed_purchases").fetchone()==("Milk",)
assert not v13.execute("PRAGMA foreign_key_check").fetchall()
print("Migration 13->14 preserves purchase history and meter cascade integrity")

for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_14_15")[1].split("val MIGRATION_15_16")[0]):
    v13.execute(sql)
v13.execute("INSERT INTO medicines VALUES ('m','Medicine','2','2027-01-01',30,'','', '2026-12-11','','08:00','',1)")
assert v13.execute("SELECT title FROM medicines").fetchone()==("Medicine",)
assert v13.execute("SELECT title FROM confirmed_purchases").fetchone()==("Milk",)
assert not v13.execute("PRAGMA foreign_key_check").fetchall()
print("Migration 14->15 preserves existing records and adds medicine cabinet")

# Direct upgrade from the previous release, preserving assets and all links.
v15=database(15)
v15.execute("INSERT INTO assets VALUES ('a','Sofa','Furniture','','','','','',NULL,'EUR','','')")
v15.execute("INSERT INTO warranties VALUES ('w','a',12,'2027-01-01',30,'')")
for sql in re.findall(r'db\.execSQL\("([^"]+)"\)',code.split("val MIGRATION_15_16")[1]):
    v15.execute(sql)
v15.execute("INSERT INTO asset_categories VALUES ('Furniture')")
v15.execute("INSERT INTO asset_categories VALUES ('Tools')")
v15.execute("UPDATE assets SET category='Living room' WHERE category='Furniture'")
v15.execute("DELETE FROM asset_categories WHERE name='Furniture'")
assert v15.execute("SELECT title,category FROM assets").fetchone()==("Sofa","Living room")
v15.execute("UPDATE assets SET category='' WHERE category='Living room'")
assert v15.execute("SELECT title,category FROM assets").fetchone()==("Sofa","")
assert v15.execute("SELECT count(*) FROM warranties").fetchone()==(1,)
assert not v15.execute("PRAGMA foreign_key_check").fetchall()
print("Migration 15->16 preserves assets and warranties; category changes do not delete assets")
