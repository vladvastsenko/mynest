package fi.vladi.mynest.data

import android.content.Context
import androidx.room.*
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
@Database(entities = [Household::class], version = 1, exportSchema = true)
abstract class NestDatabase : RoomDatabase() {
    abstract fun households(): HouseholdDao
    companion object {
        @Volatile private var instance: NestDatabase? = null
        fun get(context: Context): NestDatabase = instance ?: synchronized(this) {
            instance ?: run {
                System.loadLibrary("sqlcipher")
                val app = context.applicationContext
                val database = Room.databaseBuilder(app, NestDatabase::class.java, "mynest.db")
                    .openHelperFactory(SupportOpenHelperFactory(DatabaseKey.loadOrCreate(app)))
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
