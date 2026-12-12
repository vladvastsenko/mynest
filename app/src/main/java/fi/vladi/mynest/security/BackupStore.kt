package fi.vladi.mynest.security

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import fi.vladi.mynest.data.*
import kotlinx.coroutines.*
import java.io.*
import java.security.MessageDigest
import java.security.DigestInputStream
import java.security.DigestOutputStream

internal const val BACKUP_SCHEMA=16
// Parents precede children. The restore-settings journal is internal, not user data.
internal val backupTables=listOf(
 "households","assets","documents","warranties","document_chunks","asset_documents",
 "calendar_events","receipts","receipt_lines","vehicles","vehicle_logs","vehicle_plans","vehicle_documents",
 "stock_products","stock_batches","stock_movements","shopping_items","stock_receipt_imports",
 "care_plans","care_materials","care_logs","manual_expenses","expense_labels","expense_budgets","incomes","confirmed_purchases","shopping_preferences","home_meters","meter_readings","home_payments","pets","pet_records","medicines","medicine_photos","asset_categories"
)
internal fun tablesForBackupSchema(schema:Int):List<String> = when(schema){11->backupTables.dropLast(11);12->backupTables.dropLast(10);13->backupTables.dropLast(9);14->backupTables.dropLast(3);15->backupTables.dropLast(1);BACKUP_SCHEMA->backupTables;else->error("Unsupported backup schema")}
private const val MAX_CELL=4*1024*1024
private const val MAX_ROWS=2_000_000
private fun DataOutputStream.bytes(value:ByteArray){require(value.size<=MAX_CELL);writeInt(value.size);write(value)}
private fun DataInputStream.bytes(limit:Int=MAX_CELL):ByteArray=ByteArray(readInt().also{require(it in 0..limit)}).also(::readFully)
private fun SupportSQLiteDatabase.columns(table:String):List<String> =
 query("SELECT * FROM "+table+" LIMIT 0").use{it.columnNames.toList()}
