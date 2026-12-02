// Ported from Glyph Barty's VersionDetailsDialog. Copyright (c) 2026 Azul1nk.
// MIT License. See NOTICE.md.
package jp.linkserver.pyrite.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import jp.linkserver.pyrite.R

/**
 * Displays host-provided version metadata in a selectable, scrollable dialog.
 *
 * [onDismissRequest] is called by OK, Back, or an outside tap.
 * [personalityNumber] uses the Trickuild order (1 through 5). Null and out-of-range
 * values omit the personality label. Hosts can use this dialog without Trickuild.
 */
@Composable
fun VersionDetailsDialog(
    versionName: String,
    codename: String,
    versionCode: Int,
    buildNumber: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    personalityNumber: Int? = null,
) {
    val personality = when (personalityNumber) {
        1 -> R.string.pyrite_personality_innocent
        2 -> R.string.pyrite_personality_mad
        3 -> R.string.pyrite_personality_composed
        4 -> R.string.pyrite_personality_vivacious
        5 -> R.string.pyrite_personality_depressed
        else -> null
    }
    AlertDialog(
        modifier = modifier.testTag("version_details_dialog"),
        onDismissRequest = onDismissRequest,
        title = {
            Text(stringResource(R.string.pyrite_version_details_title), fontFamily = FontFamily.SansSerif)
        },
        text = {
            SelectionContainer {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("version_details_content"),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    VersionDetailField(
                        label = stringResource(R.string.pyrite_version_details_version),
                        value = versionName,
                        tag = "version_details_version",
                        emphasized = true,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        VersionDetailLabel(stringResource(R.string.pyrite_version_details_codename))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                codename,
                                Modifier.alignByBaseline().testTag("version_details_codename"),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (personality != null) {
                                Text(
                                    stringResource(personality),
                                    Modifier.alignByBaseline().testTag("version_details_personality"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    VersionDetailField(
                        stringResource(R.string.pyrite_version_details_internal_code),
                        versionCode.toString(),
                        "version_details_code",
                    )
                    VersionDetailField(
                        stringResource(R.string.pyrite_version_details_build_number),
                        buildNumber,
                        "version_details_build",
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(android.R.string.ok)) }
        },
    )
}

@Composable
private fun VersionDetailLabel(label: String) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun VersionDetailField(label: String, value: String, tag: String, emphasized: Boolean = false) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        VersionDetailLabel(label)
        Text(
            value,
            Modifier.fillMaxWidth().testTag(tag),
            style = if (emphasized) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
