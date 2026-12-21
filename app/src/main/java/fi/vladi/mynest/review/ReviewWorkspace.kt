package fi.vladi.mynest.review

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.room.withTransaction
import fi.vladi.mynest.R
import fi.vladi.mynest.data.*
import fi.vladi.mynest.feature.care.ExpenseOverview
import fi.vladi.mynest.feature.finance.IncomeScreen
import fi.vladi.mynest.feature.finance.LocalExpenseCurrency
import fi.vladi.mynest.feature.finance.LocalExpenseDb
import fi.vladi.mynest.feature.inventory.InventoryScreen
import fi.vladi.mynest.feature.security.SecretField
import fi.vladi.mynest.feature.stock.ShoppingScreen
import fi.vladi.mynest.feature.stock.StockScreen
import fi.vladi.mynest.feature.transport.TransportScreen
import fi.vladi.mynest.monetization.LocalPremiumUi
import fi.vladi.mynest.monetization.PremiumUi
import fi.vladi.mynest.nestThemeColors
import fi.vladi.mynest.security.BackupSettings
import fi.vladi.mynest.security.BackupStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.time.LocalDate

// Neither the real household registry nor NestDatabase.get() is used in this workspace.
internal fun newReviewDatabase(context: Context): NestDatabase =
    Room.inMemoryDatabaseBuilder(context.applicationContext, NestDatabase::class.java).build()

internal suspend fun seedReviewDatabase(context: Context, db: NestDatabase) {
    val sample = context.getString(R.string.review_sample_home)
    val today = LocalDate.now()
    val product = StockProduct(id = "review-stock", title = "$sample · 01", unit = "kg", minimum = "3")
    val asset = Asset(id = "review-asset", title = "$sample · 02", priceMinor = 1200, purchased = today.toString())
    db.withTransaction {
        db.households().save(Household(displayName = sample))
        db.stock().saveProduct(product)
        db.stock().receive(StockBatch(productId = product.id, received = today.minusDays(8).toString(), quantity = "6"))
        db.stock().consume(product.id, "1", today.minusDays(6).toString())
        db.stock().consume(product.id, "2", today.minusDays(3).toString())
        db.shopping().save(ShoppingItem(title = product.title, quantity = "1", unit = product.unit, productId = product.id))
        db.shopping().insertPurchase(ConfirmedPurchase("review-purchase-1", product.title, today.minusDays(7).toString(), "1", product.unit))
        db.shopping().insertPurchase(ConfirmedPurchase("review-purchase-2", product.title, today.toString(), "2", product.unit))
        db.inventory().saveAsset(asset)
        db.transport().saveVehicle(Vehicle(id = "review-vehicle", title = "$sample · 03"))
        db.finance().save(ManualExpense(id = "review-expense", title = "$sample · 04", date = today.minusMonths(1).toString(), currency = "EUR", minor = 1490, category = "shopping"))
        db.incomes().save(Income(title = "$sample · 05", date = today.toString(), currency = "EUR", minor = 7900))
    }
    // Generated sample for bundled offline OCR; contains no real merchant or customer.
    val bitmap = Bitmap.createBitmap(640, 380, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 34f }
        listOf("SAMPLE MARKET", today.toString(), "Sample product     EUR 14.90", "TOTAL                   EUR 14.90").forEachIndexed { index, text ->
            canvas.drawText(text, 28f, 62f * (index + 1), paint)
        }
        val bytes = ByteArrayOutputStream().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            out.toByteArray()
        }
        try {
            DocumentStore(context, db).importBytes(bytes, context.getString(R.string.receipt_category), asset.id)
        } finally {
            bytes.fill(0)
        }
    } finally {
        bitmap.recycle()
    }
}

private data class SampleHome(val db: NestDatabase, val name: String)
private val reviewTools = listOf(
    "stock" to R.string.supplies, "shopping" to R.string.shopping,
    "expenses" to R.string.expenses, "income" to R.string.income,
    "assets" to R.string.assets, "transport" to R.string.transport,
    "documents" to R.string.documents, "scan" to R.string.scan,
    "backup" to R.string.sec_title, "households" to R.string.premium_homes,
    "themes" to R.string.premium_themes,
)