private fun DataOutputStream.cell(cursor:Cursor,index:Int){
 val type=cursor.getType(index);writeByte(type)
 when(type){
  Cursor.FIELD_TYPE_NULL->Unit
  Cursor.FIELD_TYPE_INTEGER->writeLong(cursor.getLong(index))
  Cursor.FIELD_TYPE_FLOAT->writeDouble(cursor.getDouble(index))
  Cursor.FIELD_TYPE_STRING->bytes(cursor.getString(index).toByteArray(Charsets.UTF_8))
  Cursor.FIELD_TYPE_BLOB->bytes(cursor.getBlob(index))
  else->error("Unsupported field")
 }
}
private fun DataInputStream.cell(values:ContentValues,name:String){
 when(readUnsignedByte()){
  Cursor.FIELD_TYPE_NULL->values.putNull(name)
  Cursor.FIELD_TYPE_INTEGER->values.put(name,readLong())
  Cursor.FIELD_TYPE_FLOAT->values.put(name,readDouble().also{require(it.isFinite())})
  Cursor.FIELD_TYPE_STRING->values.put(name,bytes().toString(Charsets.UTF_8))
  Cursor.FIELD_TYPE_BLOB->values.put(name,bytes())
  else->error("Invalid field")
 }
}
private fun checkDocuments(db:SupportSQLiteDatabase,checkActive:()->Unit){
 db.query("SELECT id,sha256,byteCount FROM documents ORDER BY id").use{docs->
  while(docs.moveToNext()){
   checkActive()
   val id=docs.getString(0);val expected=docs.getString(1);val size=docs.getLong(2)
   require(size in 1..MAX_DOCUMENT_BYTES.toLong())
   val digest=MessageDigest.getInstance("SHA-256");var count=0L;var position=0
   db.query("SELECT position,bytes FROM document_chunks WHERE documentId=? ORDER BY position",arrayOf(id)).use{chunks->
    while(chunks.moveToNext()){
     require(chunks.getInt(0)==position++)
     val part=chunks.getBlob(1)
     try{require(part.isNotEmpty()&&part.size<=128*1024);count+=part.size;require(count<=size);if(count<size)require(part.size==128*1024);digest.update(part)}finally{part.fill(0)}
    }
   }
   require(count==size&&digest.digest().joinToString(""){"%02x".format(it)}==expected)
  }
 }
}
private fun checkDatabase(db:SupportSQLiteDatabase,checkActive:()->Unit){
 db.query("PRAGMA foreign_key_check").use{require(!it.moveToFirst())}
 db.query("PRAGMA integrity_check").use{require(it.moveToFirst()&&it.getString(0)=="ok"&&!it.moveToNext())}
 checkDocuments(db,checkActive)
}
internal class BackupStore(private val context:Context,private val db:NestDatabase){
 suspend fun export(uri:Uri,password:CharArray,settings:BackupSettings)=withContext(Dispatchers.IO){
  require(uri.scheme=="content")
  val digest=MessageDigest.getInstance("SHA-256")
  val raw=context.contentResolver.openOutputStream(uri,"wt")?:error("Cannot open backup")
  exportTo(DigestOutputStream(raw,digest),password,settings)
  val expected=digest.digest()
  // Verify the exact bytes that the provider actually returns after the file was closed.
  val actual=MessageDigest.getInstance("SHA-256")
  context.contentResolver.openInputStream(uri)?.use{input->
   DigestInputStream(BufferedInputStream(input),actual).use{verified->verifyStream(verified,password)}
  }?:error("Cannot verify backup")
  require(MessageDigest.isEqual(expected,actual.digest()))
 }
 suspend fun verify(uri:Uri,password:CharArray)=withContext(Dispatchers.IO){
  require(uri.scheme=="content")
  context.contentResolver.openInputStream(uri)?.use{verifyStream(BufferedInputStream(it),password)}?:error("Cannot open backup")
 }
 private suspend fun verifyStream(input:InputStream,password:CharArray){
  val job=currentCoroutineContext()
  // Authentication of all frames and the terminal marker without modifying the database.
  readPortable(input,password){data->
   val tables=tablesForBackupSchema(data.readInt());decodeSettings(data.bytes(8192));require(data.readInt()==tables.size)
   val block=ByteArray(65536)
   try{while(true){job.ensureActive();if(data.read(block)<0)break}}finally{block.fill(0)}
  }
 }
 internal suspend fun exportTo(output:OutputStream,password:CharArray,settings:BackupSettings)=withContext(Dispatchers.IO){
  output.use{raw->
   val snapshot=encodeSettings(settings);decodeSettings(snapshot)
   val job=currentCoroutineContext()
   db.withTransaction{
    val sql=db.openHelper.writableDatabase
    checkDatabase(sql){job.ensureActive()}
    writePortable(BufferedOutputStream(raw),password){out->
     out.writeInt(BACKUP_SCHEMA);out.bytes(snapshot);out.writeInt(backupTables.size)
     var rows=0
     for(table in backupTables){
      job.ensureActive();out.writeUTF(table)
      sql.query("SELECT * FROM "+table).use{cursor->
       out.writeInt(cursor.columnCount);cursor.columnNames.forEach(out::writeUTF)
       while(cursor.moveToNext()){
        job.ensureActive();require(++rows<=MAX_ROWS)
        out.writeByte(1);for(i in 0 until cursor.columnCount)out.cell(cursor,i)
       }
       out.writeByte(0)
      }
     }
    }
   }
  }
 }
 suspend fun restore(uri:Uri,password:CharArray)=withContext(Dispatchers.IO){
  require(uri.scheme=="content")
  restoreFrom(context.contentResolver.openInputStream(uri)?:error("Cannot open backup"),password)
 }
 internal suspend fun restoreFrom(source:InputStream,password:CharArray)=withContext(Dispatchers.IO){
  val job=currentCoroutineContext()
  // Close the input within the transaction too, so any provider error rolls back.
  try{db.withTransaction{
   val sql=db.openHelper.writableDatabase
   source.use{raw->
    readPortable(BufferedInputStream(raw),password){input->
     val tables=tablesForBackupSchema(input.readInt())
     val snapshot=input.bytes(8192);decodeSettings(snapshot)
     require(input.readInt()==tables.size)
     // All deletes, inserts, settings journal and final authentication are inside
     // the transaction. Exceptions (including bad tag or EOF) roll everything back.
     backupTables.asReversed().forEach{job.ensureActive();sql.execSQL("DELETE FROM "+it)}
     var rows=0
     for(table in tables){
      job.ensureActive();require(input.readUTF()==table)
      val columns=sql.columns(table);require(input.readInt()==columns.size)
      repeat(columns.size){require(input.readUTF()==columns[it])}
      while(true){
       job.ensureActive()
       val marker=input.readUnsignedByte();if(marker==0)break
       require(marker==1&&++rows<=MAX_ROWS)
       val values=ContentValues(columns.size);columns.forEach{input.cell(values,it)}
       check(sql.insert(table,SQLiteDatabase.CONFLICT_ABORT,values)!=-1L)
      }
     }
     checkDatabase(sql){job.ensureActive()}
     check(sql.insert("restore_journal",SQLiteDatabase.CONFLICT_REPLACE,ContentValues().apply{put("id","pending");put("payload",snapshot)})!=-1L)
    }
   }
   job.ensureActive()
  }}finally{runCatching{source.close()}}
 }
}
