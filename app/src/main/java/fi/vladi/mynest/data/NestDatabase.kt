package fi.vladi.mynest.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import fi.vladi.mynest.security.DatabaseKey
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Entity(tableName = "households")
data class Household(@PrimaryKey val id: String = "default", val displayName: String = "")
@Dao
interface HouseholdDao {
    @Query("SELECT * FROM households WHERE id = 'default'") fun observe(): Flow<Household?>
    @Upsert suspend fun save(value: Household)
}
@Entity(tableName="restore_journal")
data class RestoreJournal(@PrimaryKey val id:String="pending",val payload:ByteArray)
@Dao interface RestoreJournalDao {
    @Query("SELECT * FROM restore_journal WHERE id='pending'") suspend fun pending():RestoreJournal?
    @Query("DELETE FROM restore_journal WHERE id='pending'") suspend fun clear()
}
@Database(entities = [Household::class, Asset::class, Warranty::class, NestDocument::class, DocumentChunk::class, AssetDocument::class, NestEvent::class, Receipt::class, ReceiptLine::class, Vehicle::class, VehicleLog::class, VehiclePlan::class, VehicleDocument::class, StockProduct::class, StockBatch::class, StockMovement::class, ShoppingItem::class, StockReceiptImport::class, CarePlan::class, CareMaterial::class, CareLog::class, ManualExpense::class, ExpenseLabel::class, ExpenseBudget::class, RestoreJournal::class, Income::class, ConfirmedPurchase::class, ShoppingPreference::class, HomeMeter::class, MeterReading::class, HomePayment::class, Pet::class, PetRecord::class, Medicine::class, MedicinePhoto::class, AssetCategory::class], version = 16, exportSchema = true)
abstract class NestDatabase : RoomDatabase() {
    abstract fun households(): HouseholdDao
    abstract fun inventory(): InventoryDao
    abstract fun calendar(): CalendarDao
    abstract fun receipts(): ReceiptDao
    abstract fun transport(): TransportDao
    abstract fun stock(): StockDao
    abstract fun shopping(): ShoppingDao
    abstract fun care(): CareDao
    abstract fun finance(): FinanceDao
    abstract fun incomes(): IncomeDao
    abstract fun home(): HomeDao
    abstract fun medicine(): MedicineDao
    abstract fun restoreJournal(): RestoreJournalDao
    companion object {
        private val instances=mutableMapOf<String,NestDatabase>()
        fun get(context: Context,homeId:String=PRIMARY_HOME): NestDatabase = synchronized(this) {
            require(validHomeId(homeId))
            instances[homeId] ?: run {
                System.loadLibrary("sqlcipher")
                val app = context.applicationContext
                val database = Room.databaseBuilder(app, NestDatabase::class.java, homeDatabaseName(homeId))
                    .openHelperFactory(SupportOpenHelperFactory(DatabaseKey.loadOrCreate(app)))
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16)
                    .build()
                try {
                    // Open before publishing the singleton; callers must use an IO dispatcher.
                    database.openHelper.writableDatabase
                    database.also { instances[homeId] = it }
                } catch (failure: Exception) {
                    runCatching { database.close() }
                    throw failure
                }
            }
        }
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS assets (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, category TEXT NOT NULL, manufacturer TEXT NOT NULL, model TEXT NOT NULL, serial TEXT NOT NULL, purchased TEXT NOT NULL, shop TEXT NOT NULL, priceMinor INTEGER, currency TEXT NOT NULL, location TEXT NOT NULL, notes TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS warranties (id TEXT NOT NULL PRIMARY KEY, assetId TEXT NOT NULL, months INTEGER, endsOn TEXT NOT NULL, reminderDays INTEGER NOT NULL, notes TEXT NOT NULL, FOREIGN KEY(assetId) REFERENCES assets(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_warranties_assetId ON warranties(assetId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS documents (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, mime TEXT NOT NULL, sha256 TEXT NOT NULL, byteCount INTEGER NOT NULL, category TEXT NOT NULL, recognizedText TEXT NOT NULL, expiresOn TEXT NOT NULL, tags TEXT NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_documents_sha256 ON documents(sha256)")
        db.execSQL("CREATE TABLE IF NOT EXISTS document_chunks (documentId TEXT NOT NULL, position INTEGER NOT NULL, bytes BLOB NOT NULL, PRIMARY KEY(documentId, position), FOREIGN KEY(documentId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE TABLE IF NOT EXISTS asset_documents (assetId TEXT NOT NULL, documentId TEXT NOT NULL, PRIMARY KEY(assetId, documentId), FOREIGN KEY(assetId) REFERENCES assets(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(documentId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_asset_documents_documentId ON asset_documents(documentId)")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS calendar_events (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, date TEXT NOT NULL, time TEXT NOT NULL, module TEXT NOT NULL, recordId TEXT NOT NULL, repeat TEXT NOT NULL, reminders TEXT NOT NULL, notes TEXT NOT NULL)")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS receipts (documentId TEXT NOT NULL PRIMARY KEY, merchant TEXT NOT NULL, date TEXT NOT NULL, currency TEXT NOT NULL, totalMinor INTEGER, FOREIGN KEY(documentId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE TABLE IF NOT EXISTS receipt_lines (documentId TEXT NOT NULL, position INTEGER NOT NULL, name TEXT NOT NULL, quantity TEXT NOT NULL, unitMinor INTEGER, amountMinor INTEGER, PRIMARY KEY(documentId, position), FOREIGN KEY(documentId) REFERENCES receipts(documentId) ON UPDATE NO ACTION ON DELETE CASCADE)")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS vehicles (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, type TEXT NOT NULL, make TEXT NOT NULL, model TEXT NOT NULL, year INTEGER, vin TEXT NOT NULL, registration TEXT NOT NULL, notes TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS vehicle_logs (id TEXT NOT NULL PRIMARY KEY, vehicleId TEXT NOT NULL, kind TEXT NOT NULL, date TEXT NOT NULL, km INTEGER, title TEXT NOT NULL, notes TEXT NOT NULL, quantity TEXT NOT NULL, full INTEGER NOT NULL, costMinor INTEGER, currency TEXT NOT NULL, documentId TEXT, FOREIGN KEY(vehicleId) REFERENCES vehicles(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(documentId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_vehicle_logs_vehicleId ON vehicle_logs(vehicleId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_vehicle_logs_documentId ON vehicle_logs(documentId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS vehicle_plans (id TEXT NOT NULL PRIMARY KEY, vehicleId TEXT NOT NULL, kind TEXT NOT NULL, title TEXT NOT NULL, dueDate TEXT NOT NULL, dueKm INTEGER, repeatMonths INTEGER, repeatKm INTEGER, reminderDays INTEGER NOT NULL, notes TEXT NOT NULL, FOREIGN KEY(vehicleId) REFERENCES vehicles(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_vehicle_plans_vehicleId ON vehicle_plans(vehicleId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS vehicle_documents (vehicleId TEXT NOT NULL, documentId TEXT NOT NULL, PRIMARY KEY(vehicleId, documentId), FOREIGN KEY(vehicleId) REFERENCES vehicles(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(documentId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_vehicle_documents_documentId ON vehicle_documents(documentId)")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS stock_products (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, category TEXT NOT NULL, location TEXT NOT NULL, unit TEXT NOT NULL, minimum TEXT NOT NULL, barcode TEXT)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_stock_products_barcode ON stock_products(barcode)")
        db.execSQL("CREATE TABLE IF NOT EXISTS stock_batches (id TEXT NOT NULL PRIMARY KEY, productId TEXT NOT NULL, received TEXT NOT NULL, expires TEXT NOT NULL, quantity TEXT NOT NULL, reminderDays INTEGER NOT NULL, FOREIGN KEY(productId) REFERENCES stock_products(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_batches_productId ON stock_batches(productId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS stock_movements (id TEXT NOT NULL PRIMARY KEY, productId TEXT NOT NULL, batchId TEXT NOT NULL, date TEXT NOT NULL, delta TEXT NOT NULL, FOREIGN KEY(productId) REFERENCES stock_products(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_movements_productId ON stock_movements(productId)")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS shopping_items (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, quantity TEXT NOT NULL, unit TEXT NOT NULL, productId TEXT, done INTEGER NOT NULL, FOREIGN KEY(productId) REFERENCES stock_products(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_shopping_items_productId ON shopping_items(productId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS stock_receipt_imports (lineKey TEXT NOT NULL PRIMARY KEY, documentId TEXT NOT NULL, position INTEGER NOT NULL, batchId TEXT NOT NULL, documentHash TEXT NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_receipt_imports_documentId ON stock_receipt_imports(documentId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_stock_receipt_imports_documentHash ON stock_receipt_imports(documentHash)")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
 override fun migrate(db: SupportSQLiteDatabase) {
  db.execSQL("CREATE TABLE IF NOT EXISTS care_plans (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, category TEXT NOT NULL, location TEXT NOT NULL, assetId TEXT, dueDate TEXT NOT NULL, repeatDays INTEGER, repeatMonths INTEGER, reminderDays INTEGER NOT NULL, notes TEXT NOT NULL, active INTEGER NOT NULL, FOREIGN KEY(assetId) REFERENCES assets(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
  db.execSQL("CREATE INDEX IF NOT EXISTS index_care_plans_assetId ON care_plans(assetId)")
  db.execSQL("CREATE TABLE IF NOT EXISTS care_materials (planId TEXT NOT NULL, productId TEXT NOT NULL, quantity TEXT NOT NULL, PRIMARY KEY(planId, productId), FOREIGN KEY(planId) REFERENCES care_plans(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(productId) REFERENCES stock_products(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
  db.execSQL("CREATE INDEX IF NOT EXISTS index_care_materials_productId ON care_materials(productId)")
  db.execSQL("CREATE TABLE IF NOT EXISTS care_logs (id TEXT NOT NULL PRIMARY KEY, planId TEXT, title TEXT NOT NULL, assetId TEXT, date TEXT NOT NULL, notes TEXT NOT NULL, costMinor INTEGER, currency TEXT NOT NULL, documentId TEXT, materialsUsed TEXT NOT NULL, FOREIGN KEY(planId) REFERENCES care_plans(id) ON UPDATE NO ACTION ON DELETE SET NULL, FOREIGN KEY(assetId) REFERENCES assets(id) ON UPDATE NO ACTION ON DELETE SET NULL, FOREIGN KEY(documentId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
  db.execSQL("CREATE INDEX IF NOT EXISTS index_care_logs_planId ON care_logs(planId)")
  db.execSQL("CREATE INDEX IF NOT EXISTS index_care_logs_assetId ON care_logs(assetId)")
  db.execSQL("CREATE INDEX IF NOT EXISTS index_care_logs_documentId ON care_logs(documentId)")
 }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
 override fun migrate(db: SupportSQLiteDatabase) {
  db.execSQL("ALTER TABLE shopping_items ADD COLUMN listName TEXT NOT NULL DEFAULT ''")
 }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
 override fun migrate(db: SupportSQLiteDatabase) {
  db.execSQL("CREATE TABLE IF NOT EXISTS manual_expenses (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, date TEXT NOT NULL, currency TEXT NOT NULL, minor INTEGER NOT NULL, category TEXT NOT NULL, notes TEXT NOT NULL, documentId TEXT, module TEXT NOT NULL, recordId TEXT NOT NULL, FOREIGN KEY(documentId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
  db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_manual_expenses_documentId ON manual_expenses(documentId)")
  db.execSQL("CREATE TABLE IF NOT EXISTS expense_labels (sourceKey TEXT NOT NULL PRIMARY KEY, category TEXT NOT NULL, receiptId TEXT, excluded INTEGER NOT NULL, FOREIGN KEY(receiptId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
  db.execSQL("CREATE INDEX IF NOT EXISTS index_expense_labels_receiptId ON expense_labels(receiptId)")
  db.execSQL("CREATE TABLE IF NOT EXISTS expense_budgets (month TEXT NOT NULL, currency TEXT NOT NULL, category TEXT NOT NULL, limitMinor INTEGER NOT NULL, PRIMARY KEY(month, currency, category))")
 }
}

val MIGRATION_10_11 = object : Migration(10,11) {
 override fun migrate(db: SupportSQLiteDatabase) {
  db.execSQL("CREATE TABLE IF NOT EXISTS restore_journal (id TEXT NOT NULL PRIMARY KEY, payload BLOB NOT NULL)")
 }
}

val MIGRATION_11_12 = object : Migration(11,12) {
 override fun migrate(db: SupportSQLiteDatabase) {
  db.execSQL("CREATE TABLE IF NOT EXISTS incomes (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, date TEXT NOT NULL, currency TEXT NOT NULL, minor INTEGER NOT NULL, category TEXT NOT NULL, notes TEXT NOT NULL)")
 }
}

val MIGRATION_12_13 = object : Migration(12,13) {
 override fun migrate(db: SupportSQLiteDatabase) {
  db.execSQL("CREATE TABLE IF NOT EXISTS confirmed_purchases (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, date TEXT NOT NULL, quantity TEXT NOT NULL, unit TEXT NOT NULL)")
 }
}

val MIGRATION_13_14 = object : Migration(13,14) {
 override fun migrate(db: SupportSQLiteDatabase) {
  db.execSQL("CREATE TABLE IF NOT EXISTS shopping_preferences (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, category TEXT NOT NULL, favorite INTEGER NOT NULL, quantity TEXT NOT NULL, unit TEXT NOT NULL)")
  db.execSQL("CREATE TABLE IF NOT EXISTS home_meters (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, unit TEXT NOT NULL, notes TEXT NOT NULL)")
  db.execSQL("CREATE TABLE IF NOT EXISTS meter_readings (id TEXT NOT NULL PRIMARY KEY, meterId TEXT NOT NULL, date TEXT NOT NULL, value TEXT NOT NULL, FOREIGN KEY(meterId) REFERENCES home_meters(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
  db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_meter_readings_meterId_date ON meter_readings(meterId,date)")
  db.execSQL("CREATE TABLE IF NOT EXISTS home_payments (id TEXT NOT NULL PRIMARY KEY, module TEXT NOT NULL, title TEXT NOT NULL, due TEXT NOT NULL, currency TEXT NOT NULL, minor INTEGER NOT NULL, months INTEGER NOT NULL, anchor INTEGER NOT NULL, reminderDays INTEGER NOT NULL, active INTEGER NOT NULL, notes TEXT NOT NULL)")
  db.execSQL("CREATE TABLE IF NOT EXISTS pets (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, species TEXT NOT NULL, birthday TEXT NOT NULL, notes TEXT NOT NULL)")
  db.execSQL("CREATE TABLE IF NOT EXISTS pet_records (id TEXT NOT NULL PRIMARY KEY, petId TEXT NOT NULL, kind TEXT NOT NULL, title TEXT NOT NULL, date TEXT NOT NULL, nextDate TEXT NOT NULL, repeat TEXT NOT NULL, reminderDays INTEGER NOT NULL, notes TEXT NOT NULL, FOREIGN KEY(petId) REFERENCES pets(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
  db.execSQL("CREATE INDEX IF NOT EXISTS index_pet_records_petId ON pet_records(petId)")
 }
}

val MIGRATION_14_15 = object : Migration(14,15) {
 override fun migrate(db: SupportSQLiteDatabase) {
  db.execSQL("CREATE TABLE IF NOT EXISTS medicines (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, quantity TEXT NOT NULL, expires TEXT NOT NULL, reminderDays INTEGER NOT NULL, person TEXT NOT NULL, dose TEXT NOT NULL, startDate TEXT NOT NULL, endDate TEXT NOT NULL, times TEXT NOT NULL, notes TEXT NOT NULL, active INTEGER NOT NULL)")
  db.execSQL("CREATE TABLE IF NOT EXISTS medicine_photos (medicineId TEXT NOT NULL, documentId TEXT NOT NULL, PRIMARY KEY(medicineId,documentId), FOREIGN KEY(medicineId) REFERENCES medicines(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(documentId) REFERENCES documents(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
  db.execSQL("CREATE INDEX IF NOT EXISTS index_medicine_photos_documentId ON medicine_photos(documentId)")
 }
}

val MIGRATION_15_16 = object : Migration(15,16) {
 override fun migrate(db: SupportSQLiteDatabase) {
  db.execSQL("CREATE TABLE IF NOT EXISTS asset_categories (name TEXT NOT NULL PRIMARY KEY)")
 }
}
