package fi.vladi.mynest.data
import android.content.Context
import fi.vladi.mynest.core.DashboardLayout
import fi.vladi.mynest.core.dashboardSections
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
private val Context.settingsStore by preferencesDataStore("settings")
data class Settings(val theme: String = "system", val onboarded: Boolean = false, val country: String = "", val currency: String = "", val units: String = "metric", val dashboard: DashboardLayout = DashboardLayout())
class SettingsRepository(private val context: Context) {
    private val theme = stringPreferencesKey("theme")
    private val onboarded = booleanPreferencesKey("onboarded")
    private val country = stringPreferencesKey("country")
    private val currency = stringPreferencesKey("currency")
    private val units = stringPreferencesKey("units")
    private val order = stringPreferencesKey("dashboard_order")
    private val hidden = stringSetPreferencesKey("dashboard_hidden")
    val values = context.settingsStore.data.map { Settings(it[theme] ?: "system", it[onboarded] ?: false, it[country] ?: "", it[currency] ?: "", it[units] ?: "metric", DashboardLayout(it[order]?.split(",") ?: dashboardSections, it[hidden] ?: emptySet()).normalized()) }
    suspend fun saveDashboard(layout: DashboardLayout) {
        val value = layout.normalized()
        context.settingsStore.edit { it[order] = value.order.joinToString(","); it[hidden] = value.hidden }
    }
    suspend fun restore(value: Settings) {
        val dashboard=value.dashboard.normalized()
        context.settingsStore.edit {
            it[theme]=value.theme;it[onboarded]=value.onboarded;it[country]=value.country;it[currency]=value.currency;it[units]=value.units
            it[order]=dashboard.order.joinToString(",");it[hidden]=dashboard.hidden
        }
    }
    suspend fun finishOnboarding() { context.settingsStore.edit { it[onboarded] = true } }
    suspend fun setTheme(value: String) { context.settingsStore.edit { it[theme] = value } }
    suspend fun saveRegional(countryCode: String, currencyCode: String, unitSystem: String) {
        context.settingsStore.edit { it[country] = countryCode; it[currency] = currencyCode; it[units] = unitSystem }
    }
}
