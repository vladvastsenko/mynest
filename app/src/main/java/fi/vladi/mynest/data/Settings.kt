package fi.vladi.mynest.data
import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
private val Context.settingsStore by preferencesDataStore("settings")
data class Settings(val theme: String = "system", val onboarded: Boolean = false, val country: String = "", val currency: String = "", val units: String = "metric")
class SettingsRepository(private val context: Context) {
    private val theme = stringPreferencesKey("theme")
    private val onboarded = booleanPreferencesKey("onboarded")
    private val country = stringPreferencesKey("country")
    private val currency = stringPreferencesKey("currency")
    private val units = stringPreferencesKey("units")
    val values = context.settingsStore.data.map { Settings(it[theme] ?: "system", it[onboarded] ?: false, it[country] ?: "", it[currency] ?: "", it[units] ?: "metric") }
    suspend fun finishOnboarding() { context.settingsStore.edit { it[onboarded] = true } }
    suspend fun setTheme(value: String) { context.settingsStore.edit { it[theme] = value } }
    suspend fun saveRegional(countryCode: String, currencyCode: String, unitSystem: String) {
        context.settingsStore.edit { it[country] = countryCode; it[currency] = currencyCode; it[units] = unitSystem }
    }
}
