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
 @Test fun shoppingReceiptLinkSurvivesCostEditAndSharesDocument()=runBlocking{
  withContext(Dispatchers.IO){
   val context=InstrumentationRegistry.getInstrumentation().targetContext
   val db=Room.inMemoryDatabaseBuilder(context,NestDatabase::class.java).build()
   try{
    val a=ShoppingItem(title="Milk");val b=ShoppingItem(title="Bread")
    db.shopping().save(a);db.shopping().save(b)
    val d=NestDocument(title="Receipt",mime="image/jpeg",sha256="test-hash",byteCount=1,category="photo")
    db.inventory().insertDocument(d)
    db.attachShoppingReceipt(a.id,d.id);db.attachShoppingReceipt(b.id,d.id)
    db.saveRecordCost("shopping",a.id,"shopping",a.id,a.title,RecordCost(100,"EUR","2020-01-01",true))
    db.saveRecordCost("shopping",a.id,"shopping",a.id,a.title,RecordCost(null,"EUR","2020-01-01",false))
    assertEquals(d.id,db.finance().label(shoppingReceiptKey(a.id))!!.receiptId)
    assertEquals(d.id,db.finance().label(shoppingReceiptKey(b.id))!!.receiptId)
    assertEquals("receipt",db.inventory().document(d.id)!!.category)
    db.inventory().deleteDocument(d.id)
    assertNull(db.finance().label(shoppingReceiptKey(a.id))!!.receiptId)
   }finally{db.close()}
  }
 }
 @Test fun archiveAcceptsAndStreamsDocumentsAboveOldLimit()=runBlocking{
  withContext(Dispatchers.IO){
   val context=InstrumentationRegistry.getInstrumentation().targetContext
   val db=Room.inMemoryDatabaseBuilder(context,NestDatabase::class.java).build()
   try{
    val length=21L*1024*1024+7
    val store=DocumentStore(context,db)
    fun source()=object:InputStream(){
     var position=0L
     override fun read():Int=if(position>=length)-1 else ((position++ % 251).toInt())
     override fun read(b:ByteArray,off:Int,len:Int):Int{
      if(len==0)return 0
      if(position>=length)return -1
      val n=minOf(len.toLong(),length-position).toInt()
      for(i in 0 until n)b[off+i]=(position++%251).toByte()
      return n
     }
    }
    val id=source().use{store.importStream(it,"large.pdf","application/pdf")}
    val doc=store.metadata(id)
    assertEquals(length,doc.byteCount)
    store.verify(doc)
    val duplicate=source().use{store.importStream(it,"duplicate.pdf","application/pdf")}
    assertEquals(id,duplicate)
    store.chunkReader(doc).use{reader->
     val bytes=ByteArray(17)
     assertEquals(17,reader.readAt(length-17,bytes,0,17))
     assertEquals(((length-17)%251).toInt(),bytes[0].toInt() and 255)
    }
   }finally{db.close()}
  }
 }
 @Test fun linkedCostUpsertAndExclusion()=runBlocking{
  withContext(Dispatchers.IO){
   val context=InstrumentationRegistry.getInstrumentation().targetContext
   val db=Room.inMemoryDatabaseBuilder(context,NestDatabase::class.java).build()
   try{
    val m=Medicine(title="Medicine")
    db.medicine().save(m)
    val cost=RecordCost(1200,"EUR","2020-01-01",true)
    db.saveRecordCost("medicine",m.id,"medicine",m.id,m.title,cost)
    db.saveRecordCost("medicine",m.id,"medicine",m.id,m.title,cost.copy(minor=1600))
    val id=recordCostId("medicine",m.id)
    assertEquals(1600L,db.finance().expense(id)!!.minor)
    assertNotEquals(true,db.finance().label("manual:$id")?.excluded)
    db.saveRecordCost("medicine",m.id,"medicine",m.id,m.title,cost.copy(included=false))
    assertEquals(true,db.finance().label("manual:$id")!!.excluded)
    db.saveRecordCost("medicine",m.id,"medicine",m.id,m.title,cost.copy(minor=null,included=false))
    assertNull(db.finance().expense(id))
   }finally{db.close()}
  }
 }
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
    val pet=Pet(title="Cat",species="Cat");source.home().savePet(pet)
    source.home().savePetRecord(PetRecord(petId=pet.id,kind="vaccine",title="Visit",date="2020-01-01",nextDate="2027-01-01"))
    val meter=HomeMeter(title="Water",unit="m3");source.home().saveMeter(meter)
    source.home().saveReading(MeterReading(meterId=meter.id,date="2020-01-01",value="10.5"))
    source.home().savePreference(ShoppingPreference("milk","Milk","Food",true,"2","L"))
    val payment=HomePayment(module="utilities",title="Water",due="2020-01-31",currency="EUR",minor=100,months=1,anchor=31)
    source.home().savePayment(payment)
    val targetPet=Pet(title="Other home",species="Dog");target.home().savePet(targetPet)
    assertNull(source.home().pet(targetPet.id));assertNull(target.home().pet(pet.id))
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
    assertNotNull(target.home().pet(pet.id));assertNull(target.home().pet(targetPet.id))
    assertEquals("10.5",target.home().readingsFor(meter.id).single().value)
    assertEquals(payment,target.home().payment(payment.id))
    assertNotNull(source.home().pet(pet.id))
    target.openHelper.writableDatabase.query("SELECT minor FROM manual_expenses").use{assertTrue(it.moveToFirst());assertEquals(123L,it.getLong(0))}
    target.openHelper.writableDatabase.query("SELECT minor FROM incomes").use{assertTrue(it.moveToFirst());assertEquals(500L,it.getLong(0))}
    password.fill('\u0000')
   }finally{source.close();target.close();names.forEach{context.deleteDatabase(it)}}
  }
 }
}
