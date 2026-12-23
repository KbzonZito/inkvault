package dev.martinvergara.pizarra.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.martinvergara.pizarra.CrashLog
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.editor.EditorViewModel
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.LocalAppSettings
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.storage.RecoveryJournal
import kotlinx.coroutines.launch

/**
 * What needs a look, above the drawings: the welcome, lost vault access, a crash to report,
 * unsaved drawings brought back and, once, the support card.
 */
@Composable
fun Notices(drawings: List<DrawingRef>, pickVault: () -> Unit, onOpen: (DrawingRef) -> Unit, onHelp: () -> Unit, onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val settings = LocalAppSettings.current
    val scope = rememberCoroutineScope()
    var crash by remember { mutableStateOf(CrashLog.pending(context)) }
    var orphans by remember { mutableStateOf<List<RecoveryJournal.Entry>>(emptyList()) }
    val journal = remember { RecoveryJournal(context.applicationContext) }
    LaunchedEffect(drawings) { orphans = journal.orphans() }
    val vaultLost = settings.vaultUri != null &&
        context.contentResolver.persistedUriPermissions.none { it.uri.toString() == settings.vaultUri && it.isWritePermission }
    val now = remember { System.currentTimeMillis() }
    LaunchedEffect(Unit) { if (settings.firstUse == 0L) onUpdateSettings { it.copy(firstUse = now) } }
    val showSupport = !settings.supportCardDone && settings.firstUse > 0 &&
        now - settings.firstUse > 30L * 24 * 60 * 60 * 1000 && settings.drawingsCreated >= 20

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!settings.onboarded) Notice(
            stringResource(R.string.onboarding_body), stringResource(R.string.onboarding_ok), title = stringResource(R.string.onboarding_title),
            onAction = { onUpdateSettings { it.copy(onboarded = true) } },
            dismiss = stringResource(R.string.help_title), onDismiss = onHelp,
        )
        if (vaultLost) Notice(stringResource(R.string.notice_vault_lost), stringResource(R.string.notice_reconnect), onAction = pickVault)
        crash?.let { report ->
            Notice(
                stringResource(R.string.notice_crash), stringResource(R.string.notice_report),
                onAction = {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Inkvault", report))
                    Toast.makeText(context, R.string.notice_report_copied, Toast.LENGTH_LONG).show()
                    uriHandler.openUri(CrashLog.ISSUES_URL)
                    CrashLog.clear(context); crash = null
                },
                dismiss = stringResource(R.string.action_dismiss),
                onDismiss = { CrashLog.clear(context); crash = null },
            )
        }
        for (entry in orphans.take(3)) {
            Notice(
                stringResource(R.string.notice_recovered, entry.name.ifBlank { "—" }), stringResource(R.string.notice_open),
                onAction = { onOpen(DrawingRef(EditorViewModel.RECOVERY_PREFIX + entry.key, entry.name, "", entry.time)) },
                dismiss = stringResource(R.string.recover_discard),
                onDismiss = { scope.launch { journal.clear(entry.key); orphans = journal.orphans() } },
            )
        }
        if (showSupport) Notice(
            stringResource(R.string.notice_support), stringResource(R.string.settings_support),
            onAction = { uriHandler.openUri("https://ko-fi.com/kbzonzito"); onUpdateSettings { it.copy(supportCardDone = true) } },
            dismiss = stringResource(R.string.notice_support_never),
            onDismiss = { onUpdateSettings { it.copy(supportCardDone = true) } },
        )
    }
}

@Composable
private fun Notice(text: String, action: String, onAction: () -> Unit, title: String? = null, dismiss: String? = null, onDismiss: (() -> Unit)? = null) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 16.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
            Row(Modifier.align(Alignment.End)) {
                if (dismiss != null && onDismiss != null) TextButton(onClick = onDismiss) { Text(dismiss) }
                TextButton(onClick = onAction) { Text(action) }
            }
        }
    }
}
