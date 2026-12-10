package fi.vladi.mynest.security

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.mynest.data.*
import kotlinx.coroutines.*
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.*
import java.security.SecureRandom
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackupDeviceTest {
 @Test fun restoresAcrossIndependentEncryptedDatabasesAndRollsBackTamper()=runBlocking{
  withContext(Dispatchers.IO){
   val context=InstrumentationRegistry.getInstrumentation().targetContext
   System.loadLibrary("sqlcipher")
   val names=listOf("backup-test-"+UUID.randomUUID()+".db","restore-test-"+UUID.randomUUID()+".db")
   fun open(name:String)=Room.databaseBuilder(context,NestDatabase::class.java,name)
      .openHelperFactory(SupportOpenHelperFactory(ByteArray(32).also{SecureRandom().nextBytes(it)})).build()
   val source=open(names[0]);val target=open(names[1])
   try{
    source.households().save(Household(displayName="Original household"))
    val asset=Asset(title="Washer");source.inventory().saveAsset(asset)
    // A small valid PNG; the same shared original must survive export and restore.
    val bitmap=android.graphics.Bitmap.createBitmap(4,4,android.graphics.Bitmap.Config.ARGB_8888)
    val raw=ByteArrayOutputStream();bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,raw);bitmap.recycle()
    val doc=DocumentStore(context,source).importBytes(raw.toByteArray(),"photo",asset.id)
    source.finance().save(ManualExpense(title="Expense",date="2020-01-01",currency="EUR",minor=123,documentId=doc))
    source.incomes().save(Income(title="Salary",date="2020-01-01",currency="EUR",minor=500))
    val out=ByteArrayOutputStream();val password="portable device test password".toCharArray()
    val snapshot=BackupSettings(Settings(theme="dark",onboarded=true,country="FI",currency="EUR"),"ru")
    BackupStore(context,source).exportTo(out,password,snapshot)
    val bytes=out.toByteArray()
    target.households().save(Household(displayName="Keep if invalid"))
    val restore=BackupStore(context,target)
    assertTrue(runCatching{restore.restoreFrom(ByteArrayInputStream(bytes.copyOf(bytes.size-20)),password)}.isFailure)
    target.openHelper.writableDatabase.query("SELECT displayName FROM households").use{assertTrue(it.moveToFirst());assertEquals("Keep if invalid",it.getString(0))}
    assertTrue(runCatching{restore.restoreFrom(ByteArrayInputStream(bytes),"wrong test password".toCharArray())}.isFailure)
    restore.restoreFrom(ByteArrayInputStream(bytes),password)
    target.openHelper.writableDatabase.query("SELECT displayName FROM households").use{assertTrue(it.moveToFirst());assertEquals("Original household",it.getString(0))}
    assertNotNull(target.inventory().asset(asset.id));assertNotNull(target.inventory().document(doc))
    assertEquals(snapshot,decodeSettings(target.restoreJournal().pending()!!.payload))
    target.openHelper.writableDatabase.query("SELECT minor FROM manual_expenses").use{assertTrue(it.moveToFirst());assertEquals(123L,it.getLong(0))}
    target.openHelper.writableDatabase.query("SELECT minor FROM incomes").use{assertTrue(it.moveToFirst());assertEquals(500L,it.getLong(0))}
    password.fill('\u0000')
   }finally{source.close();target.close();names.forEach{context.deleteDatabase(it)}}
  }
 }
}
