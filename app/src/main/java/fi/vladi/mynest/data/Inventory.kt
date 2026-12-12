package fi.vladi.mynest.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(tableName = "assets")
data class Asset(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String, val category: String = "", val manufacturer: String = "",
    val model: String = "", val serial: String = "", val purchased: String = "",
    val shop: String = "", val priceMinor: Long? = null, val currency: String = "EUR",
    val location: String = "", val notes: String = ""
)
@Entity(tableName = "warranties", foreignKeys = [ForeignKey(entity = Asset::class, parentColumns = ["id"], childColumns = ["assetId"], onDelete = ForeignKey.CASCADE)], indices = [Index("assetId")])
data class Warranty(@PrimaryKey val id: String = UUID.randomUUID().toString(), val assetId: String, val months: Int?, val endsOn: String, val reminderDays: Int, val notes: String = "")

@Entity(tableName = "documents", indices = [Index(value = ["sha256"], unique = true)])
data class NestDocument(@PrimaryKey val id: String = UUID.randomUUID().toString(), val title: String, val mime: String, val sha256: String, val byteCount: Long, val category: String, val recognizedText: String = "", val expiresOn: String = "", val tags: String = "")

@Entity(tableName = "document_chunks", primaryKeys = ["documentId", "position"], foreignKeys = [ForeignKey(entity = NestDocument::class, parentColumns = ["id"], childColumns = ["documentId"], onDelete = ForeignKey.CASCADE)])
data class DocumentChunk(val documentId: String, val position: Int, val bytes: ByteArray)

@Entity(tableName = "asset_documents", primaryKeys = ["assetId","documentId"], foreignKeys = [
    ForeignKey(entity = Asset::class, parentColumns = ["id"], childColumns = ["assetId"], onDelete = ForeignKey.CASCADE),
    ForeignKey(entity = NestDocument::class, parentColumns = ["id"], childColumns = ["documentId"], onDelete = ForeignKey.CASCADE)
], indices = [Index("documentId")])
data class AssetDocument(val assetId: String, val documentId: String)

@Entity(tableName="asset_categories")
data class AssetCategory(@PrimaryKey val name:String)

@Dao
interface InventoryDao {
    @Query("SELECT name FROM asset_categories WHERE name != '' UNION SELECT category FROM assets WHERE category != '' ORDER BY 1 COLLATE NOCASE") fun assetCategories():Flow<List<String>>
    @Query("SELECT name FROM asset_categories WHERE name != '' UNION SELECT category FROM assets WHERE category != ''") suspend fun categoryNames():List<String>
    @Query("SELECT EXISTS(SELECT 1 FROM asset_categories WHERE name = '')") suspend fun categoryCatalogInitialized():Boolean
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun insertCategory(value:AssetCategory)
    @Query("UPDATE assets SET category=:newName WHERE category=:oldName") suspend fun moveCategory(oldName:String,newName:String)
    @Query("DELETE FROM asset_categories WHERE name=:name") suspend fun removeCategory(name:String)
    @Transaction suspend fun initializeCategories(defaults:List<String>){
        if(categoryCatalogInitialized())return
        val names=categoryNames().toMutableList()
        for(name in defaults){if(names.none{it.equals(name,true)}){insertCategory(AssetCategory(name));names.add(name)}}
        for(name in names)insertCategory(AssetCategory(name))
        insertCategory(AssetCategory(""))
    }
    @Transaction suspend fun saveCategory(oldName:String?,raw:String){
        val name=raw.trim()
        require(name.isNotEmpty()&&name.length<=100)
        require(categoryNames().none{it!=oldName&&it.equals(name,true)})
        insertCategory(AssetCategory(name))
        if(oldName!=null&&oldName!=name){moveCategory(oldName,name);removeCategory(oldName)}
    }
    @Transaction suspend fun deleteCategory(name:String){
        require(name.isNotBlank())
        moveCategory(name,"")
        removeCategory(name)
    }

    @Query("SELECT * FROM assets ORDER BY title COLLATE NOCASE") fun assets(): Flow<List<Asset>>
    @Query("SELECT * FROM assets WHERE id = :id") suspend fun asset(id: String): Asset?
    @Upsert suspend fun upsertAsset(asset: Asset)
    @Transaction suspend fun saveAsset(asset: Asset){
        val name=asset.category.trim()
        val canonical=categoryNames().firstOrNull{it.equals(name,true)}?:name
        if(canonical.isNotBlank())insertCategory(AssetCategory(canonical))
        upsertAsset(asset.copy(category=canonical))
    }
    @Query("DELETE FROM assets WHERE id = :id") suspend fun deleteAsset(id: String)
    @Query("SELECT * FROM warranties WHERE assetId = :id ORDER BY endsOn") fun warranties(id: String): Flow<List<Warranty>>
    @Query("SELECT * FROM warranties WHERE endsOn != '' ORDER BY endsOn") fun allWarranties(): Flow<List<Warranty>>
    @Upsert suspend fun saveWarranty(value: Warranty)
    @Query("DELETE FROM warranties WHERE id = :id") suspend fun deleteWarranty(id: String)
    @Query("SELECT * FROM documents ORDER BY title COLLATE NOCASE") fun documents(): Flow<List<NestDocument>>
    @Query("SELECT documents.* FROM documents INNER JOIN asset_documents ON documents.id = asset_documents.documentId WHERE asset_documents.assetId = :id ORDER BY title COLLATE NOCASE") fun documentsFor(id: String): Flow<List<NestDocument>>
    @Query("SELECT * FROM documents WHERE id = :id") suspend fun document(id: String): NestDocument?
    @Query("SELECT * FROM documents WHERE sha256 = :hash") suspend fun byHash(hash: String): NestDocument?
    @Insert suspend fun insertDocument(value: NestDocument)
    @Update suspend fun updateDocument(value: NestDocument)
    @Insert suspend fun insertChunk(value: DocumentChunk)
    @Query("SELECT bytes FROM document_chunks WHERE documentId = :id AND position = :position") suspend fun chunk(id: String, position: Int): ByteArray?
    @Query("SELECT * FROM asset_documents") fun assetLinks():Flow<List<AssetDocument>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun link(value: AssetDocument)
    @Query("DELETE FROM asset_documents WHERE assetId = :asset AND documentId = :document") suspend fun unlink(asset: String, document: String)
    @Query("DELETE FROM documents WHERE id = :id") suspend fun deleteDocument(id: String)
}
