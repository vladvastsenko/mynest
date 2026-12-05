package fi.vladi.mynest

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fi.vladi.mynest.core.*
import fi.vladi.mynest.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.util.Locale
import java.util.Currency

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = SettingsRepository(applicationContext)
        setContent {
            val settings by prefs.values.collectAsStateWithLifecycle(initialValue = null)
            val s = settings
            val dark = when(s?.theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            val scope = rememberCoroutineScope()
            MaterialTheme(colorScheme = if(dark) darkColorScheme(primary = Color(0xFFA8CBB4), background = Color(0xFF202923), surface = Color(0xFF29342D)) else lightColorScheme(primary = Color(0xFF466F59), background = Color(0xFFF7F4ED), surface = Color.White, onBackground = Color(0xFF30493C))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if(s == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    else if(!s.onboarded) LanguagePicker(suggestedLanguage(Locale.getDefault().language)) { tag ->
                        scope.launch { prefs.finishOnboarding(); changeLanguage(tag) }
                    }
                    else NestHome(s, prefs, ::changeLanguage)
                }
            }
        }
    }
    private fun changeLanguage(tag: String) { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }
}

private data class Section(val id: String, val title: Int, val icon: ImageVector, val color: Long)
private val sections = listOf(
    Section("assets", R.string.assets, Icons.Outlined.Home, 0xFFE0EADE),
    Section("transport", R.string.transport, Icons.Outlined.DirectionsCar, 0xFFDCE7F2),
    Section("supplies", R.string.supplies, Icons.Outlined.Inventory2, 0xFFF5E8D0),
    Section("care", R.string.home_care, Icons.Outlined.Build, 0xFFEBE1F2),
    Section("documents", R.string.documents, Icons.Outlined.Description, 0xFFDCECE8),
    Section("shopping", R.string.shopping, Icons.Outlined.ShoppingBasket, 0xFFF5E1D7),
    Section("expenses", R.string.expenses, Icons.Outlined.AccountBalanceWallet, 0xFFE9EDD6),
    Section("calendar", R.string.calendar, Icons.Outlined.CalendarToday, 0xFFE1E6F4),
    Section("settings", R.string.settings, Icons.Outlined.Settings, 0xFFE7E9EB)
)
@Composable private fun LanguagePicker(initial: String, onChoose: (String) -> Unit) {
    var selected by rememberSaveable { mutableStateOf(initial) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp)) {
        Text(stringResource(R.string.choose_language), style = MaterialTheme.typography.headlineSmall)
        LazyColumn(Modifier.weight(1f)) {
            items(languages) { language ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected == language.tag, { selected = language.tag })
                    Text(language.label)
                }
            }
        }
        Button(onClick = { onChoose(selected) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.continue_action)) }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun NestHome(settings: Settings, prefs: SettingsRepository, changeLanguage: (String) -> Unit) {
    var route by rememberSaveable { mutableStateOf("home") }
    var query by rememberSaveable { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val dao by produceState<HouseholdDao?>(null, context) {
        value = withContext(Dispatchers.IO) { NestDatabase.get(context).households() }
    }
    val household by produceState<Household?>(null, dao) { dao?.observe()?.collect { value = it } }
    val scope = rememberCoroutineScope()
    androidx.activity.compose.BackHandler(route != "home") { route = "home" }
    if (route == "language") { LanguagePicker(suggestedLanguage(Locale.getDefault().language)) { changeLanguage(it); route = "settings" }; return }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { if(route != "home") TopAppBar(title = { Text(stringResource(sections.firstOrNull { it.id == route }?.title ?: R.string.scan)) }, navigationIcon = { IconButton({ route = "home" }) { Icon(Icons.Outlined.ArrowBack, stringResource(R.string.back)) } }) }
    ) { padding ->
        if(route == "home") {
            val hello = stringResource(when(greeting(LocalTime.now().hour)) { Greeting.MORNING -> R.string.morning; Greeting.AFTERNOON -> R.string.afternoon; Greeting.EVENING -> R.string.evening })
            val sectionLabels = sections.map { it to stringResource(it.title) }
            LazyVerticalGrid(columns = GridCells.Adaptive(105.dp), modifier = Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if(household?.displayName.isNullOrBlank()) hello else "$hello, ${household?.displayName}!", style = MaterialTheme.typography.headlineMedium)
                        Text(stringResource(R.string.tagline))
                        OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.search)) }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.upcoming), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.no_events))
                            }
                        }
                        Button(onClick = { route = "scan" }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Icon(Icons.Outlined.QrCodeScanner, null); Spacer(Modifier.width(10.dp)); Text(stringResource(R.string.scan)) }
                        Text(stringResource(R.string.my_home), style = MaterialTheme.typography.titleLarge)
                    }
                }
                items(sectionLabels.filter { it.second.contains(query, ignoreCase = true) }, key = { it.first.id }) { (section,label) ->
                    val tile = if(isSystemInDarkTheme() || settings.theme == "dark") MaterialTheme.colorScheme.surfaceVariant else Color(section.color.toInt())
                    Card(onClick = { route = section.id }, colors = CardDefaults.cardColors(containerColor = tile), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.fillMaxWidth().heightIn(min = 106.dp).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                            Icon(section.icon, null, Modifier.size(32.dp), tint = if(settings.theme == "dark" || (settings.theme == "system" && isSystemInDarkTheme())) MaterialTheme.colorScheme.onSurface else Color(0xFF30493C))
                            Text(label, style = MaterialTheme.typography.labelLarge, color = if(settings.theme == "dark" || (settings.theme == "system" && isSystemInDarkTheme())) MaterialTheme.colorScheme.onSurface else Color(0xFF30493C))
                        }
                    }
                }
            }
        } else if(route == "settings") {
            var name by rememberSaveable(household?.displayName) { mutableStateOf(household?.displayName.orEmpty()) }
            var country by rememberSaveable(settings.country) { mutableStateOf(settings.country.ifBlank { Locale.getDefault().country }) }
            var currency by rememberSaveable(settings.currency) { mutableStateOf(settings.currency.ifBlank { runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrDefault("EUR") }) }
            var units by rememberSaveable(settings.units) { mutableStateOf(settings.units) }
            val validRegion = country.uppercase(Locale.ROOT) in Locale.getISOCountries() && runCatching { Currency.getInstance(currency.uppercase(Locale.ROOT)) }.isSuccess
            LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                item { OutlinedTextField(country, { country = it }, label = { Text(stringResource(R.string.country) + " (ISO)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(currency, { currency = it }, label = { Text(stringResource(R.string.currency) + " (ISO)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { Text(stringResource(R.string.units)); Row { FilterChip(units == "metric", { units = "metric" }, { Text(stringResource(R.string.metric)) }); Spacer(Modifier.width(8.dp)); FilterChip(units == "imperial", { units = "imperial" }, { Text(stringResource(R.string.imperial)) }) } }
                item { Button(enabled = dao != null && validRegion, onClick = { scope.launch { dao?.save(Household(displayName = name.trim())); prefs.saveRegional(country.uppercase(Locale.ROOT), currency.uppercase(Locale.ROOT), units) } }) { Text(stringResource(R.string.save)) } }
                item { OutlinedButton({ route = "language" }) { Text(stringResource(R.string.language)) } }
                item { Text(stringResource(R.string.theme)) }
                items(listOf("system" to R.string.system, "light" to R.string.light, "dark" to R.string.dark)) { (value,label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(settings.theme == value, { scope.launch { prefs.setTheme(value) } }); Text(stringResource(label)) }
                }
                item { Text(stringResource(R.string.local_only), style = MaterialTheme.typography.bodyMedium) }
            }
        } else Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.later)) }
    }
}
