package fi.vladi.mynest

import android.os.Bundle
import android.os.Build
import android.Manifest
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import android.provider.Settings.EXTRA_APP_PACKAGE
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.res.Resources
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.vladi.mynest.core.*
import fi.vladi.mynest.monetization.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import fi.vladi.mynest.data.*
import androidx.room.withTransaction
import fi.vladi.mynest.feature.inventory.InventoryScreen
import fi.vladi.mynest.feature.calendar.CalendarPanel
import fi.vladi.mynest.feature.transport.TransportScreen
import fi.vladi.mynest.feature.stock.StockScreen
import fi.vladi.mynest.feature.stock.ShoppingScreen
import fi.vladi.mynest.feature.care.CareScreen
import fi.vladi.mynest.feature.care.ExpenseOverview
import fi.vladi.mynest.feature.finance.IncomeScreen
import fi.vladi.mynest.feature.home.HomePaymentsScreen
import fi.vladi.mynest.feature.home.PetsScreen
import fi.vladi.mynest.feature.inventory.OcrModelSettings
import fi.vladi.mynest.feature.branding.LanguagePicker
import fi.vladi.mynest.feature.branding.WelcomeArtwork
import fi.vladi.mynest.feature.security.*
import fi.vladi.mynest.security.*
import android.os.SystemClock
import android.view.WindowManager
import android.app.KeyguardManager
import fi.vladi.mynest.reminders.WarrantyNotifications
import fi.vladi.mynest.review.ReviewCode
import fi.vladi.mynest.review.ReviewCodeDialog
import fi.vladi.mynest.review.ReviewWorkspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.LocalDate
import java.util.Locale
import java.util.Currency

