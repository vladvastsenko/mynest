package fi.vladi.mynest.feature.inventory

import android.graphics.Bitmap
import android.content.res.Configuration
import androidx.room.withTransaction
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.vladi.mynest.R
import fi.vladi.mynest.monetization.LocalPremiumUi
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import fi.vladi.mynest.feature.finance.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import java.util.Locale

@Composable
fun InventoryScreen(db: NestDatabase, route: String, currency: String, modifier: Modifier = Modifier, initialRecord:String="", bundledReviewOcrOnly: Boolean = false) {
    val premium=LocalPremiumUi.current
    val context = LocalContext.current.applicationContext
    val dao = db.inventory()
    val store = remember(db, context) { DocumentStore(context, db) }
    val loadedAssets by remember(dao){dao.assets()}.collectAsStateWithLifecycle(initialValue = null)
    val loadedDocuments by remember(dao){dao.documents()}.collectAsStateWithLifecycle(initialValue = null)
    val assets = loadedAssets.orEmpty()
    val categories by remember(dao){dao.assetCategories()}.collectAsStateWithLifecycle(emptyList())
    val defaults=listOf(stringResource(R.string.ac_appliances),stringResource(R.string.ac_furniture),stringResource(R.string.ac_electronics),stringResource(R.string.ac_tools),stringResource(R.string.ac_clothing),stringResource(R.string.ac_sports),stringResource(R.string.other_category))
    var categoryFilter by rememberSaveable{mutableStateOf<String?>(null)}
    var manageCategories by rememberSaveable{mutableStateOf(false)}
    var draftCategory by rememberSaveable{mutableStateOf("")}
    LaunchedEffect(dao,route){if(route=="assets")try{dao.initializeCategories(defaults)}catch(e:CancellationException){throw e}catch(_:Exception){/* Existing assets remain accessible. */}}
    val documents = loadedDocuments.orEmpty()
    var selectedAsset by rememberSaveable { mutableStateOf(initialRecord.takeIf{route=="assets"&&it.isNotBlank()}) }
    var selectedDoc by rememberSaveable { mutableStateOf(initialRecord.takeIf{route=="documents"&&it.isNotBlank()}) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var camera by rememberSaveable { mutableStateOf(false) }
    var unnamedPhotoId by rememberSaveable { mutableStateOf<String?>(null) }
    val defaultPhotoTitle=stringResource(R.string.photo_category)
    var sourceDoc by rememberSaveable { mutableStateOf<String?>(null) }
    var draftModel by rememberSaveable { mutableStateOf("") }
    var draftSerial by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun perform(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = false
        scope.launch {
            try { block() } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true } finally { busy = false }
        }
    }
    val asset = assets.firstOrNull { it.id == selectedAsset }
    val document = documents.firstOrNull { it.id == selectedDoc }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) perform { selectedDoc = store.import(uri, selectedAsset); editing = false }
    }
    val importGallery: (android.net.Uri)->Unit = { uri ->
        val target=selectedAsset
        perform { selectedDoc=store.import(uri,target); editing=false }
    }
    val reportContext = LocalContext.current
    val exportReport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && premium.allowed) perform { exportInventory(reportContext, dao, assets, uri,store) }
    }
    val exportPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null && document != null) perform { store.export(document, uri) }
    }
    val exportImage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/*")) { uri ->
        if (uri != null && document != null) perform { store.export(document, uri) }
    }
    BackHandler(selectedDoc != null || selectedAsset != null || editing) {
        when { selectedDoc != null -> { selectedDoc = null; unnamedPhotoId=null }; editing -> { editing = false; sourceDoc=null; draftModel=""; draftSerial="" }; else -> selectedAsset = null }
    }
    Column(modifier.fillMaxSize()) {
        if(camera) {
            CapturePhoto(onCancel={camera=false},onGallery={uri->camera=false;importGallery(uri)},onCaptured={ bytes ->
                camera=false
                perform {
                    try {
                        val id=store.importBytes(bytes,defaultPhotoTitle,selectedAsset)
                        // A new photo has a harmless archive label, not a generated filename.
                        // Preserve the actual title of an already named duplicate.
                        unnamedPhotoId=id.takeIf{store.metadata(it).title==defaultPhotoTitle}
                        selectedDoc=id
                    }
                    finally { bytes.fill(0) }
                }
            })
            return@Column
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error) Text(stringResource(R.string.operation_failed), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
        when {
            loadedAssets == null || loadedDocuments == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            selectedDoc != null && document == null -> TextButton(onClick={selectedDoc=null}){Text(stringResource(R.string.back))}
            selectedAsset != null && asset == null -> TextButton(onClick={selectedAsset=null;editing=false}){Text(stringResource(R.string.back))}
            document != null -> DocumentEditor(document, store, db, assets, busy, bundledReviewOcrOnly, initialTitle=if(document.id==unnamedPhotoId)"" else document.title, onBack = { selectedDoc = null; unnamedPhotoId=null },
                onSave = { updated,cost -> perform { db.withTransaction{dao.updateDocument(updated);cost?.let{db.saveRecordCost("document",updated.id,"documents",updated.id,updated.title,it,updated.id)}}; selectedDoc = null; unnamedPhotoId=null } },
                onDelete = { perform { dao.deleteDocument(document.id); selectedDoc = null; unnamedPhotoId=null } },
                onLink = { id -> perform { dao.link(AssetDocument(id, document.id)) } },
                onExport = { if (document.mime == "application/pdf") exportPdf.launch(document.title) else exportImage.launch(document.title) },
                onCreateAsset = { updated, hints,cost -> perform {
                    db.withTransaction{dao.updateDocument(updated);cost?.let{db.saveRecordCost("document",updated.id,"documents",updated.id,updated.title,it,updated.id)}}
                    sourceDoc=updated.id; draftModel=hints.model; draftSerial=hints.serial; draftCategory=""
                    selectedDoc=null; unnamedPhotoId=null; selectedAsset=null; editing=true
                } })
            editing -> AssetEditor(asset, currency, busy, draftModel, draftSerial, categories, draftCategory, onCancel = { editing = false; sourceDoc=null;draftModel="";draftSerial="" }, onSave = { updated,include ->
                perform {
                    db.withTransaction { dao.saveAsset(updated); sourceDoc?.let { dao.link(AssetDocument(updated.id,it)) };db.finance().setSourceIncluded("asset:"+updated.id,include) }
                    selectedAsset = updated.id; editing = false; sourceDoc=null;draftModel="";draftSerial=""
                }
            })
            asset != null -> AssetDetail(asset, dao, store, documents, busy,
                onBack = { selectedAsset = null },
                onEdit = { editing = true },
                onDelete = { perform { dao.deleteAsset(asset.id); selectedAsset = null } },
                onImport = { importFile.launch(arrayOf("image/*","application/pdf")) },
                onCamera = { camera=true },
                onGallery = importGallery,
                onDocument = { selectedDoc = it.id },
                onLink = { doc -> perform { dao.link(AssetDocument(asset.id, doc.id)) } },
                onUnlink = { doc -> perform { dao.unlink(asset.id, doc.id) } },
                onWarranty = { value -> perform { dao.saveWarranty(value) } },
                onDeleteWarranty = { id -> perform { dao.deleteWarranty(id) } })
            route == "assets" -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Button(onClick = { selectedAsset = null; sourceDoc=null; draftModel="";draftSerial="";draftCategory=categoryFilter.orEmpty();editing = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_asset)) } }
                item {
                    CategorySelector(categoryFilter, categories, true, !busy){categoryFilter=it}
                    OutlinedButton(onClick={manageCategories=true},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.ac_manage))}
                }
                if(manageCategories)item{
                    CategoryManager(categories,busy,error,onClose={manageCategories=false},
                        onSave={old,name,done->perform{dao.saveCategory(old,name);if(categoryFilter==old&&old!=null)categoryFilter=name.trim();done()}},
                        onDelete={name,done->perform{dao.deleteCategory(name);if(categoryFilter==name)categoryFilter=null;done()}})
                }
                item { OutlinedButton(onClick = { premium.run{exportReport.launch("MyNest-inventory.pdf")} }, enabled = assets.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.export_inventory)+premium.suffix) } }
                item { Field(search, { search = it }, R.string.search) }
                if (assets.isEmpty()) item { Text(stringResource(R.string.empty_assets)) }
                items(assets.filter { a -> (categoryFilter==null||a.category==categoryFilter) && listOf(a.title,a.category,a.manufacturer,a.model,a.serial,a.location).any { it.contains(search, true) } }, key = { it.id }) { a ->
                    Card(onClick = { selectedAsset = a.id }, modifier = Modifier.fillMaxWidth()) {
                        val linked by remember(a.id,dao){dao.documentsFor(a.id)}.collectAsStateWithLifecycle(emptyList())
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            linked.firstOrNull { it.mime.startsWith("image/") }?.let { Thumbnail(it, store, Modifier.size(72.dp)) }
                            Column(Modifier.weight(1f)) {
                                Text(a.title, style = MaterialTheme.typography.titleMedium)
                                Text(listOf(a.category,a.manufacturer,a.model,a.location).filter { it.isNotBlank() }.joinToString(" · "))
                            }
                        }
                    }
                }
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { Button(onClick = { importFile.launch(arrayOf("image/*","application/pdf")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_document)) } }
                item { GalleryPhotoButton(enabled=!busy,modifier=Modifier.fillMaxWidth(),onPhoto=importGallery) }
                item { OutlinedButton(onClick={camera=true},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.take_photo))} }
                item { Field(search, { search = it }, R.string.search) }
                if (documents.isEmpty()) item { Text(stringResource(R.string.empty_documents)) }
                items(documents.filter { d -> listOf(d.title,d.recognizedText,d.tags).any { it.contains(search,true) } }, key = { it.id }) { d ->
                    Card(onClick = { selectedDoc = d.id }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Thumbnail(d, store, Modifier.size(64.dp))
                            Column(Modifier.weight(1f)) { Text(d.title, style = MaterialTheme.typography.titleMedium); Text(d.mime) }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Field(value: String, change: (String) -> Unit, label: Int, multiline: Boolean = false) {
    OutlinedTextField(value, change, label = { Text(stringResource(label)) }, singleLine = !multiline, modifier = Modifier.fillMaxWidth())
}

@Composable private fun AssetEditor(asset: Asset?, defaultCurrency: String, busy: Boolean, suggestedModel:String, suggestedSerial:String, categories:List<String>, suggestedCategory:String, onCancel: () -> Unit, onSave: (Asset,Boolean) -> Unit) {
    val id = rememberSaveable(asset?.id) { asset?.id ?: UUID.randomUUID().toString() }
    val expenseChoice=rememberExpenseChoice("asset:"+id,asset!=null)
    var title by rememberSaveable { mutableStateOf(asset?.title.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(asset?.category ?: suggestedCategory) }
    var manufacturer by rememberSaveable { mutableStateOf(asset?.manufacturer.orEmpty()) }
    var model by rememberSaveable { mutableStateOf(asset?.model ?: suggestedModel) }
    var serial by rememberSaveable { mutableStateOf(asset?.serial ?: suggestedSerial) }
    var date by rememberSaveable { mutableStateOf(asset?.purchased.orEmpty()) }
    var shop by rememberSaveable { mutableStateOf(asset?.shop.orEmpty()) }
    var currency by rememberSaveable { mutableStateOf(asset?.currency ?: defaultCurrency) }
    var price by rememberSaveable { mutableStateOf(asset?.let { formatMoneyMinor(it.priceMinor,it.currency) }.orEmpty()) }
    var location by rememberSaveable { mutableStateOf(asset?.location.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(asset?.notes.orEmpty()) }
    val candidate = runCatching {
        require(title.isNotBlank())
        val cur = currency.trim().uppercase(Locale.ROOT)
        java.util.Currency.getInstance(cur)
        Asset(id,title.trim(),category.trim(),manufacturer.trim(),model.trim(),serial.trim(),parseIsoDate(date)?.toString().orEmpty(),shop.trim(),parseMoneyMinor(price,cur),cur,location.trim(),notes)
    }.getOrNull()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Field(title,{title=it},R.string.item_title) }
        item {
            CategorySelector(category,(categories+listOf(category)).filter{it.isNotBlank()}.distinct(),false,!busy){category=it.orEmpty()}
            Field(category,{category=it},R.string.item_category)
        }
        item { Field(manufacturer,{manufacturer=it},R.string.manufacturer) }
        item { Field(model,{model=it},R.string.model) }
        item { Field(serial,{serial=it},R.string.serial) }
        item { Field(date,{date=it},R.string.purchase_date); Text("YYYY-MM-DD",style=MaterialTheme.typography.bodySmall) }
        item { Field(shop,{shop=it},R.string.shop) }
        item { Field(price,{price=it},R.string.record_cost);IncludeExpenseField(expenseChoice,!busy) }
        item { Field(currency,{currency=it},R.string.currency) }
        item { Field(location,{location=it},R.string.storage_place) }
        item { Field(notes,{notes=it},R.string.notes,true) }
        item { if(candidate == null && title.isNotBlank()) Text(stringResource(R.string.invalid_fields), color=MaterialTheme.colorScheme.error) }
        item {
            val costValid=!expenseChoice.included||price.isBlank()||runCatching{candidate?.priceMinor!=null&&LocalDate.parse(candidate.purchased)<=LocalDate.now()}.getOrDefault(false)
            if(!costValid)Text(stringResource(R.string.invalid_fields)+" · "+stringResource(R.string.purchase_date),color=MaterialTheme.colorScheme.error)
            Button(onClick={candidate?.let{onSave(it,expenseChoice.included)}},enabled=candidate!=null && expenseChoice.ready&&costValid&&!busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.save))}
        }
        item { OutlinedButton(onClick=onCancel,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.back))} }
    }
}

@Composable private fun AssetDetail(asset: Asset, dao: InventoryDao, store: DocumentStore, allDocuments: List<NestDocument>, busy: Boolean,
    onBack: ()->Unit,onEdit: ()->Unit,onDelete: ()->Unit,onImport: ()->Unit,onCamera: ()->Unit,onGallery:(android.net.Uri)->Unit,onDocument:(NestDocument)->Unit,onLink:(NestDocument)->Unit,onUnlink:(NestDocument)->Unit,onWarranty:(Warranty)->Unit,onDeleteWarranty:(String)->Unit) {
    val docs by remember(asset.id,dao){dao.documentsFor(asset.id)}.collectAsStateWithLifecycle(emptyList())
    val warranties by remember(asset.id,dao){dao.warranties(asset.id)}.collectAsStateWithLifecycle(emptyList())
    var addWarranty by rememberSaveable { mutableStateOf(false) }
    var warrantyId by rememberSaveable { mutableStateOf<String?>(null) }
    var linkDialog by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    if(addWarranty) WarrantyDialog(asset,warranties.firstOrNull { it.id==warrantyId },onDismiss={addWarranty=false},onSave={onWarranty(it);addWarranty=false})
    if(confirmDelete) ConfirmDelete({confirmDelete=false}) { confirmDelete=false; onDelete() }
    if(linkDialog) AlertDialog(onDismissRequest={linkDialog=false},title={Text(stringResource(R.string.link_document))},text={
        LazyColumn { items(allDocuments.filterNot { d->docs.any { it.id==d.id } }) { d -> TextButton(onClick={onLink(d);linkDialog=false}){Text(d.title)} } }
    },confirmButton={TextButton(onClick={linkDialog=false}){Text(stringResource(R.string.back))}})
    LazyColumn(Modifier.fillMaxSize(), contentPadding=PaddingValues(16.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Text(asset.title,style=MaterialTheme.typography.headlineSmall) }
        item { Text(listOf(asset.category,asset.manufacturer,asset.model,asset.serial,asset.purchased,asset.shop,formatMoneyMinor(asset.priceMinor,asset.currency).takeIf { it.isNotBlank() }?.let { "$it ${asset.currency}" }.orEmpty(),asset.location,asset.notes).filter{it.isNotBlank()}.joinToString("\n")) }
        item { Button(onClick=onEdit,enabled=!busy){Text(stringResource(R.string.edit))} }
        item { Text(stringResource(R.string.warranty),style=MaterialTheme.typography.titleLarge); Text(stringResource(R.string.warranty_notice),style=MaterialTheme.typography.bodySmall) }
        items(warranties,key={it.id}) { w ->
            Card { Column(Modifier.fillMaxWidth().padding(12.dp)) {
                Text(w.endsOn)
                Text(stringResource(R.string.reminder_days)+": "+w.reminderDays)
                Text(w.notes)
                Row { TextButton(onClick={warrantyId=w.id;addWarranty=true}){Text(stringResource(R.string.edit))}
                    var remove by remember {mutableStateOf(false)}
                    TextButton(onClick={remove=true}){Text(stringResource(R.string.delete))}
                    if(remove) ConfirmDelete({remove=false}){remove=false;onDeleteWarranty(w.id)} }
            } }
        }
        item { OutlinedButton(onClick={warrantyId=null;addWarranty=true},enabled=!busy){Text(stringResource(R.string.add_warranty))} }
        item { Text(stringResource(R.string.documents),style=MaterialTheme.typography.titleLarge) }
        item { Button(onClick=onImport,enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.import_document))} }
        item { GalleryPhotoButton(enabled=!busy,modifier=Modifier.fillMaxWidth(),onPhoto=onGallery) }
        item { OutlinedButton(onClick=onCamera,enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.take_photo))} }
        item { OutlinedButton(onClick={linkDialog=true},enabled=!busy){Text(stringResource(R.string.link_document))} }
        items(docs,key={it.id}) { d ->
            Card(Modifier.fillMaxWidth()) { Row(Modifier.padding(10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Thumbnail(d,store,Modifier.size(64.dp))
                Column(Modifier.weight(1f)){Text(d.title);TextButton(onClick={onDocument(d)}){Text(stringResource(R.string.open_document))}}
                TextButton(onClick={onUnlink(d)},enabled=!busy){Text(stringResource(R.string.unlink_document))}
            } }
        }
        item { OutlinedButton(onClick={confirmDelete=true},enabled=!busy){Text(stringResource(R.string.delete))} }
        item { TextButton(onClick=onBack){Text(stringResource(R.string.back))} }
    }
}
@Composable private fun WarrantyDialog(asset:Asset, existing:Warranty?,onDismiss:()->Unit,onSave:(Warranty)->Unit) {
    var months by rememberSaveable { mutableStateOf(existing?.months?.toString().orEmpty()) }
    var end by rememberSaveable { mutableStateOf(existing?.endsOn.orEmpty()) }
    var reminder by rememberSaveable { mutableStateOf(existing?.reminderDays?.toString() ?: "30") }
    var notes by rememberSaveable { mutableStateOf(existing?.notes.orEmpty()) }
    val value=runCatching {
        val duration=months.trim().takeIf{it.isNotEmpty()}?.toInt()
        require(duration==null || duration in 0..1200)
        val expiry=parseIsoDate(end) ?: warrantyEnd(parseIsoDate(asset.purchased),duration) ?: error("No expiry")
        val days=reminder.toInt();require(days in 0..3650)
        Warranty(existing?.id ?: UUID.randomUUID().toString(),asset.id,duration,expiry.toString(),days,notes)
    }.getOrNull()
    AlertDialog(onDismissRequest=onDismiss,title={Text(stringResource(R.string.warranty))},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Field(months,{months=it},R.string.warranty_months)
            Field(end,{end=it},R.string.warranty_end); Text("YYYY-MM-DD")
            Field(reminder,{reminder=it},R.string.reminder_days)
            Field(notes,{notes=it},R.string.notes,true)
            value?.let{Text(it.endsOn)}
        }
    },confirmButton={TextButton(onClick={value?.let(onSave)},enabled=value!=null){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=onDismiss){Text(stringResource(R.string.back))}})
}

@Composable private fun DocumentEditor(document:NestDocument,store:DocumentStore,db:NestDatabase,assets:List<Asset>,busy:Boolean,bundledReviewOcrOnly:Boolean,initialTitle:String,onBack:()->Unit,onSave:(NestDocument,RecordCost?)->Unit,onDelete:()->Unit,onLink:(String)->Unit,onExport:()->Unit,onCreateAsset:(NestDocument,PlateHints,RecordCost?)->Unit) {
    var title by rememberSaveable(document.id){mutableStateOf(initialTitle)}
    var tags by rememberSaveable(document.id){mutableStateOf(document.tags)}
    var expires by rememberSaveable(document.id){mutableStateOf(document.expiresOn)}
    var text by rememberSaveable(document.id){mutableStateOf(document.recognizedText)}
    var category by rememberSaveable(document.id){mutableStateOf(document.category)}
    var chooseCategory by rememberSaveable { mutableStateOf(false) }
    val builtinCategories = documentCategories
    val categoryLabel = builtinCategories[category]?.let { stringResource(it) } ?: category
    val context = LocalContext.current.applicationContext
    val selectableOcrLanguages = if (bundledReviewOcrOnly) languages.filter { it.tag in setOf("en", "ru", "de", "fr") } else languages
    val defaultLanguage = if (bundledReviewOcrOnly) "en" else suggestedLanguage(LocalConfiguration.current.locales[0].language)
    var ocrLanguage by rememberSaveable { mutableStateOf(defaultLanguage) }
    var chooseOcr by rememberSaveable { mutableStateOf(false) }
    var ocrBusy by remember { mutableStateOf(false) }
    val modelStore=remember(context){OcrModelStore(context)}
    var modelReady by remember(ocrLanguage){mutableStateOf(false)}
    var downloading by remember{mutableStateOf(false)}
    LaunchedEffect(ocrLanguage){modelReady=withContext(Dispatchers.IO){modelStore.available(ocrLanguage)}}
    var ocrFailed by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable{mutableStateOf(false)}
    var link by rememberSaveable{mutableStateOf(false)}
    var page by rememberSaveable(document.id){mutableIntStateOf(0)}
    val pageCount by produceState<Int?>(null,document.id){
        value=try{store.pageCount(document)}catch(e:CancellationException){throw e}catch(_:Exception){0}
    }
    LaunchedEffect(pageCount){page=page.coerceIn(0,((pageCount?:1)-1).coerceAtLeast(0))}
    var viewer by rememberSaveable(document.id){mutableStateOf(false)}
    if(viewer) FullDocumentViewer(document,store,page,pageCount?:0,onPage={page=it},onClose={viewer=false})
    val receiptDao=remember(db){db.receipts()}
    val receipt by remember(document.id,receiptDao){receiptDao.observe(document.id)}.collectAsStateWithLifecycle(initialValue=null)
    val docCost=rememberCostDraft("document",document.id)
    val stockImports by remember(db){db.shopping().imports()}.collectAsStateWithLifecycle(emptyList())
    var stockImportOpen by rememberSaveable(document.id){mutableStateOf(false)}
    if(stockImportOpen)receipt?.let{fi.vladi.mynest.feature.stock.ReceiptStockDialog(db,it){stockImportOpen=false}}
    var receiptOpen by rememberSaveable(document.id){mutableStateOf(false)}
    var correctionOpen by rememberSaveable(document.id){mutableStateOf(false)}
    if(correctionOpen) ScanCorrection(document,store,page,onClose={correctionOpen=false}){image->
        val recognized=LocalOcr(context).recognize(image,ocrLanguage)
        check(recognized.isNotBlank())
        text=if(text.isBlank())recognized else text+"\\n\\n"+recognized
    }
    var savingReceipt by remember{mutableStateOf(false)}
    var receiptFailed by rememberSaveable{mutableStateOf(false)}
    if(receiptOpen){
        val config=Configuration(context.resources.configuration).apply{setLocale(Locale.forLanguageTag(ocrLanguage))}
        val localized=context.createConfigurationContext(config)
        val hints=remember(text,ocrLanguage){receiptHints(text,listOf(localized.getString(R.string.receipt_total),"TOTAL"),listOf(localized.getString(R.string.shop),"Merchant","Store"))}
        ReceiptEditor(document.id,receipt,hints,savingReceipt,receiptFailed,onClose={if(!savingReceipt)receiptOpen=false},onSave={record,lines,include->
            if(!savingReceipt){
                savingReceipt=true;receiptFailed=false
                scope.launch{
                    try{
                        db.withTransaction {
                            val latest=db.inventory().document(document.id) ?: error("Document deleted")
                            receiptDao.save(record,lines)
                            db.finance().setSourceIncluded("receipt:"+document.id,include)
                            db.inventory().updateDocument(latest.copy(category="receipt",recognizedText=text))
                        }
                        category="receipt";receiptOpen=false
                    }catch(e:CancellationException){throw e}catch(_:Exception){receiptFailed=true}
                    finally{savingReceipt=false}
                }
            }
        })
    }
    val valid=title.isNotBlank() && runCatching{parseIsoDate(expires)}.isSuccess
    if(confirm) ConfirmDelete({confirm=false}){confirm=false;onDelete()}
    if(chooseCategory) AlertDialog(onDismissRequest={chooseCategory=false},title={Text(stringResource(R.string.item_category))},text={LazyColumn{items(builtinCategories.entries.toList()){(id,res)->TextButton(onClick={category=id;chooseCategory=false}){Text(stringResource(res))}};item{TextButton(onClick={category="";chooseCategory=false}){Text(stringResource(R.string.custom_category))}}}},confirmButton={TextButton(onClick={chooseCategory=false}){Text(stringResource(R.string.back))}})
    if(chooseOcr) AlertDialog(onDismissRequest={chooseOcr=false},title={Text(stringResource(R.string.ocr_language))},text={LazyColumn{items(selectableOcrLanguages){lang->TextButton(onClick={ocrLanguage=lang.tag;chooseOcr=false}){Text(lang.label)}}}},confirmButton={TextButton(onClick={chooseOcr=false}){Text(stringResource(R.string.back))}})
    if(link) AlertDialog(onDismissRequest={link=false},title={Text(stringResource(R.string.link_document))},text={LazyColumn{items(assets){a->TextButton(onClick={onLink(a.id);link=false}){Text(a.title)}}}},confirmButton={TextButton(onClick={link=false}){Text(stringResource(R.string.back))}})
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item { Thumbnail(document,store,Modifier.fillMaxWidth().heightIn(min=140.dp,max=420.dp),page,1600) }
        item { OutlinedButton(onClick={viewer=true},enabled=(pageCount?:0)>0){Text(stringResource(R.string.open_document))} }
        if(document.mime=="application/pdf") item { Row { TextButton(onClick={page--},enabled=page>0&&!ocrBusy){Text("‹")};Text("${page+1} / ${pageCount?:0}");TextButton(onClick={page++},enabled=page+1<(pageCount?:0)&&!ocrBusy){Text("›")} } }
        item { Field(title,{title=it},R.string.item_title) }
        if(receipt==null)item{RecordCostFields(docCost,!busy&&!ocrBusy)}
        item { OutlinedButton(onClick={chooseCategory=true},modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.item_category)+": "+categoryLabel)};if(category !in builtinCategories)Field(category,{category=it},R.string.custom_category) }
        item { Field(tags,{tags=it},R.string.tags) }
        item { Field(expires,{expires=it},R.string.expiry_date);Text("YYYY-MM-DD") }
        item {
            OutlinedButton(onClick={chooseOcr=true},enabled=!ocrBusy&&!downloading){Text(stringResource(R.string.ocr_language)+": "+languages.first{it.tag==ocrLanguage}.label)}
            if(!modelReady && !bundledReviewOcrOnly){
                Text(stringResource(R.string.ocr_model_notice),style=MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled=!downloading&&!ocrBusy,onClick={
                    downloading=true;ocrFailed=false
                    scope.launch{
                        try{modelStore.download(ocrLanguage);modelReady=true}
                        catch(e:CancellationException){throw e}
                        catch(_:Exception){ocrFailed=true}
                        finally{downloading=false}
                    }
                }){Text(stringResource(R.string.ocr_model_download))}
            }
            if(downloading)LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(enabled=modelReady&&!downloading&&!busy&&!ocrBusy&&(pageCount?:0)>0,onClick={
                ocrBusy=true;ocrFailed=false
                scope.launch {
                    try {
                        val image=store.preview(document,page,2400)
                        try {
                            val recognized=LocalOcr(context).recognize(image,ocrLanguage)
                            if(recognized.isBlank()) ocrFailed=true
                            else text=if(text.isBlank()) recognized else text+"\n\n"+recognized
                        } finally { image.recycle() }
                    } catch(e:CancellationException){throw e}
                    catch(_:Exception){ocrFailed=true}
                    catch(_:LinkageError){ocrFailed=true}
                    finally{ocrBusy=false}
                }
            }){Text(stringResource(R.string.recognize_text))}
            OutlinedButton(onClick={correctionOpen=true},enabled=modelReady&&!downloading&&!busy&&!ocrBusy&&(pageCount?:0)>0){Text(stringResource(R.string.correct_scan))}
            if(ocrBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(ocrFailed) Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
        }
        item { Field(text,{text=it},R.string.recognized_text,true) }
        item { OutlinedButton(onClick={receiptOpen=true},enabled=!busy&&!ocrBusy){Text(stringResource(R.string.receipt_category)+" · "+stringResource(R.string.edit))} }
        if(receipt!=null)item{val imported=stockImports.any{it.documentId==document.id||it.documentHash==document.sha256};OutlinedButton(onClick={stockImportOpen=true},enabled=!imported&&!busy&&!ocrBusy){Text(stringResource(if(imported)R.string.s_receipt_imported else R.string.s_from_receipt))}}
        item {
            val updated = if(valid) document.copy(title=title.trim(),category=category.trim(),tags=tags.trim(),expiresOn=parseIsoDate(expires)?.toString().orEmpty(),recognizedText=text) else null
            Button(enabled=updated!=null&&!busy&&!ocrBusy&&(receipt!=null||docCost.value!=null),onClick={updated?.let{onSave(it,docCost.value.takeIf{receipt==null})}}){Text(stringResource(R.string.save))}
            OutlinedButton(enabled=updated!=null&&!busy&&!ocrBusy&&text.isNotBlank()&&(receipt!=null||docCost.value!=null),onClick={
                updated?.let {
                    val config=Configuration(context.resources.configuration).apply{setLocale(Locale.forLanguageTag(ocrLanguage))}
                    val localized=context.createConfigurationContext(config)
                    val hints=plateHints(text,localized.getString(R.string.model),localized.getString(R.string.serial))
                    onCreateAsset(it,hints,docCost.value.takeIf{receipt==null})
                }
            }){Text(stringResource(R.string.asset_from_text))}
        }
        item { OutlinedButton(onClick={link=true},enabled=!busy){Text(stringResource(R.string.link_document))} }
        item { ShareDocumentButton(document,store,enabled=!busy) }
        item { OutlinedButton(onClick=onExport,enabled=!busy){Text(stringResource(R.string.export_document))} }
        item { OutlinedButton(onClick={confirm=true},enabled=!busy){Text(stringResource(R.string.delete))} }
        item { TextButton(onClick=onBack){Text(stringResource(R.string.back))} }
    }
}

@Composable private fun Thumbnail(document:NestDocument,store:DocumentStore,modifier:Modifier,page:Int=0,size:Int=240) {
    val bitmap by produceState<Bitmap?>(null,document.id,page,size) {
        value=null
        try { value=store.preview(document,page,size) } catch(e:CancellationException){throw e} catch(_:Exception){ }
    }
    val image=bitmap
    if(image!=null) Image(image.asImageBitmap(),document.title,modifier,contentScale=ContentScale.Fit)
    else Surface(modifier,color=MaterialTheme.colorScheme.surfaceVariant){Box(Modifier.padding(8.dp)){Text(if(document.mime=="application/pdf")"PDF" else stringResource(R.string.preview_unavailable))}}
}
@Composable private fun ConfirmDelete(dismiss:()->Unit,confirm:()->Unit) {
    AlertDialog(onDismissRequest=dismiss,title={Text(stringResource(R.string.delete))},text={Text(stringResource(R.string.confirm_delete))},
        confirmButton={TextButton(onClick=confirm){Text(stringResource(R.string.delete))}},dismissButton={TextButton(onClick=dismiss){Text(stringResource(R.string.back))}})
}

private val documentCategories = linkedMapOf(
    "photo" to R.string.photo_category, "receipt" to R.string.receipt_category,
    "warranty" to R.string.warranty, "manual" to R.string.manual_category,
    "insurance" to R.string.insurance_category, "transport" to R.string.transport,
    "contract" to R.string.contract_category, "invoice" to R.string.invoice_category,
    "asset" to R.string.assets, "other" to R.string.other_category
)