@Composable
internal fun ReviewWorkspace(onExit: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val fallbackName = stringResource(R.string.review_sample_home)
    val homes = remember(context) { mutableStateListOf(SampleHome(newReviewDatabase(context), fallbackName)) }
    val initial = homes.first().db
    DisposableEffect(homes) {
        onDispose { homes.forEach { runCatching { it.db.close() } } }
    }
    var initialized by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(initial) {
        try {
            seedReviewDatabase(context, initial)
            initialized = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    var index by remember { mutableIntStateOf(0) }
    var route by remember { mutableStateOf("") }
    var linkedId by remember { mutableStateOf("") }
    var theme by remember { mutableStateOf("system") }
    val home = homes[index]
    val reviewSchedule = remember(context, home.db) { ReviewBackupSchedule(context, home.db) }
    DisposableEffect(reviewSchedule) { onDispose { reviewSchedule.close() } }
    BackHandler { if (route.isBlank()) onExit() else { route = ""; linkedId = "" } }
    MaterialTheme(colorScheme = nestThemeColors(theme)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(stringResource(R.string.review_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("review_workspace"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (route.isNotBlank()) TextButton(onClick = { route = ""; linkedId = "" }, modifier = Modifier.testTag("review_back")) { Text(stringResource(R.string.back)) }
                        TextButton(onClick = onExit, modifier = Modifier.testTag("review_exit")) { Text(stringResource(R.string.review_exit)) }
                    }
                }
                HorizontalDivider()
                if (!initialized) {
                    if (failed) Text(stringResource(R.string.operation_failed), Modifier.padding(16.dp))
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    val body = Modifier.weight(1f)
                    // UI-only capability for this separate workspace; never a purchased entitlement.
                    CompositionLocalProvider(
                        LocalPremiumUi provides PremiumUi(true, {}),
                        LocalExpenseDb provides home.db,
                        LocalExpenseCurrency provides "EUR",
                    ) {
                        key(home.db, route, linkedId) {
                            when (route) {
                                "stock" -> StockScreen(home.db, body, linkedId)
                                "shopping" -> ShoppingScreen(home.db, body, linkedId,
                                    onStock = { linkedId = it; route = "stock" },
                                    onDocument = { linkedId = it; route = "documents" })
                                "expenses" -> ExpenseOverview(home.db, "EUR", body, linkedId) { target, id ->
                                    if (target in reviewTools.map { it.first }) { linkedId = id; route = target }
                                }
                                "income" -> IncomeScreen(home.db, "EUR", body)
                                "assets", "documents", "scan" -> InventoryScreen(home.db, route, "EUR", body, linkedId, bundledReviewOcrOnly = true)
                                "transport" -> TransportScreen(home.db, "EUR", body) { linkedId = it; route = "documents" }
                                "backup" -> ReviewBackup(home.db, reviewSchedule, body)
                                "themes" -> Column(body.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("system" to R.string.system, "ocean" to R.string.theme_ocean, "sand" to R.string.theme_sand, "lavender" to R.string.theme_lavender).forEach { (kind, label) ->
                                        FilterChip(selected = theme == kind, onClick = { theme = kind }, label = { Text(stringResource(label)) })
                                    }
                                }
                                "households" -> LazyColumn(body.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                                    items(homes.indices.toList()) { i ->
                                        FilterChip(selected = i == index, onClick = { index = i; linkedId = "" }, label = { Text(homes[i].name) })
                                    }
                                    item {
                                        Button(enabled = homes.size < 5, onClick = {
                                            homes.add(SampleHome(newReviewDatabase(context), fallbackName + " · " + (homes.size + 1)))
                                            index = homes.lastIndex
                                        }, modifier = Modifier.testTag("review_add_household")) {
                                            Text("+ " + stringResource(R.string.premium_homes))
                                        }
                                    }
                                }
                                else -> LazyColumn(body.fillMaxWidth().testTag("review_tool_list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    item { Text(stringResource(R.string.review_sample_notice)); Text(home.name, style = MaterialTheme.typography.titleMedium) }
                                    items(reviewTools) { (id, label) ->
                                        OutlinedButton(onClick = { route = id }, modifier = Modifier.fillMaxWidth().testTag("review_$id")) {
                                            Text(stringResource(label))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal class BoundedReviewBackup : ByteArrayOutputStream() {
    private val limit = 8 * 1024 * 1024
    override fun write(b: Int) { require(size() < limit); super.write(b) }
    override fun write(b: ByteArray, off: Int, len: Int) { require(len <= limit - size()); super.write(b, off, len) }
    fun clear() { buf.fill(0); reset() }
}

@Composable
private fun ReviewBackup(db: NestDatabase, schedule: ReviewBackupSchedule, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val language = fi.vladi.mynest.core.suggestedLanguage(LocalConfiguration.current.locales[0].language)
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var result by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scheduled by schedule.status.collectAsState()
    var folder by remember { mutableStateOf<Uri?>(null) }
    val chooseFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { choice ->
        if (choice != null) folder = choice
    }
    var days by remember { mutableIntStateOf(scheduled.days.takeIf { it != 0 } ?: 7) }
    val encrypted = remember(db) { mutableStateOf<ByteArray?>(null) }
    DisposableEffect(encrypted) { onDispose { encrypted.value?.fill(0); encrypted.value = null } }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.review_sample_notice))
        Column(Modifier.testTag("review_backup_password")) {
            SecretField(password, { password = it.take(256) }, R.string.sec_password, enabled = !busy)
        }
        Button(enabled = password.length in 4..256 && !busy, onClick = {
            val secret = password.toCharArray()
            password = ""
            busy = true; result = 0
            scope.launch {
                val temporary = BoundedReviewBackup()
                try {
                    BackupStore(context, db).exportTo(temporary, secret, BackupSettings(Settings(onboarded = true), language))
                    val bytes = temporary.toByteArray()
                    encrypted.value?.fill(0)
                    encrypted.value = bytes
                    result = R.string.sec_backup_done
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { result = R.string.operation_failed }
                finally { temporary.clear(); secret.fill('\u0000'); busy = false }
            }
        }, modifier = Modifier.testTag("review_create_backup")) { Text(stringResource(R.string.sec_create_backup)) }
        OutlinedButton(enabled = (encrypted.value != null || scheduled.ready) && password.length in 4..256 && !busy, onClick = {
            val bytes = schedule.copySample() ?: encrypted.value?.copyOf() ?: return@OutlinedButton
            val secret = password.toCharArray()
            password = ""
            busy = true; result = 0
            scope.launch {
                try {
                    BackupStore(context, db).restoreFrom(bytes.inputStream(), secret)
                    // Never apply the demonstration journal to the real SettingsRepository.
                    db.restoreJournal().clear()
                    result = R.string.sec_restore_done
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { result = R.string.operation_failed }
                finally { bytes.fill(0); secret.fill('\u0000'); busy = false }
            }
        }, modifier = Modifier.testTag("review_restore_backup")) { Text(stringResource(R.string.sec_restore)) }
        Text(stringResource(R.string.auto_backup_title), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(days == 1, { days = 1 }, { Text(stringResource(R.string.repeat_daily)) })
            FilterChip(days == 7, { days = 7 }, { Text(stringResource(R.string.repeat_weekly)) })
        }
        OutlinedButton(onClick = { chooseFolder.launch(null) }, enabled = !busy, modifier = Modifier.testTag("review_schedule_folder")) {
            Text(stringResource(R.string.auto_backup_folder))
        }
        if (folder != null) Text(folder?.lastPathSegment.orEmpty())
        OutlinedButton(enabled = password.length in 4..256 && !busy, onClick = {
            val secret = password.toCharArray()
            password = ""
            result = 0
            try {
                schedule.configure(days, secret, language, folder)
            } catch (_: Exception) {
                result = R.string.operation_failed
            } finally { secret.fill('\u0000') }
        }, modifier = Modifier.testTag("review_schedule_save")) { Text(stringResource(R.string.save)) }
        if (scheduled.days != 0) {
            OutlinedButton(onClick = {
                if (runCatching { schedule.runNow() }.isFailure) result = R.string.operation_failed
            }, enabled = !busy, modifier = Modifier.testTag("review_schedule_run")) {
                Text(stringResource(R.string.auto_backup_now))
            }
            TextButton(onClick = { schedule.stop() }, enabled = !busy, modifier = Modifier.testTag("review_schedule_stop")) {
                Text(stringResource(R.string.auto_backup_stop))
            }
            if (scheduled.ready) Text(stringResource(R.string.sec_backup_done), Modifier.testTag("review_schedule_complete"))
            if (scheduled.failed) Text(stringResource(R.string.sec_backup_failed), color = MaterialTheme.colorScheme.error)
        }
        ReviewRestartExercise(context, db, days)
        ReviewExternalExercise(context, db, days)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (result != 0) Text(stringResource(result), modifier = Modifier.testTag("review_backup_result"))
    }
}

@Composable
private fun ReviewRestartExercise(context: Context, db: NestDatabase, days: Int) {
    val runner = remember(context) { DurableReviewBackup(context) }
    val registry = remember(context) { ReviewPickerRegistry(context) }
    val scope = rememberCoroutineScope()
    var status by remember(runner) { mutableStateOf(runner.status()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableIntStateOf(0) }
    LaunchedEffect(runner) {
        while (true) {
            status = runner.status()
            delay(300)
        }
    }
    fun perform(block: suspend () -> Unit) {
        busy = true
        message = 0
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = R.string.operation_failed }
            finally {
                status = runner.status()
                busy = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { result ->
        val token = registry.consume(result)
        if (token != null) perform { runner.configure(days, token) }
        else if (result != null) message = R.string.review_picker_wrong_folder
    }
    HorizontalDivider()
    Text(stringResource(R.string.review_restart_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.review_restart_hint), style = MaterialTheme.typography.bodySmall)
    if (status.days == 0) {
        OutlinedButton(onClick = { runCatching { picker.launch(registry.begin()) }.onFailure { message = R.string.operation_failed } }, enabled = !busy,
            modifier = Modifier.testTag("review_restart_schedule")) { Text(stringResource(R.string.review_picker_choose)) }
    } else {
        Text(stringResource(if (status.days == 1) R.string.repeat_daily else R.string.repeat_weekly),
            Modifier.testTag("review_restart_status"))
        OutlinedButton(onClick = { perform { runner.runNow() } }, enabled = !busy,
            modifier = Modifier.testTag("review_restart_run")) { Text(stringResource(R.string.auto_backup_now)) }
        if (status.ready) {
            OutlinedButton(onClick = { perform { runner.restoreInto(db); message = R.string.sec_restore_done } },
                enabled = !busy, modifier = Modifier.testTag("review_restart_restore")) { Text(stringResource(R.string.sec_restore)) }
        }
        TextButton(onClick = { perform { runner.stop() } }, enabled = !busy,
            modifier = Modifier.testTag("review_restart_stop")) { Text(stringResource(R.string.auto_backup_stop)) }
        if (status.failed) Text(stringResource(R.string.sec_backup_failed), color = MaterialTheme.colorScheme.error)
    }
    if (message != 0) Text(stringResource(message), Modifier.testTag("review_restart_result"))
}

@Composable
private fun ReviewExternalExercise(context: Context, db: NestDatabase, days: Int) {
    val schedule = remember(context) { ReviewExternalSchedule(context) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var status by remember(schedule) { mutableStateOf(schedule.status()) }
    var token by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableIntStateOf(0) }
    fun perform(block: suspend () -> Unit) {
        busy = true
        message = 0
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = R.string.review_external_error }
            finally { status = schedule.status(); busy = false }
        }
    }
    LaunchedEffect(schedule) {
        runCatching { schedule.recover() }.onFailure {
            if (it is CancellationException) throw it
            message = R.string.review_external_error
        }
        while (true) { status = schedule.status(); delay(300) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = token
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && id != null && data != null && password == repeat) {
            val chars = password.toCharArray()
            password = ""
            repeat = ""
            token = null
            perform { try { schedule.configure(id, data, days, chars) } finally { chars.fill('\u0000') } }
        }
    }
    HorizontalDivider()
    Text(stringResource(R.string.review_external_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.review_external_hint), style = MaterialTheme.typography.bodySmall)
    if (status.days == 0) {
        val id = token
        if (id == null) {
            OutlinedButton(onClick = { token = AndroidReviewExternalLease.newToken() }, enabled = !busy,
                modifier = Modifier.testTag("review_external_begin")) { Text(stringResource(R.string.review_external_prepare)) }
        } else {
            val name = ReviewExternalFolder.folderName(id)
            Text(name, Modifier.testTag("review_external_name"))
            TextButton(onClick = { clipboard.setText(AnnotatedString(name)) }, enabled = !busy) {
                Text(stringResource(R.string.review_external_copy_name))
            }
            Column(Modifier.testTag("review_external_password")) {
                SecretField(password, { password = it.take(256) }, R.string.sec_password, enabled = !busy)
            }
            Column(Modifier.testTag("review_external_confirm")) {
                SecretField(repeat, { repeat = it.take(256) }, R.string.review_external_repeat, enabled = !busy)
            }
            OutlinedButton(onClick = {
                picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(
                    DocumentsContract.EXTRA_INITIAL_URI,
                    DocumentsContract.buildDocumentUri(ReviewExternalFolder.PROVIDER, "primary:Download")
                ))
            }, enabled = !busy && password.length in 4..256 && password == repeat,
                modifier = Modifier.testTag("review_external_picker")) { Text(stringResource(R.string.review_external_choose)) }
        }
    } else {
        Text(stringResource(if (status.days == 1) R.string.repeat_daily else R.string.repeat_weekly),
            Modifier.testTag("review_external_status"))
        OutlinedButton(onClick = { perform { schedule.runNow() } }, enabled = !busy,
            modifier = Modifier.testTag("review_external_run")) { Text(stringResource(R.string.auto_backup_now)) }
        if (status.ready) {
            OutlinedButton(onClick = { perform { schedule.restoreInto(db); message = R.string.sec_restore_done } },
                enabled = !busy, modifier = Modifier.testTag("review_external_restore")) { Text(stringResource(R.string.sec_restore)) }
        }
        TextButton(onClick = { perform { schedule.stop() } }, enabled = !busy,
            modifier = Modifier.testTag("review_external_stop")) { Text(stringResource(R.string.auto_backup_stop)) }
        if (status.failed) Text(stringResource(R.string.sec_backup_failed), color = MaterialTheme.colorScheme.error)
    }
    if (message != 0) Text(stringResource(message), Modifier.testTag("review_external_result"))
}