@Composable
internal fun nestThemeColors(chosenTheme: String): ColorScheme {
    val dark = when(chosenTheme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    return when(chosenTheme){
    "ocean"->lightColorScheme(primary=Color(0xFF285F85),background=Color(0xFFEDF5FA),surface=Color.White,onBackground=Color(0xFF163B52))
    "sand"->lightColorScheme(primary=Color(0xFF895A2B),background=Color(0xFFFFF3DF),surface=Color.White,onBackground=Color(0xFF59402A))
    "lavender"->lightColorScheme(primary=Color(0xFF725091),background=Color(0xFFF5EFFA),surface=Color.White,onBackground=Color(0xFF403052))
    else->if(dark) darkColorScheme(primary = Color(0xFFA8CBB4), background = Color(0xFF202923), surface = Color(0xFF29342D)) else lightColorScheme(primary = Color(0xFF466F59), background = Color(0xFFF7F4ED), surface = Color.White, onBackground = Color(0xFF30493C))
    }
}

class MainActivity : AppCompatActivity() {
    private lateinit var appLock:AppLock
    private var locked by mutableStateOf(true)
    private var stoppedAt:Long?=null
    private val screenOff=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){if(intent.action==Intent.ACTION_SCREEN_OFF&&::appLock.isInitialized)lockNow()}}
    private var screenReceiverRegistered=false
    private lateinit var playAccess:PlayAccess
    private lateinit var ads:AdController
    private var calendarLaunch by mutableIntStateOf(0)
    private var stockLaunch by mutableIntStateOf(0)
    private var sharedFiles by mutableStateOf<List<Uri>>(emptyList())
    @Suppress("DEPRECATION")
    private fun consumeShare(intent:Intent?) {
        if(intent?.action !in listOf(Intent.ACTION_SEND,Intent.ACTION_SEND_MULTIPLE))return
        val uris=runCatching { if(intent?.action==Intent.ACTION_SEND_MULTIPLE)intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty() else listOfNotNull(intent?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)) }.getOrDefault(emptyList())
        val clip=intent?.clipData?.let{c->(0 until c.itemCount).mapNotNull{c.getItemAt(it).uri}}.orEmpty()
        sharedFiles=(sharedFiles+uris+clip).filter{it.scheme=="content"}.distinct().take(30)
        intent?.action=Intent.ACTION_MAIN
    }
    private var requestedHome by mutableStateOf("")
    private fun consumeCalendarIntent(intent:Intent?) { intent?.getStringExtra("open_home")?.let{if(validHomeId(it))requestedHome=it;intent.removeExtra("open_home")}; if(intent?.getBooleanExtra("open_stock",false)==true){intent.removeExtra("open_stock");stockLaunch++}; if(intent?.getBooleanExtra("open_calendar",false)==true){intent.removeExtra("open_calendar");calendarLaunch++} }
    override fun onNewIntent(intent:Intent) { super.onNewIntent(intent);setIntent(intent);consumeCalendarIntent(intent);consumeShare(intent) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appLock=AppLock(this);locked=appLock.enabled;updateSecureWindow()
        consumeCalendarIntent(intent)
        sharedFiles=savedInstanceState?.getStringArrayList("pending_share")?.map(Uri::parse).orEmpty()
        if(sharedFiles.isEmpty())consumeShare(intent)
        playAccess=PlayAccess(applicationContext)
        ads=AdController(this)
        androidx.core.content.ContextCompat.registerReceiver(this,screenOff,IntentFilter(Intent.ACTION_SCREEN_OFF),androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        screenReceiverRegistered=true
        val prefs = SettingsRepository(applicationContext)
        setContent {
            val access by playAccess.state.collectAsStateWithLifecycle()
            var showPlan by rememberSaveable{mutableStateOf(false)}
            var showAbout by rememberSaveable{mutableStateOf(false)}
            // Deliberately not saveable: a new process or Activity needs the code again.
            var reviewForm by remember { mutableStateOf(false) }
            var reviewing by remember { mutableStateOf(false) }
            val reviewActive = reviewing || reviewForm

            if (!reviewActive) LaunchedEffect(Unit){var lastRefresh=0L;var wasOnline=false;while(true){
                playAccess.tick();val online=hasInternet(applicationContext);val now=android.os.SystemClock.elapsedRealtime()
                if(online&&(!wasOnline||now-lastRefresh>=300_000)){playAccess.refresh();lastRefresh=now};wasOnline=online;delay(3000)
            }}
            DisposableEffect(reviewActive){val observer=LifecycleEventObserver{_,event->if(!reviewActive&&event==Lifecycle.Event.ON_RESUME)playAccess.refresh()};lifecycle.addObserver(observer);onDispose{lifecycle.removeObserver(observer)}}
            val settings by prefs.values.collectAsStateWithLifecycle(initialValue = null)
            val s = settings
            var profileError by remember{mutableStateOf(false)}
            var profileRetry by remember{mutableIntStateOf(0)}
            val profiles by produceState<ProfileSnapshot?>(null,profileRetry){
                profileError=false
                try{HomeProfiles.observe(applicationContext).collect{value=it}}catch(e:CancellationException){throw e}catch(_:Exception){profileError=true}
            }
            LaunchedEffect(requestedHome,profiles?.homes,reviewActive){
                if (reviewActive) return@LaunchedEffect
                val id=requestedHome
                if(id.isNotBlank()&&profiles!=null){try{if(profiles!!.homes.any{it.id==id})withContext(Dispatchers.IO){HomeProfiles.select(applicationContext,id)}}catch(e:CancellationException){throw e}catch(_:Exception){profileError=true}finally{requestedHome=""}}
            }
            var welcomeDone by rememberSaveable{mutableStateOf(false)}
            var welcomeDeadline by rememberSaveable{mutableLongStateOf(0L)}
            var savingLanguage by remember{mutableStateOf(false)}
            var welcomeName by remember{mutableStateOf("")}
            LaunchedEffect(s?.onboarded,welcomeDone,locked,profiles?.activeId){
                welcomeName=""
                if(s?.onboarded==true&&!welcomeDone&&!locked&&profiles!=null){
                    try{
                        welcomeName=withContext(Dispatchers.IO){
                            NestDatabase.get(applicationContext,profiles?.activeId?:PRIMARY_HOME).households().observe().first()?.displayName.orEmpty()
                        }
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){}
                    catch(_:LinkageError){}
                }
            }
            val hello=stringResource(when(greeting(LocalTime.now().hour)){
                Greeting.MORNING -> R.string.morning
                Greeting.AFTERNOON -> R.string.afternoon
                Greeting.EVENING -> R.string.evening
            })
            LaunchedEffect(s?.onboarded,welcomeDone){
                if(s?.onboarded==true&&!welcomeDone){
                    if(welcomeDeadline==0L)welcomeDeadline=SystemClock.elapsedRealtime()+WELCOME_MS
                    delay(welcomeRemaining(welcomeDeadline,SystemClock.elapsedRealtime()))
                    welcomeDone=true
                }
            }
            LaunchedEffect(access.mode,access.checked,access.error,access.pending,s?.onboarded,locked,welcomeDone,reviewActive){ads.enable(!reviewActive&&welcomeDone&&!locked&&allowAdRequests(access.mode,access.checked,access.error,access.pending,s?.onboarded==true))}

            val chosenTheme=effectiveTheme(s?.theme?:"system",access.mode==AccessMode.PREMIUM)
            val scope = rememberCoroutineScope()
            val colors = nestThemeColors(chosenTheme)
            MaterialTheme(colorScheme=colors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if(profileError) Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),verticalArrangement=Arrangement.Center){Text(stringResource(R.string.database_unavailable));Button(onClick={profileRetry++}){Text(stringResource(R.string.retry))};var reset by remember{mutableStateOf(false)};TextButton(onClick={reset=true}){Text(stringResource(R.string.sec_delete_all))};if(reset)DeleteDataDialog(this@MainActivity){reset=false}}
                    else if(s == null||profiles==null) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){CircularProgressIndicator()}
                    else if(!s.onboarded&&!locked) LanguagePicker(suggestedLanguage(Locale.getDefault().language),firstRun=true,busy=savingLanguage) { tag ->
                        savingLanguage=true
                        scope.launch {
                            try{
                                welcomeDone=true
                                prefs.finishOnboarding()
                                changeLanguage(tag)
                            }
                            finally{savingLanguage=false}
                        }
                    }
                    else if(s.onboarded&&!welcomeDone) WelcomeArtwork(if(locked||welcomeName.isBlank()) hello else "$hello, $welcomeName!")
                    else if(locked) UnlockScreen(this@MainActivity,appLock){locked=false;updateSecureWindow()}
                    else if (reviewing) CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                        ReviewWorkspace { reviewing = false }
                    }
                    else {
                        if(access.mode!=AccessMode.FREE_OFFLINE)CompositionLocalProvider(LocalPremiumUi provides PremiumUi(access.mode==AccessMode.PREMIUM,{showPlan=true})){key(profiles!!.activeId){NestHome(s,prefs,::changeLanguage,calendarLaunch,stockLaunch,sharedFiles,access,ads,{showPlan=true},appLock,this@MainActivity,::updateSecureWindow,{lockNow()},profiles!!,{calendarLaunch=0;stockLaunch=0},onAbout={showAbout=true}){sharedFiles=emptyList()}}}
                        if (reviewForm) ReviewCodeDialog(onDismiss = { reviewForm = false }, onAccepted = {
                            reviewForm = false
                            showPlan = false
                            reviewing = true
                        })
                        else if (showAbout) AlertDialog(
                            onDismissRequest = { showAbout = false },
                            title = { Text(stringResource(R.string.about_mynest)) },
                            text = { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("MyNest ${BuildConfig.VERSION_NAME}")
                                if (ReviewCode.configured) TextButton(
                                    onClick = { showAbout = false; reviewForm = true },
                                    modifier = Modifier.testTag("review_open"),
                                ) { Text(stringResource(R.string.review_title)) }
                            } },
                            confirmButton = { TextButton(onClick = { showAbout = false }) { Text(stringResource(R.string.back)) } },
                        )
                        else if(access.mode==AccessMode.FREE_OFFLINE||showPlan)AccessScreen(this@MainActivity,access,playAccess,ads,access.mode==AccessMode.FREE_OFFLINE,appLock::authenticateTester,
                            onAbout = { showAbout = true }
                        ){showPlan=false}
                    }
                }
            }
        }
    }
    private fun updateSecureWindow(){if(appLock.enabled||locked)window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)}
    private fun lockNow(){appLock.cancelAuthentication();if(appLock.enabled){locked=true;ads.enable(false);updateSecureWindow()}}
    override fun onStop(){stoppedAt=SystemClock.elapsedRealtime();if(::appLock.isInitialized&&shouldAutoLock(appLock.enabled,getSystemService(KeyguardManager::class.java).isKeyguardLocked,0))lockNow();super.onStop()}
    override fun onResume(){super.onResume();if(::appLock.isInitialized&&shouldAutoLock(appLock.enabled,false,stoppedAt?.let{SystemClock.elapsedRealtime()-it}?:0))lockNow();stoppedAt=null}
    override fun onDestroy(){if(::appLock.isInitialized)appLock.cancelAuthentication();if(screenReceiverRegistered){unregisterReceiver(screenOff);screenReceiverRegistered=false};if(::ads.isInitialized)ads.enable(false);if(::playAccess.isInitialized)playAccess.close();super.onDestroy()}
    override fun onSaveInstanceState(outState:Bundle){outState.putStringArrayList("pending_share",ArrayList(sharedFiles.map{it.toString()}));super.onSaveInstanceState(outState)}
    private fun changeLanguage(tag: String) { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }
}

