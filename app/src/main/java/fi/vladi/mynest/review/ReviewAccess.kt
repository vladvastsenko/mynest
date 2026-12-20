package fi.vladi.mynest.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import fi.vladi.mynest.BuildConfig
import fi.vladi.mynest.R
import java.security.MessageDigest

internal object ReviewCode {
    private val digestPattern = Regex("[0-9a-f]{64}")
    private val codePattern = Regex("[A-Za-z0-9]{24,64}")
    val configured: Boolean get() = digestPattern.matches(BuildConfig.REVIEW_CODE_SHA256)

    fun accepts(code: String, expected: String = BuildConfig.REVIEW_CODE_SHA256): Boolean {
        if (!digestPattern.matches(expected) || !codePattern.matches(code)) return false
        val expectedBytes = ByteArray(32) { expected.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val value = code.toByteArray(Charsets.US_ASCII)
        return try {
            MessageDigest.isEqual(expectedBytes, MessageDigest.getInstance("SHA-256").digest(value))
        } finally {
            value.fill(0)
        }
    }
}

@Composable
internal fun ReviewCodeDialog(onDismiss: () -> Unit, onAccepted: () -> Unit) {
    // Do not save an access code to saved-instance state or persistent storage.
    var code by remember { mutableStateOf("") }
    var denied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.review_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.review_sample_notice))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.take(64); denied = false },
                    singleLine = true,
                    modifier = Modifier.testTag("review_code_input"),
                    label = { Text(stringResource(R.string.review_code)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    isError = denied,
                )
                if (denied) Text(
                    stringResource(R.string.review_code_invalid),
                    modifier = Modifier.testTag("review_code_invalid"),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = code.isNotBlank(),
                modifier = Modifier.testTag("review_code_confirm"),
                onClick = {
                    val accepted = ReviewCode.accepts(code.trim())
                    code = ""
                    if (accepted) onAccepted() else denied = true
                },
            ) { Text(stringResource(R.string.continue_action)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.back)) } },
    )
}
