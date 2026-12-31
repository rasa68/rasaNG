package com.v2ray.ang.ui.mobile.server

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.ConfirmDialog
import com.v2ray.ang.ui.mobile.compose.FormTextField
import java.util.Locale

internal object DialModeHelper {
    const val DECOY_AUTO_PREFIX = "Decoy222.auto."
    private const val MAX_DOMAIN_LENGTH = 253
    private const val MAX_LABEL_LENGTH = 63

    /**
     * Normalizes a user-supplied decoy domain into `Decoy222.auto.<domain>`, or returns null
     * when the input is not a valid domain hostname (matching xray-core's `decoy.validName` rules).
     */
    fun formatCustomDecoyDomain(rawInput: String): String? {
        var host = rawInput.trim()
        if (host.isEmpty()) return null

        if (host.startsWith(DECOY_AUTO_PREFIX, ignoreCase = true)) {
            host = host.substring(DECOY_AUTO_PREFIX.length)
        }
        host = when {
            host.startsWith("https://", ignoreCase = true) -> host.substring(8)
            host.startsWith("http://", ignoreCase = true) -> host.substring(7)
            else -> host
        }
        val pathIndex = host.indexOfFirst { it == '/' || it == '?' || it == '#' }
        if (pathIndex >= 0) {
            host = host.substring(0, pathIndex)
        }
        host = host.trimEnd('.').lowercase(Locale.ROOT)

        if (!isValidDomainName(host)) return null
        return "$DECOY_AUTO_PREFIX$host"
    }

    /** Extracts the domain portion when the current field value uses the `Decoy222.auto.` prefix. */
    fun extractCustomDecoyDomain(currentValue: String): String {
        val trimmed = currentValue.trim()
        return if (trimmed.startsWith(DECOY_AUTO_PREFIX, ignoreCase = true)) {
            trimmed.substring(DECOY_AUTO_PREFIX.length)
        } else {
            ""
        }
    }

    /** Asks for confirmation only when overwriting a custom non-preset value. */
    fun shouldConfirmPresetReplacement(
        currentValue: String,
        presetValues: Collection<String>
    ): Boolean {
        val current = currentValue.trim()
        return current.isNotEmpty() && current !in presetValues
    }

    private fun isValidDomainName(host: String): Boolean {
        if (host.isEmpty() || host.length > MAX_DOMAIN_LENGTH || !host.contains('.')) return false
        val labels = host.split('.')
        if (labels.any { label ->
                label.isEmpty() ||
                    label.length > MAX_LABEL_LENGTH ||
                    label.startsWith('-') ||
                    label.endsWith('-') ||
                    !label.all { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '-' }
            }
        ) {
            return false
        }
        // Reject IPv4 literals (and any all-numeric labels masquerading as a domain).
        if (labels.all { label -> label.all { it in '0'..'9' } }) return false
        return true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DialModeField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val presetNames = stringArrayResource(R.array.dial_mode_preset_names)
    val presetValues = stringArrayResource(R.array.dial_mode_preset_values)
    val presets = remember(presetNames, presetValues) {
        presetNames.zip(presetValues)
    }
    val presetValueSet = remember(presetValues) { presetValues.toSet() }
    val defaultLabel = stringResource(R.string.dial_mode_preset_default)

    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    var pendingPreset by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    var showCustomDecoyDialog by rememberSaveable { mutableStateOf(false) }

    fun selectPreset(label: String, targetValue: String) {
        menuExpanded = false
        if (value == targetValue) return
        if (DialModeHelper.shouldConfirmPresetReplacement(value, presetValueSet)) {
            pendingPreset = label to targetValue
        } else {
            onValueChange(targetValue)
        }
    }

    FormTextField(
        label = stringResource(R.string.server_lab_dial_mode),
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = "Decoy222.auto.chatgpt.com",
        supportingText = stringResource(R.string.dial_mode_supporting_text),
        trailingIcon = {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuExpanded)
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    DropdownMenuItem(
                        text = { Text(defaultLabel) },
                        onClick = { selectPreset(defaultLabel, "") }
                    )
                    presets.forEach { (name, presetValue) ->
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = { selectPreset(name, presetValue) }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.dial_mode_custom_decoy_option)) },
                        onClick = {
                            menuExpanded = false
                            showCustomDecoyDialog = true
                        }
                    )
                }
            }
        }
    )

    pendingPreset?.let { (label, targetValue) ->
        ConfirmDialog(
            title = stringResource(R.string.dial_mode_preset_replace_title),
            message = stringResource(R.string.dial_mode_preset_replace_message, label),
            onConfirm = { onValueChange(targetValue) },
            onDismiss = { pendingPreset = null }
        )
    }

    if (showCustomDecoyDialog) {
        CustomDecoyDomainDialog(
            initialDomain = DialModeHelper.extractCustomDecoyDomain(value),
            onConfirm = { formatted ->
                onValueChange(formatted)
                showCustomDecoyDialog = false
            },
            onDismiss = { showCustomDecoyDialog = false }
        )
    }
}

@Composable
private fun CustomDecoyDomainDialog(
    initialDomain: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var domainInput by rememberSaveable { mutableStateOf(initialDomain) }
    var showError by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dial_mode_custom_decoy_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = domainInput,
                    onValueChange = {
                        domainInput = it
                        showError = false
                    },
                    label = { Text(stringResource(R.string.dial_mode_custom_decoy_label)) },
                    placeholder = { Text("example.com") },
                    isError = showError,
                    singleLine = true,
                    supportingText = {
                        Text(
                            stringResource(
                                if (showError) R.string.dial_mode_custom_decoy_invalid
                                else R.string.dial_mode_custom_decoy_hint
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val formatted = DialModeHelper.formatCustomDecoyDomain(domainInput)
                    if (formatted != null) {
                        onConfirm(formatted)
                    } else {
                        showError = true
                    }
                }
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}