private data class Section(val id: String, val title: Int, val icon: ImageVector, val color: Long, val artwork: Int? = null)
@Composable private fun SectionArtwork(section: Section, size: Dp) {
    val artwork = section.artwork
    if (artwork != null) {
        Image(painter = painterResource(artwork), contentDescription = null,
            modifier = Modifier.size(size), contentScale = ContentScale.Fit)
    } else {
        Icon(section.icon, contentDescription = null, modifier = Modifier.size(size))
    }
}

private val sections = listOf(
    Section("medicine", R.string.med_cabinet, Icons.Outlined.MedicalServices, 0xFFF3DFE4, R.drawable.ic_mynest_medicine),
    Section("assets", R.string.assets, Icons.Outlined.Home, 0xFFE0EADE, R.drawable.ic_mynest_assets),
    Section("transport", R.string.transport, Icons.Outlined.DirectionsCar, 0xFFDCE7F2, R.drawable.ic_mynest_transport),
    Section("supplies", R.string.supplies, Icons.Outlined.Inventory2, 0xFFF5E8D0, R.drawable.ic_mynest_supplies),
    Section("care", R.string.home_care, Icons.Outlined.Build, 0xFFEBE1F2, R.drawable.ic_mynest_care),
    Section("documents", R.string.documents, Icons.Outlined.Description, 0xFFDCECE8, R.drawable.ic_mynest_documents),
    Section("shopping", R.string.shopping, Icons.Outlined.ShoppingBasket, 0xFFF5E1D7, R.drawable.ic_mynest_shopping),
    Section("expenses", R.string.expenses, Icons.Outlined.AccountBalanceWallet, 0xFFE9EDD6, R.drawable.ic_mynest_expenses),
    Section("income", R.string.income, Icons.Outlined.AccountBalanceWallet, 0xFFE1E6F4, R.drawable.ic_mynest_income),
    Section("utilities", R.string.h_utilities, Icons.Outlined.ElectricBolt, 0xFFE2E9F1, R.drawable.ic_mynest_utilities),
    Section("subscriptions", R.string.h_subscriptions, Icons.Outlined.ReceiptLong, 0xFFF0E3CA, R.drawable.ic_mynest_subscriptions),
    Section("pets", R.string.h_pets, Icons.Outlined.Pets, 0xFFEADDE3, R.drawable.ic_mynest_pets),
    Section("settings", R.string.settings, Icons.Outlined.Settings, 0xFFE7E9EB)
)
private sealed interface DatabaseUi {
    data object Loading : DatabaseUi
    data object Failed : DatabaseUi
    data class Ready(val db: NestDatabase, val dao: HouseholdDao, val household: Household?) : DatabaseUi
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun NestHome(settings: Settings, prefs: SettingsRepository, changeLanguage: (String) -> Unit, calendarLaunch:Int,stockLaunch:Int,sharedFiles:List<Uri>,access:AccessState,ads:AdController,onPlan:()->Unit,appLock:AppLock,activity:AppCompatActivity,onSecurityChanged:()->Unit,onLock:()->Unit,profiles:ProfileSnapshot,onManualHomeChange:()->Unit,onAbout:()->Unit,clearShare:()->Unit) {
    var route by rememberSaveable { mutableStateOf("home") }
    var query by rememberSaveable { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var retry by remember { mutableIntStateOf(0) }
    var restoreNotice by remember{mutableStateOf(false)}
    val database by produceState<DatabaseUi>(DatabaseUi.Loading, context, retry) {
        value = DatabaseUi.Loading
        try {
            val db = withContext(Dispatchers.IO) { NestDatabase.get(context,profiles.activeId) }
            applyRestoreJournal(context,db,prefs,changeLanguage,profiles.activeId)
            val dao = db.households()
            dao.observe().collect { value = DatabaseUi.Ready(db, dao, it) }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { value = DatabaseUi.Failed }
        catch (_: LinkageError) { value = DatabaseUi.Failed }
    }
    val ready = database as? DatabaseUi.Ready
    if (ready == null) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
            if (database == DatabaseUi.Loading) CircularProgressIndicator()
            else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.database_unavailable), textAlign = TextAlign.Center)
                Button(onClick = { retry++ }) { Text(stringResource(R.string.retry)) }
                var reset by remember{mutableStateOf(false)}
                TextButton(onClick={reset=true}){Text(stringResource(R.string.sec_delete_all))}
                if(reset)DeleteDataDialog(activity){reset=false}
            }
        }
        return
    }
    if(restoreNotice)AlertDialog(onDismissRequest={restoreNotice=false},title={Text(stringResource(R.string.sec_restore_done))},confirmButton={TextButton(onClick={restoreNotice=false}){Text(stringResource(R.string.continue_action))}})
    val dao = ready.dao
    val household = ready.household
    val inventory = remember(ready.db){ready.db.inventory()}
    val allAssets by remember(inventory){inventory.assets()}.collectAsStateWithLifecycle(emptyList())
    val warranties by remember(inventory){inventory.allWarranties()}.collectAsStateWithLifecycle(emptyList())
    val calendarEntries by remember(ready.db){ready.db.calendarEntriesFlow()}.collectAsStateWithLifecycle(emptyList())
    val allDocuments by remember(inventory){inventory.documents()}.collectAsStateWithLifecycle(emptyList())
    val allVehicles by remember(ready.db){ready.db.transport().vehicles()}.collectAsStateWithLifecycle(emptyList())
    val allProducts by remember(ready.db){ready.db.stock().products()}.collectAsStateWithLifecycle(emptyList())
    val allCare by remember(ready.db){ready.db.care().plans()}.collectAsStateWithLifecycle(emptyList())
    val allExpenses by remember(ready.db){ready.db.expenseEntriesFlow()}.collectAsStateWithLifecycle(emptyList())
    val allIncomes by remember(ready.db){ready.db.incomes().observe()}.collectAsStateWithLifecycle(emptyList())
    val homePayments by remember(ready.db){ready.db.home().payments()}.collectAsStateWithLifecycle(emptyList())
    val homePets by remember(ready.db){ready.db.home().pets()}.collectAsStateWithLifecycle(emptyList())
    val medicines by remember(ready.db){ready.db.medicine().observe()}.collectAsStateWithLifecycle(emptyList())
    val homeLinks=homeRecordLinks(homePayments,homePets)+("medicine" to medicines.map{it.id to it.title})
    val allShopping by remember(ready.db){ready.db.shopping().items()}.collectAsStateWithLifecycle(emptyList())
    var linkedRecord by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(calendarLaunch){if(calendarLaunch>0){route="calendar";linkedRecord=""}}
    LaunchedEffect(stockLaunch){if(stockLaunch>0){route="supplies";linkedRecord=""}}
    val stockBatches by remember(ready.db){ready.db.stock().batches()}.collectAsStateWithLifecycle(emptyList())
    val lowStock=lowStockIds(allProducts,stockBatches)
    LaunchedEffect(lowStock){WarrantyNotifications.schedule(context)}
    var calendarError by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(calendarEntries) {
        runCatching { WarrantyNotifications.schedule(context) }
        try { WarrantyNotifications.check(context) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }
    val activityContext = androidx.compose.ui.platform.LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) WarrantyNotifications.schedule(context)
    }
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var shareError by rememberSaveable { mutableStateOf(false) }
    if(sharedFiles.isNotEmpty()){
        AlertDialog(onDismissRequest={if(!importing)clearShare()},title={Text(stringResource(R.string.import_document))},text={
            Column{Text(stringResource(R.string.documents)+": "+sharedFiles.size);if(importing)LinearProgressIndicator(Modifier.fillMaxWidth())}
        },confirmButton={TextButton(enabled=!importing,onClick={
            importing=true;shareError=false
            scope.launch {
                try{
                    val store=DocumentStore(context,ready.db)
                    var last=""
                    for(uri in sharedFiles) {
                        try{last=store.import(uri)}catch(e:CancellationException){throw e}catch(_:Exception){shareError=true}
                    }
                    route="documents";linkedRecord=last;clearShare()
                }finally{importing=false}
            }
        }){Text(stringResource(R.string.save))}},dismissButton={TextButton(onClick=clearShare,enabled=!importing){Text(stringResource(R.string.back))}})
    }
    if(shareError)AlertDialog(onDismissRequest={shareError=false},title={Text(stringResource(R.string.operation_failed))},confirmButton={TextButton(onClick={shareError=false}){Text(stringResource(R.string.back))}})
    val openNotifications:()->Unit = {
        if (Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else activityContext.startActivity(Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE,context.packageName))
    }
    var linkReturnRoute by rememberSaveable{mutableStateOf("calendar")}
    val goBack = { val previous = route; route = if (linkedRecord.isNotBlank()) linkReturnRoute else if (route == "dashboard" || route == "language" || route == "privacy" || route == "guide" || route=="security") "settings" else "home";linkedRecord=""; if(route=="home"&&previous!="home"&&access.mode==AccessMode.FREE_ONLINE) ads.returnedHome() }
    androidx.activity.compose.BackHandler(route != "home", onBack = goBack)
    if (route == "language") { LanguagePicker(suggestedLanguage(Locale.getDefault().language)) { route = "settings"; changeLanguage(it) }; return }
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val navSections = sections.filter { it.id in setOf("income", "expenses", "settings") && it.id !in settings.dashboard.hidden }
    val openRoute: (String) -> Unit = { val previous=route;route = it; query = ""; linkedRecord="";if(it=="home"&&previous!="home"&&access.mode==AccessMode.FREE_ONLINE)ads.returnedHome() }
    val openRecord: (String,String) -> Unit = { module,id -> linkReturnRoute=route;route=module;linkedRecord=id;query="" }
    val saveEvent: (NestEvent,RecordCost?)->Unit = { value,cost -> scope.launch { try { ready.db.withTransaction{ready.db.calendar().save(value);cost?.let{ready.db.saveRecordCost("calendar",value.id,"calendar",value.id,value.title,it)}};calendarError=false;ads.completedAction();if(value.reminders.isNotBlank() && Build.VERSION.SDK_INT>=33 && androidx.core.content.ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) } catch(e:CancellationException){throw e} catch(_:Exception){calendarError=true} } }
    val deleteEvent: (String)->Unit = { id -> scope.launch { try { ready.db.calendar().delete(id);calendarError=false } catch(e:CancellationException){throw e} catch(_:Exception){calendarError=true} } }
    CompositionLocalProvider(fi.vladi.mynest.feature.finance.LocalExpenseDb provides ready.db,fi.vladi.mynest.feature.finance.LocalExpenseCurrency provides settings.currency.ifBlank{"EUR"}) {
    Row(Modifier.fillMaxSize().safeDrawingPadding()) {
        if (wide) NavigationRail {
            NavigationRailItem(modifier = Modifier.testTag("mynest-home-nav"), selected = route == "home", onClick = { openRoute("home") }, icon = { Icon(Icons.Outlined.Home, null) }, label = { Text(stringResource(R.string.my_home)) })
            navSections.forEach { section ->
                NavigationRailItem(modifier = Modifier.testTag("mynest-nav-${section.id}"), selected = route == section.id, onClick = { openRoute(section.id) }, icon = { SectionArtwork(section, 26.dp) }, label = { Text(stringResource(section.title), maxLines = 2) })
            }
        }
    Scaffold(
        modifier = Modifier.weight(1f).testTag("household_content"),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { if (!wide) NavigationBar {
            NavigationBarItem(modifier = Modifier.testTag("mynest-home-nav"), selected = route == "home", onClick = { openRoute("home") }, icon = { Icon(Icons.Outlined.Home, null) }, label = { Text(stringResource(R.string.my_home), maxLines = 2) })
            navSections.forEach { section -> NavigationBarItem(modifier = Modifier.testTag("mynest-nav-${section.id}"), selected = route == section.id, onClick = { openRoute(section.id) }, icon = { SectionArtwork(section, 26.dp) }, label = { Text(stringResource(section.title), maxLines = 2) }) }
        } },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { if(route != "home") TopAppBar(title = { Text(stringResource(sections.firstOrNull { it.id == route }?.title ?: if (route == "dashboard") R.string.dashboard_settings else if(route=="guide") R.string.help_guide_title else if(route=="privacy") R.string.privacy_title else if(route=="security") R.string.sec_title else if(route=="calendar") R.string.calendar else if(route=="profiles")R.string.premium_homes else R.string.scan)) }, navigationIcon = { IconButton(goBack, modifier = if (route == "guide") Modifier.testTag("mynest-guide-back") else Modifier) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } },actions={CrownButton(access,onClick=onPlan)}) }
    ) { padding ->
        if(route == "home") {
            val sectionLabels = settings.dashboard.order.filterNot { it in settings.dashboard.hidden }.mapNotNull { id -> sections.find { it.id == id } }.map { it to stringResource(it.title) }
            LazyVerticalGrid(columns = GridCells.Adaptive(if (wide) 155.dp else 112.dp), modifier = Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f)){Text(stringResource(R.string.tagline));TextButton(onClick={route="profiles"}){Text(profiles.active.title.ifBlank{stringResource(R.string.my_home)}+" ▾")}}
                            CrownButton(access,onClick=onPlan)
                        }
                        if(BuildConfig.DEBUG) OutlinedButton(onClick=onPlan,modifier=Modifier.fillMaxWidth()){
                            Text(stringResource(R.string.qa_title)+" · "+when(access.testPlan){TestPlan.REAL->"Google Play";TestPlan.FREE->"Free";TestPlan.PREMIUM->"Premium"})
                        }
                        OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.search)) }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if(calendarError)Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)
                        CalendarPanel(calendarEntries,allAssets,allDocuments,saveEvent,deleteEvent,openRecord,compact=true,onNotifications=openNotifications,vehicles=allVehicles,products=allProducts,carePlans=allCare,expenses=allExpenses,shoppingItems=allShopping,incomes=allIncomes,homeLinks=homeLinks)
                        Button(onClick = { route = "scan" }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Icon(Icons.Outlined.QrCodeScanner, null); Spacer(Modifier.width(10.dp)); Text(stringResource(R.string.scan)) }
                        Text(stringResource(R.string.my_home), style = MaterialTheme.typography.titleLarge)
                    }
                }
                if(access.mode==AccessMode.FREE_ONLINE) item(span={GridItemSpan(maxLineSpan)}){HomeBanner(ads)}
                items(sectionLabels.filter { it.second.contains(query, ignoreCase = true) }, key = { it.first.id }) { (section,label) ->
                    val tile = if(settings.theme == "dark" || (settings.theme == "system" && isSystemInDarkTheme())) MaterialTheme.colorScheme.surfaceVariant else Color(section.color.toInt())
                    Card(onClick = { openRoute(section.id) }, colors = CardDefaults.cardColors(containerColor = tile), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.fillMaxWidth().heightIn(min = 116.dp).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                            SectionArtwork(section, if (wide) 64.dp else 56.dp)
                            Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge, color = if(settings.theme == "dark" || (settings.theme == "system" && isSystemInDarkTheme())) MaterialTheme.colorScheme.onSurface else Color(0xFF30493C))
                        }
                    }
                }
            }
        } else if (route == "calendar") {
            LazyColumn(Modifier.padding(padding).fillMaxSize(),contentPadding=PaddingValues(16.dp)) {
                if(calendarError)item{Text(stringResource(R.string.operation_failed),color=MaterialTheme.colorScheme.error)}
                item { CalendarPanel(calendarEntries,allAssets,allDocuments,saveEvent,deleteEvent,openRecord,onNotifications=openNotifications,vehicles=allVehicles,products=allProducts,carePlans=allCare,expenses=allExpenses,shoppingItems=allShopping,incomes=allIncomes,homeLinks=homeLinks,initialRecord=linkedRecord) }
            }
        } else if (route=="profiles") {
            fi.vladi.mynest.feature.home.HomeProfilesScreen(context,profiles,Modifier.padding(padding),onManualHomeChange)
        } else if (route == "medicine") {
            key(route,linkedRecord){fi.vladi.mynest.feature.medicine.MedicineScreen(ready.db,Modifier.padding(padding),linkedRecord,openNotifications)}
        } else if (route == "utilities" || route=="subscriptions") {
            key(route,linkedRecord){HomePaymentsScreen(ready.db,route,settings.currency.ifBlank{"EUR"},Modifier.padding(padding),linkedRecord,access,onPlan)}
        } else if(route=="pets") {
            key(route,linkedRecord){PetsScreen(ready.db,Modifier.padding(padding),linkedRecord)}
        } else if (route == "income") {
            key(route,linkedRecord){IncomeScreen(ready.db,settings.currency.ifBlank{"EUR"},Modifier.padding(padding),linkedRecord,ads::completedAction)}
        } else if (route == "expenses") {
            key(route,linkedRecord){ExpenseOverview(ready.db,settings.currency.ifBlank{"EUR"},Modifier.padding(padding),linkedRecord,ads::completedAction,openRecord)}
        } else if (route == "care") {
            key(route,linkedRecord){CareScreen(ready.db,settings.currency.ifBlank{"EUR"},Modifier.padding(padding),linkedRecord,openRecord)}
        } else if (route == "shopping") {
            key(route,linkedRecord){ShoppingScreen(ready.db,Modifier.padding(padding),linkedRecord,onStock={id->openRecord("supplies",id)},onDocument={id->openRecord("documents",id)})}
        } else if (route == "supplies") {
            key(route,linkedRecord){StockScreen(ready.db,Modifier.padding(padding),linkedRecord,ads::completedAction)}
        } else if (route == "transport") {
            key(route,linkedRecord){TransportScreen(ready.db,settings.currency.ifBlank{"EUR"},Modifier.padding(padding),linkedRecord){id->openRecord("documents",id)}}
        } else if (route in setOf("assets", "documents", "scan")) {
            key(route,linkedRecord) { InventoryScreen(ready.db, route, settings.currency.ifBlank { "EUR" }, Modifier.padding(padding),linkedRecord) }
        } else if(route == "settings") {
            var name by rememberSaveable { mutableStateOf("") }
            var nameEdited by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(household?.displayName) { if (!nameEdited) name = household?.displayName.orEmpty() }
            val systemLocale = Resources.getSystem().configuration.locales[0]
            var country by rememberSaveable(settings.country) { mutableStateOf(settings.country.ifBlank { systemLocale.country }) }
            var currency by rememberSaveable(settings.currency) { mutableStateOf(settings.currency.ifBlank { runCatching { Currency.getInstance(systemLocale).currencyCode }.getOrDefault("EUR") }) }
            var units by rememberSaveable(settings.units) { mutableStateOf(settings.units) }
            var writeFailed by rememberSaveable { mutableStateOf(false) }
            var saving by remember { mutableStateOf(false) }
            val validRegion = (country.isBlank() || country.trim().uppercase(Locale.ROOT) in Locale.getISOCountries()) && runCatching { Currency.getInstance(currency.trim().uppercase(Locale.ROOT)) }.isSuccess
            LazyColumn(Modifier.padding(padding).fillMaxSize().testTag("mynest-settings-list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if(BuildConfig.DEBUG)item{OutlinedButton(onClick=onPlan,modifier=Modifier.fillMaxWidth()){Text(stringResource(R.string.qa_title)+" · "+access.testPlan.name)}}
                item { OutlinedTextField(name, { name = it; nameEdited = true }, label = { Text(stringResource(R.string.name)) }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                item { OutlinedTextField(country, { country = it }, label = { Text(stringResource(R.string.country) + " (ISO)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(currency, { currency = it }, label = { Text(stringResource(R.string.currency) + " (ISO)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { Text(stringResource(R.string.units)); Row { FilterChip(units == "metric", { units = "metric" }, { Text(stringResource(R.string.metric)) }); Spacer(Modifier.width(8.dp)); FilterChip(units == "imperial", { units = "imperial" }, { Text(stringResource(R.string.imperial)) }) } }
                item {
                    Button(enabled = validRegion && !saving, onClick = {
                        saving = true
                        writeFailed = false
                        scope.launch {
                            try {
                                dao.save(Household(displayName = name.trim()))
                                prefs.saveRegional(country.trim().uppercase(Locale.ROOT), currency.trim().uppercase(Locale.ROOT), units)
                                nameEdited = false
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { writeFailed = true }
                            finally { saving = false }
                        }
                    }) { Text(stringResource(R.string.save)) }
                    if (writeFailed) Text(stringResource(R.string.save_failed), color = MaterialTheme.colorScheme.error)
                }
                item { OutlinedButton({ route = "profiles" }) { Text(stringResource(R.string.premium_homes)) } }
                item { OutlinedButton({ route = "dashboard" }) { Text(stringResource(R.string.dashboard_settings)) } }
                item { OutlinedButton({ route = "language" }, modifier=Modifier.testTag("mynest-language-settings")) { Text(stringResource(R.string.language)) } }
                item { Text(stringResource(R.string.theme)) }
                items(listOf("system" to R.string.system, "light" to R.string.light, "dark" to R.string.dark)) { (value,label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(settings.theme == value, { scope.launch { prefs.setTheme(value) } }); Text(stringResource(label)) }
                }
                item { Text(stringResource(R.string.premium_themes));
                    listOf("ocean" to R.string.theme_ocean,"sand" to R.string.theme_sand,"lavender" to R.string.theme_lavender).forEach{(value,label)->
                        Row(verticalAlignment=Alignment.CenterVertically){RadioButton(settings.theme==value&&access.mode==AccessMode.PREMIUM,{if(access.mode==AccessMode.PREMIUM)scope.launch{prefs.setTheme(value)}else onPlan()});Text(stringResource(label)+if(access.mode==AccessMode.PREMIUM)"" else " · Premium")}
                    }
                }
                item { OutlinedButton(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else activityContext.startActivity(Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE,context.packageName))
                }) { Text(stringResource(R.string.notification_settings)) } }
                item { OcrModelSettings() }
                item { OutlinedButton(onClick={route="security"}){Text(stringResource(R.string.sec_title))} }
                item { PremiumStatusCard(access,onClick=onPlan) }
                item { Text(stringResource(R.string.privacy_household), style = MaterialTheme.typography.bodyMedium) }
                item { OutlinedButton(onClick={route="privacy"}){Text(stringResource(R.string.privacy_title))} }
                item { OutlinedButton(onClick={openRoute("guide")}, modifier=Modifier.testTag("mynest-guide-settings")) { Text(stringResource(R.string.help_guide_title)) } }
                item { OutlinedButton(onClick=onAbout, modifier=Modifier.testTag("mynest-about-settings")) { Text(stringResource(R.string.about_mynest)) } }
                if (access.mode == AccessMode.FREE_ONLINE && ads.privacyRequired) item {
                    OutlinedButton(
                        onClick = { ads.privacy() },
                        modifier = Modifier.fillMaxWidth().testTag("mynest-ad-privacy-options")
                    ) { Text(stringResource(R.string.ad_privacy)) }
                }
                item {
                    val uriHandler = LocalUriHandler.current
                    var openFailed by remember { mutableStateOf(false) }
                    val developerUrl = "https://vladi.fi/"
                    TextButton(
                        onClick = { openFailed = runCatching { uriHandler.openUri(developerUrl) }.isFailure },
                        modifier = Modifier.fillMaxWidth().testTag("mynest-developer-website")
                    ) {
                        Text(
                            "VLADI Mobile Tools & Vision · vladi.fi",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (openFailed) SelectionContainer { Text(developerUrl) }
                }
            }
        } else if (route == "guide") {
            QuickGuide(Modifier.padding(padding))
        } else if (route == "security") {
            SecurityScreen(activity,ready.db,prefs,appLock,Modifier.padding(padding),onSecurityChanged,onLock,profiles.activeId){restoreNotice=true;route="settings";linkedRecord="";retry++}
        } else if (route == "privacy") {
            LazyColumn(Modifier.padding(padding).fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                item { Text(stringResource(R.string.privacy_title),style=MaterialTheme.typography.headlineSmall) }
                if (access.mode == AccessMode.FREE_ONLINE && ads.privacyRequired) item {
                    OutlinedButton(
                        onClick = { ads.privacy() },
                        modifier = Modifier.fillMaxWidth().testTag("mynest-ad-privacy-options")
                    ) { Text(stringResource(R.string.ad_privacy)) }
                }
                item { Text(stringResource(R.string.privacy_household)); Text(stringResource(R.string.privacy_ads));Text(stringResource(R.string.ocr_model_notice)) }
                item { Text(stringResource(R.string.privacy_permissions)) }
                item { Text(stringResource(R.string.privacy_delete)) }
                item { OutlinedButton(onClick={route="security"}){Text(stringResource(R.string.sec_title))} }
                if (BuildConfig.PRIVACY_POLICY_URL.isNotEmpty()) item {
                    val uriHandler = LocalUriHandler.current
                    var openFailed by remember { mutableStateOf(false) }
                    val policyUrl = BuildConfig.PRIVACY_POLICY_URL
                    OutlinedButton(onClick = {
                        openFailed = runCatching { uriHandler.openUri(policyUrl) }.isFailure
                    }) { Text(stringResource(R.string.privacy_title)) }
                    if (openFailed) SelectionContainer { Text(policyUrl) }
                } else item { Text("vladi.fi") }
            }
        } else if (route == "dashboard") {
            DashboardSettings(settings.dashboard, Modifier.padding(padding)) { layout -> scope.launch { prefs.saveDashboard(layout); route = "settings" } }
        } else Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.later)) }
    }
}
    }
}

@Composable private fun DashboardSettings(saved: DashboardLayout, modifier: Modifier, onSave: (DashboardLayout) -> Unit) {
    var order by rememberSaveable { mutableStateOf(ArrayList(saved.order)) }
    var hidden by rememberSaveable { mutableStateOf(ArrayList(saved.hidden)) }
    val layout = DashboardLayout(order, hidden.toSet()).normalized()
    fun change(value: DashboardLayout) { order = ArrayList(value.order); hidden = ArrayList(value.hidden) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(layout.order, key = { it }) { id ->
            val section = sections.first { it.id == id }
            val index = layout.order.indexOf(id)
            Card {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionArtwork(section, 32.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(section.title), modifier = Modifier.weight(1f))
                        Switch(checked = id !in layout.hidden, onCheckedChange = { change(layout.visible(id, it)) }, enabled = id != "settings")
                    }
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        IconButton(onClick = { change(layout.moved(id, -1)) }, enabled = index > 0) { Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.move_up)) }
                        IconButton(onClick = { change(layout.moved(id, 1)) }, enabled = index < layout.order.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.move_down)) }
                    }
                }
            }
        }
        item { OutlinedButton(onClick = { change(DashboardLayout()) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.reset_layout)) } }
        item { Button(onClick = { onSave(layout) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) } }
    }
}
