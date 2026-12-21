package com.rk.settings.debugOptions

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.rk.components.compose.preferences.base.LocalIsExpandedScreen
import com.rk.components.compose.preferences.base.PreferenceScaffold
import com.rk.crashhandler.CrashHandler.logErrorOrExit
import com.rk.resources.strings
import com.rk.utils.copyToClipboard
import com.rk.utils.toast
import kotlinx.coroutines.flow.Flow

@Composable
fun LogScreen(
    logText: String,
    issueTitle: String,
    copyLabel: String,
    flow: Flow<String>? = null,
    toolbarButtons: @Composable RowScope.() -> Unit,
) {
    // Keyed on logText so a new filter level replaces the buffer instead of
    // the screen keeping the stale initial text forever.
    var logs by remember(logText) { mutableStateOf(logText) }

    LaunchedEffect(flow) { flow?.collect { newLine -> logs += "\n" + newLine } }

    PreferenceScaffold(
        label = stringResource(strings.logs),
        isExpandedScreen = LocalIsExpandedScreen.current,
        actions = {
            TextButton(onClick = { copyToClipboard(copyLabel, logs, true) }) { Text(stringResource(strings.copy)) }

            TextButton(
                onClick = { runCatching { reportLogs(logs, issueTitle, copyLabel) }.onFailure { logErrorOrExit(it) } }
            ) {
                Text(stringResource(strings.report_issue))
            }
        },
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            Surface {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                        toolbarButtons()
                    }

                    HorizontalDivider()
                }
            }

            SelectionContainer {
                Text(
                    text = logs,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    fontFamily = FontFamily.Monospace,
                    fontSize = MaterialTheme.typography.bodySmall.fontSize,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private fun reportLogs(logText: String, issueTitle: String, copyLabel: String) {
    // Link de issue do upstream (vxyzview/xyzterm) desativado no fork:
    // o log é só copiado, nada abre navegador.
    copyToClipboard(copyLabel, logText, true)
    toast("Link desativado — log copiado")
}
