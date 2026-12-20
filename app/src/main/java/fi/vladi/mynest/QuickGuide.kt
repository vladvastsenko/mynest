package fi.vladi.mynest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

private val guideLanguages = setOf(
    "bg", "cs", "da", "de", "el", "en", "es", "et", "fi", "fr", "hr", "hu",
    "it", "lt", "lv", "nb", "nl", "pl", "pt", "ro", "sk", "sl", "sv", "uk",
)

internal fun fullGuideUrl(language: String): String {
    val directory = when (language) {
        "ru" -> ""
        "no" -> "nb/"
        in guideLanguages -> "$language/"
        else -> "en/"
    }
    return "https://vladi.fi/mynest/guide/$directory"
}

@Composable
internal fun QuickGuide(modifier: Modifier = Modifier) {
    val language = LocalConfiguration.current.locales[0].language
    val url = fullGuideUrl(language)
    val uriHandler = LocalUriHandler.current
    var openFailed by rememberSaveable(url) { mutableStateOf(false) }
    LazyColumn(
        modifier.fillMaxSize().testTag("mynest-guide-list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(
                stringResource(R.string.help_guide_body),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag("mynest-guide-body"),
            )
        }
        item {
            OutlinedButton(
                onClick = {
                    openFailed = try {
                        uriHandler.openUri(url)
                        false
                    } catch (_: IllegalArgumentException) {
                        true
                    } catch (_: android.content.ActivityNotFoundException) {
                        true
                    } catch (_: SecurityException) {
                        true
                    }
                },
                modifier = Modifier.testTag("mynest-guide-online"),
            ) { Text(stringResource(R.string.help_guide_online)) }
            if (openFailed) SelectionContainer { Text(url) }
        }
    }
}
