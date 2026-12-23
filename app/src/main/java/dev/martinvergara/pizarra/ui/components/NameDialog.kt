package dev.martinvergara.pizarra.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import dev.martinvergara.pizarra.R

/** Asks for a name. With [onRemove], what it names can be removed from here too. */
@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onRemove: (() -> Unit)? = null, removeLabel: String = "", onName: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onName(name); onDismiss() }) { Text(stringResource(R.string.action_done)) } },
        dismissButton = {
            Row {
                if (onRemove != null) TextButton(onClick = { onRemove(); onDismiss() }) { Text(removeLabel) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}
