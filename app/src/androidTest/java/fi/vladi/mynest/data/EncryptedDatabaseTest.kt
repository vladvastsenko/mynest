package fi.vladi.mynest.data

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.SecureRandom
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EncryptedDatabaseTest {
    @Test fun encryptedRoomRoundTripAndWrongKeyPreservesFile() {
        runBlocking {
            System.loadLibrary("sqlcipher")
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val name = "mynest-test-${UUID.randomUUID()}.db"
            val secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
            fun open(pass: ByteArray) = Room.databaseBuilder(context, NestDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(pass.copyOf())).build()
            try {
                var db = open(secret)
                try {
                    db.withTransaction { db.households().save(Household(displayName = "Test household")) }
                    assertEquals("Test household", db.households().observe().first()?.displayName)
                    db.openHelper.writableDatabase.query("PRAGMA cipher_version").use {
                        assertTrue(it.moveToFirst())
                        assertTrue(it.getString(0).isNotBlank())
                    }
                } finally { db.close() }
                val file = context.getDatabasePath(name)
                val header = ByteArray(16)
                file.inputStream().use { assertEquals(16, it.read(header)) }
                assertFalse(header.contentEquals("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)))
                val wrong = secret.copyOf().apply { this[0] = (this[0].toInt() xor 1).toByte() }
                try {
                    db = open(wrong)
                    try {
                        val failure = runCatching { db.openHelper.writableDatabase }.exceptionOrNull()
                        assertNotNull("A wrong key must not open the database", failure)
                    } finally { runCatching { db.close() } }
                } finally { wrong.fill(0) }
                assertTrue("Wrong key must not delete the database", file.isFile)
                db = open(secret)
                try { assertEquals("Test household", db.households().observe().first()?.displayName) }
                finally { db.close() }
            } finally { context.deleteDatabase(name); secret.fill(0) }
        }
    }
}
