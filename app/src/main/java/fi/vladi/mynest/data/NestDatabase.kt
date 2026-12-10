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
@Database(entities = [Household::class, Asset::class, Warranty::class, NestDocument::class, DocumentChunk::class, AssetDocument::class, NestEvent::class, Receipt::class, ReceiptLine::class], version = 4, exportSchema = true)
abstract class NestDatabase : RoomDatabase() {
    abstract fun households(): HouseholdDao
    abstract fun inventory(): InventoryDao
    abstract fun calendar(): CalendarDao
    abstract fun receipts(): ReceiptDao
    companion object {
        @Volatile private var instance: NestDatabase? = null
        fun get(context: Context): NestDatabase = instance ?: synchronized(this) {
            instance ?: run {
                System.loadLibrary("sqlcipher")
                val app = context.applicationContext
                val database = Room.databaseBuilder(app, NestDatabase::class.java, "mynest.db")
                    .openHelperFactory(SupportOpenHelperFactory(DatabaseKey.loadOrCreate(app)))
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                try {
                    // Open before publishing the singleton; callers must use an IO dispatcher.
                    database.openHelper.writableDatabase
                    database.also { instance = it }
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
