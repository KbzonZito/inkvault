package dev.martinvergara.pizarra.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import dev.martinvergara.pizarra.settings.AppSettings

/** Opens the system folder picker for the vault and keeps access across restarts. */
@Composable
fun rememberVaultPicker(onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            val name = DocumentFile.fromTreeUri(context, uri)?.name
            onUpdateSettings { it.copy(vaultUri = uri.toString(), vaultName = name) }
        }
    }
    return { launcher.launch(null) }
}
