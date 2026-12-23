package dev.martinvergara.pizarra.ui.about

import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.martinvergara.pizarra.R

/** A scrolling page with the back button and title at the bottom, like Settings. */
@Composable
private fun Page(@StringRes title: Int, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            content()
            Spacer(Modifier.height(8.dp))
        }
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FilledTonalIconButton(onClick = onBack, modifier = Modifier.size(56.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.settings_back))
            }
            Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
private fun Card(title: String, content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun Entry(@StringRes what: Int, @StringRes how: Int) {
    Column {
        Text(stringResource(what), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(how), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Every gesture of the pen and the fingers, and the keyboard shortcuts. */
@Composable
fun HelpScreen(onBack: () -> Unit) = Page(R.string.help_title, onBack) {
    Card(stringResource(R.string.help_pen)) {
        Entry(R.string.help_pen_draw, R.string.help_pen_draw_how)
        Entry(R.string.help_pen_yours, R.string.help_pen_yours_how)
        Entry(R.string.help_pen_width, R.string.help_pen_width_how)
        Entry(R.string.help_pen_ruler, R.string.help_pen_ruler_how)
        Entry(R.string.help_pen_shape, R.string.help_pen_shape_how)
        Entry(R.string.help_pen_button, R.string.help_pen_button_how)
        Entry(R.string.help_pen_double, R.string.help_pen_double_how)
    }
    Card(stringResource(R.string.help_fingers)) {
        Entry(R.string.help_finger_move, R.string.help_finger_move_how)
        Entry(R.string.help_finger_select, R.string.help_finger_select_how)
        Entry(R.string.help_finger_undo, R.string.help_finger_undo_how)
    }
    Card(stringResource(R.string.help_diagrams)) {
        Entry(R.string.help_write_in, R.string.help_write_in_how)
        Entry(R.string.help_next_shape, R.string.help_next_shape_how)
        Entry(R.string.help_links, R.string.help_links_how)
        Entry(R.string.help_more, R.string.help_more_how)
    }
    Card(stringResource(R.string.help_keyboard)) {
        for ((keys, what) in listOf(
            "Ctrl + Z / Ctrl + Y" to R.string.editor_undo,
            "Ctrl + C / Ctrl + V" to R.string.help_key_copy,
            "Ctrl + D" to R.string.action_duplicate,
            "Ctrl + A" to R.string.menu_select_all,
            "Ctrl + G" to R.string.action_group,
            "Del" to R.string.action_delete,
            "Esc" to R.string.help_key_escape,
            "V  P  R  A  T  E" to R.string.help_key_tools,
        )) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(what), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(keys, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Card(stringResource(R.string.help_quick)) {
        Text(stringResource(R.string.help_quick_how), style = MaterialTheme.typography.bodyMedium)
    }
}

private data class License(val name: String, val url: String, val notice: String, @RawRes val text: Int, val kind: String)

private val licenses = listOf(
    License("rough.js", "https://github.com/rough-stuff/rough", "Copyright (c) 2019 Preet Shihn", R.raw.license_mit, "MIT"),
    License("perfect-freehand", "https://github.com/steveruizok/perfect-freehand", "Copyright (c) 2021 Stephen Ruiz Ltd", R.raw.license_mit, "MIT"),
    License("lz-string", "https://github.com/pieroxy/lz-string", "Copyright (c) 2013 pieroxy", R.raw.license_mit, "MIT"),
    License("Virgil & Excalifont", "https://github.com/excalidraw/excalidraw", "Copyright (c) Excalidraw", R.raw.license_ofl, "SIL Open Font License 1.1"),
    License("Hanken Grotesk", "https://github.com/marcologous/hanken-grotesk", "Copyright 2021 The Hanken Grotesk Project Authors", R.raw.license_ofl, "SIL Open Font License 1.1"),
    License("AndroidX, Jetpack Compose, Material 3, Ink", "https://developer.android.com/jetpack", "Copyright The Android Open Source Project", R.raw.license_apache, "Apache 2.0"),
    License("Kotlin & kotlinx", "https://kotlinlang.org", "Copyright JetBrains s.r.o. and contributors", R.raw.license_apache, "Apache 2.0"),
)

/** Open source licenses: the notices the MIT and OFL licenses ask to ship with the app. */
@Composable
fun LicensesScreen(onBack: () -> Unit) = Page(R.string.licenses_title, onBack) {
    Text(stringResource(R.string.licenses_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.widthIn(max = 640.dp))
    val context = LocalContext.current
    for (lib in licenses) {
        var open by remember { mutableStateOf(false) }
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
            Column(Modifier.clip(MaterialTheme.shapes.large).clickable { open = !open }.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(lib.name, style = MaterialTheme.typography.titleMedium)
                Text("${lib.kind} · ${lib.notice}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(lib.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                AnimatedVisibility(open) {
                    val text = remember(lib.text) { context.resources.openRawResource(lib.text).bufferedReader().use { it.readText() } }
                    Text(
                        (if (lib.text == R.raw.license_mit) lib.notice + "\n\n" else "") + text,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
    Text("Inkvault · GPL-3.0", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
