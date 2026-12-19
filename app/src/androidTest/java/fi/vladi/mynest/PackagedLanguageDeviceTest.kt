package fi.vladi.mynest

import android.util.Log
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import fi.vladi.mynest.data.SettingsRepository
import fi.vladi.mynest.monetization.hasInternet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PackagedLanguageDeviceTest {
    @get:Rule val compose = createEmptyComposeRule()

    private data class LocaleExample(
        val code: String, val settings: String, val language: String, val pickerTitle: String,
        val proceed: String, val home: String, val search: String
    )

    // Pinned from the known 0.7.7 locale source; never resolve these via the app at runtime.
    private val examples = listOf(
        LocaleExample("en", "Settings", "Language", "Choose your language", "Continue", "My home", "Search"),
        LocaleExample("fi", "Asetukset", "Kieli", "Valitse kieli", "Jatka", "Kotini", "Haku"),
        LocaleExample("ru", "Настройки", "Язык", "Выберите язык", "Продолжить", "Мой дом", "Поиск"),
        LocaleExample("et", "Seaded", "Keel", "Vali keel", "Jätka", "Minu kodu", "Otsing"),
        LocaleExample("sv", "Inställningar", "Språk", "Välj språk", "Fortsätt", "Mitt hem", "Sök"),
        LocaleExample("nb", "Innstillinger", "Språk", "Velg språk", "Fortsett", "Mitt hjem", "Søk"),
        LocaleExample("da", "Indstillinger", "Sprog", "Vælg sprog", "Fortsæt", "Mit hjem", "Søg"),
        LocaleExample("de", "Einstellungen", "Sprache", "Sprache wählen", "Weiter", "Mein Zuhause", "Suche"),
        LocaleExample("fr", "Paramètres", "Langue", "Choisissez la langue", "Continuer", "Mon foyer", "Rechercher"),
        LocaleExample("es", "Ajustes", "Idioma", "Elige el idioma", "Continuar", "Mi hogar", "Buscar"),
        LocaleExample("it", "Impostazioni", "Lingua", "Scegli la lingua", "Continua", "La mia casa", "Cerca"),
        LocaleExample("pl", "Ustawienia", "Język", "Wybierz język", "Kontynuuj", "Mój dom", "Szukaj"),
        LocaleExample("lt", "Nustatymai", "Kalba", "Pasirinkite kalbą", "Tęsti", "Mano namai", "Paieška"),
        LocaleExample("lv", "Iestatījumi", "Valoda", "Izvēlies valodu", "Turpināt", "Manas mājas", "Meklēt"),
        LocaleExample("nl", "Instellingen", "Taal", "Kies je taal", "Doorgaan", "Mijn huis", "Zoeken"),
        LocaleExample("pt", "Definições", "Idioma", "Escolha o idioma", "Continuar", "A minha casa", "Pesquisar"),
        LocaleExample("cs", "Nastavení", "Jazyk", "Vyberte jazyk", "Pokračovat", "Můj domov", "Hledat"),
        LocaleExample("sk", "Nastavenia", "Jazyk", "Vyberte jazyk", "Pokračovať", "Môj domov", "Hľadať"),
        LocaleExample("hu", "Beállítások", "Nyelv", "Válasszon nyelvet", "Folytatás", "Otthonom", "Keresés"),
        LocaleExample("ro", "Setări", "Limbă", "Alege limba", "Continuă", "Casa mea", "Caută"),
        LocaleExample("bg", "Настройки", "Език", "Изберете език", "Продължи", "Моят дом", "Търсене"),
        LocaleExample("hr", "Postavke", "Jezik", "Odaberite jezik", "Nastavi", "Moj dom", "Pretraži"),
        LocaleExample("sl", "Nastavitve", "Jezik", "Izberite jezik", "Nadaljuj", "Moj dom", "Iskanje"),
        LocaleExample("el", "Ρυθμίσεις", "Γλώσσα", "Επιλέξτε γλώσσα", "Συνέχεια", "Το σπίτι μου", "Αναζήτηση"),
        LocaleExample("uk", "Налаштування", "Мова", "Виберіть мову", "Продовжити", "Мій дім", "Пошук"),
    )

    @OptIn(ExperimentalTestApi::class)
    @Test fun everyPickerLanguageWorksOfflineInSettingsAndHome() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertFalse("Expected an offline emulator", hasInternet(context))
        runBlocking { SettingsRepository(context).finishOnboarding() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitFor(hasTestTag("start_local_trial"), "offline trial")
            compose.onNodeWithTag("start_local_trial").performScrollTo().performClick()
            waitFor(hasTestTag("household_content"), "home")
            var current = examples.first()
            for (next in examples.drop(1) + examples.first()) {
                try {
                    val settings = hasTestTag("mynest-nav-settings") and hasText(current.settings)
                    waitFor(settings, "settings navigation")
                    compose.onNode(settings).performClick()
                    languageButton(current).performClick()
                    waitFor(hasText(current.pickerTitle), "picker title")
                    compose.onNodeWithTag("mynest-language-selector").performClick()
                    compose.onNodeWithTag("mynest-language-${next.code}").performScrollTo().performClick()
                    compose.onNodeWithTag("mynest-language-continue").assert(hasText(current.proceed)).performClick()
                    waitFor(hasTestTag("mynest-nav-settings") and hasText(next.settings), "translated settings navigation")
                    languageButton(next).assertExists()
                    val guideTitle = when (next.code) {
                        "ru" -> "Краткая инструкция"
                        "en" -> "Quick guide"
                        "fi" -> "Pikaopas"
                        else -> null
                    }
                    val guideEntry = hasTestTag("mynest-guide-settings")
                    compose.onNodeWithTag("mynest-settings-list").performScrollToNode(guideEntry)
                    compose.onNode(guideEntry).also { node ->
                        guideTitle?.let { node.assert(hasText(it)) }
                    }.performClick()
                    compose.onNodeWithTag("mynest-guide-body").assertExists()
                    if (next.code == "ru") {
                        compose.onNodeWithTag("mynest-guide-body").assert(hasText("Сфотографируйте чек", substring = true))
                    }
                    if (next.code == "en") {
                        compose.onNodeWithTag("mynest-guide-body").assert(hasText("Photograph a receipt", substring = true))
                    }
                    compose.onNodeWithTag("mynest-guide-list").performScrollToNode(hasTestTag("mynest-guide-online"))
                    compose.onNodeWithTag("mynest-guide-online").assertHasClickAction()
                    if (next.code == "ru") {
                        compose.onNodeWithTag("mynest-guide-online").assert(hasText("Полная инструкция на сайте"))
                    }
                    compose.onNodeWithTag("mynest-guide-back").performClick()
                    waitFor(hasTestTag("mynest-settings-list"), "settings after closing guide")

                    val home = hasTestTag("mynest-home-nav") and hasText(next.home)
                    waitFor(home, "translated home navigation")
                    compose.onNode(home).performClick()
                    waitFor(hasText(next.search), "translated home search field")
                    Log.i("MyNestLocaleTest", "PASS ${next.code}: Settings, language picker and Home")
                    current = next
                } catch (failure: Throwable) {
                    throw AssertionError("MyNest locale check ${current.code} -> ${next.code}", failure)
                }
            }
            scenario.recreate()
            waitFor(hasTestTag("mynest-nav-settings") and hasText(current.settings), "locale after Activity recreation")
            assertFalse(hasInternet(context))
        }
    }

    @OptIn(ExperimentalTestApi::class)
    private fun languageButton(expected: LocaleExample): SemanticsNodeInteraction {
        val list = hasTestTag("mynest-settings-list")
        waitFor(list, "Settings list")
        val tag = hasTestTag("mynest-language-settings")
        compose.onNode(list).performScrollToNode(tag)
        return compose.onNode(tag).assert(hasText(expected.language))
    }

    private fun waitFor(matcher: SemanticsMatcher, step: String) {
        try {
            compose.waitUntil(20_000L) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        } catch (failure: Throwable) {
            throw AssertionError("Missing ${step}: ${matcher.description}", failure)
        }
    }
}
