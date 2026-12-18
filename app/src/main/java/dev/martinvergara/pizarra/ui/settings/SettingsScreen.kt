package dev.martinvergara.pizarra.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import dev.martinvergara.pizarra.BuildConfig
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.settings.Accent
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.Hand
import dev.martinvergara.pizarra.settings.StylusMode
import dev.martinvergara.pizarra.settings.PenButton
import dev.martinvergara.pizarra.settings.CanvasTheme
import androidx.compose.ui.focus.onFocusChanged
import dev.martinvergara.pizarra.settings.LocalAppSettings
import dev.martinvergara.pizarra.settings.ThemeMode
import dev.martinvergara.pizarra.ui.components.rememberTick
import dev.martinvergara.pizarra.ui.theme.supportsDynamicColor
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit, onUpdate: ((AppSettings) -> AppSettings) -> Unit, onOpenHelp: () -> Unit = {}, onOpenLicenses: () -> Unit = {}) {
    val settings = LocalAppSettings.current
    val tick = rememberTick()
    val update: ((AppSettings) -> AppSettings) -> Unit = { tick(); onUpdate(it) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val repository = androidx.compose.runtime.remember { dev.martinvergara.pizarra.settings.SettingsRepository(context.applicationContext) }
    val toast: (Int) -> Unit = { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() }
    val exportSettings = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = try {
                val json = repository.exportJson()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) } } != null
            } catch (_: Exception) { false }
            toast(if (ok) R.string.settings_exported else R.string.settings_import_failed)
        }
    }
    val importSettings = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } } } catch (_: Exception) { null }
            toast(if (text != null && repository.importJson(text)) R.string.settings_imported else R.string.settings_import_failed)
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Content sits at the bottom when it fits, so the controls stay near the thumb
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState(), reverseScrolling = true)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(24.dp))
            Section(stringResource(R.string.settings_appearance)) {
                Label(stringResource(R.string.settings_theme))
                Choice(
                    options = ThemeMode.entries,
                    selected = settings.themeMode,
                    label = {
                        when (it) {
                            ThemeMode.System -> R.string.theme_system
                            ThemeMode.Light -> R.string.theme_light
                            ThemeMode.Dark -> R.string.theme_dark
                        }.let { id -> stringResource(id) }
                    },
                    onSelect = { mode -> update { s -> s.copy(themeMode = mode) } },
                )
                if (supportsDynamicColor) {
                    SwitchRow(
                        title = stringResource(R.string.settings_dynamic_color),
                        summary = stringResource(R.string.settings_dynamic_color_summary),
                        checked = settings.dynamicColor,
                        onChange = { on -> update { s -> s.copy(dynamicColor = on) } },
                    )
                }
                AnimatedVisibility(
                    visible = !settings.dynamicColor || !supportsDynamicColor,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column {
                        Label(stringResource(R.string.settings_accent))
                        AccentPicker(settings.accent) { accent -> update { s -> s.copy(accent = accent) } }
                    }
                }
            }

            Section(stringResource(R.string.settings_language)) {
                LanguageChoice(tick)
            }

            Section(stringResource(R.string.settings_hand)) {
                Text(
                    stringResource(R.string.settings_hand_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Choice(
                    options = Hand.entries,
                    selected = settings.hand,
                    label = { stringResource(if (it == Hand.Right) R.string.hand_right else R.string.hand_left) },
                    onSelect = { hand -> update { s -> s.copy(hand = hand) } },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_haptics),
                    summary = stringResource(R.string.settings_haptics_summary),
                    checked = settings.haptics,
                    onChange = { on -> onUpdate { s -> s.copy(haptics = on) } },
                )
            }

            Section(stringResource(R.string.settings_vault)) {
                val pickVault = dev.martinvergara.pizarra.ui.gallery.rememberVaultPicker(onUpdate)
                Text(
                    settings.vaultName?.let { stringResource(R.string.settings_vault_connected, it) } ?: stringResource(R.string.settings_vault_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilledTonalButton(onClick = pickVault) {
                        Text(stringResource(if (settings.vaultUri == null) R.string.gallery_connect_vault else R.string.settings_vault_change))
                    }
                    if (settings.vaultUri != null) {
                        androidx.compose.material3.TextButton(onClick = { update { s -> s.copy(vaultUri = null, vaultName = null) } }) {
                            Text(stringResource(R.string.settings_vault_disconnect))
                        }
                    }
                }
                var folder by androidx.compose.runtime.remember(settings.drawingsFolder) { androidx.compose.runtime.mutableStateOf(settings.drawingsFolder) }
                androidx.compose.material3.OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    label = { Text(stringResource(R.string.settings_folder)) },
                    supportingText = { Text(stringResource(R.string.settings_folder_summary)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused && folder != settings.drawingsFolder) onUpdate { s -> s.copy(drawingsFolder = folder.trim().trim('/')) } },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_compress),
                    summary = stringResource(R.string.settings_compress_summary),
                    checked = settings.compress,
                    onChange = { on -> update { s -> s.copy(compress = on) } },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_export_svg),
                    summary = stringResource(R.string.settings_export_svg_summary),
                    checked = settings.exportSvg,
                    onChange = { on -> update { s -> s.copy(exportSvg = on) } },
                )
            }

            Section(stringResource(R.string.settings_pen)) {
                Label(stringResource(R.string.settings_stylus_mode))
                Choice(
                    options = StylusMode.entries,
                    selected = settings.stylusMode,
                    label = {
                        stringResource(
                            when (it) {
                                StylusMode.Auto -> R.string.stylus_auto
                                StylusMode.PenOnly -> R.string.stylus_pen_only
                                StylusMode.TouchDraws -> R.string.stylus_touch
                            },
                        )
                    },
                    onSelect = { m -> update { s -> s.copy(stylusMode = m) } },
                )
                Text(stringResource(R.string.settings_stylus_summary), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Label(stringResource(R.string.settings_pen_button))
                Choice(
                    options = PenButton.entries,
                    selected = settings.penButton,
                    label = { stringResource(if (it == PenButton.Eraser) R.string.tool_eraser else R.string.pen_button_select) },
                    onSelect = { b -> update { s -> s.copy(penButton = b) } },
                )
                Label(stringResource(R.string.settings_pressure))
                Choice(
                    options = dev.martinvergara.pizarra.settings.PressureCurve.entries,
                    selected = settings.pressureCurve,
                    label = {
                        stringResource(
                            when (it) {
                                dev.martinvergara.pizarra.settings.PressureCurve.Soft -> R.string.pressure_soft
                                dev.martinvergara.pizarra.settings.PressureCurve.Normal -> R.string.pressure_normal
                                dev.martinvergara.pizarra.settings.PressureCurve.Firm -> R.string.pressure_firm
                            },
                        )
                    },
                    onSelect = { c -> update { s -> s.copy(pressureCurve = c) } },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_pen_double_undo),
                    summary = stringResource(R.string.settings_pen_double_undo_summary),
                    checked = settings.penDoubleUndo,
                    onChange = { on -> update { s -> s.copy(penDoubleUndo = on) } },
                )
            }

            Section(stringResource(R.string.settings_canvas)) {
                Label(stringResource(R.string.settings_canvas_theme))
                Choice(
                    options = CanvasTheme.entries,
                    selected = settings.canvasTheme,
                    label = {
                        stringResource(
                            when (it) {
                                CanvasTheme.FollowApp -> R.string.canvas_follow
                                CanvasTheme.Light -> R.string.theme_light
                                CanvasTheme.Dark -> R.string.theme_dark
                            },
                        )
                    },
                    onSelect = { t -> update { s -> s.copy(canvasTheme = t) } },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_grid),
                    summary = stringResource(R.string.settings_grid_summary),
                    checked = settings.grid,
                    onChange = { on -> update { s -> s.copy(grid = on) } },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_snap),
                    summary = stringResource(R.string.settings_snap_summary),
                    checked = settings.snapToGrid,
                    onChange = { on -> update { s -> s.copy(snapToGrid = on) } },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_recognize),
                    summary = stringResource(R.string.settings_recognize_summary),
                    checked = settings.shapeRecognition,
                    onChange = { on -> update { s -> s.copy(shapeRecognition = on) } },
                )
                SwitchRow(
                    title = stringResource(R.string.settings_auto_hide),
                    summary = stringResource(R.string.settings_auto_hide_summary),
                    checked = settings.autoHideUi,
                    onChange = { on -> update { s -> s.copy(autoHideUi = on) } },
                )
            }

            Section(stringResource(R.string.settings_data)) {
                Text(stringResource(R.string.settings_data_summary), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilledTonalButton(onClick = { exportSettings.launch("Inkvault settings.json") }) { Text(stringResource(R.string.settings_export)) }
                    androidx.compose.material3.TextButton(onClick = { importSettings.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text(stringResource(R.string.settings_import)) }
                }
            }

            Section(stringResource(R.string.settings_about)) {
                Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME))
                Text(
                    stringResource(R.string.settings_source),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(stringResource(R.string.settings_privacy), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilledTonalButton(onClick = { uriHandler.openUri("https://ko-fi.com/kbzonzito") }) {
                        Text(stringResource(R.string.settings_support))
                    }
                    androidx.compose.material3.TextButton(onClick = { uriHandler.openUri("https://github.com/KbzonZito/inkvault") }) {
                        Text("GitHub")
                    }
                }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.TextButton(onClick = onOpenHelp) { Text(stringResource(R.string.help_title)) }
                    androidx.compose.material3.TextButton(onClick = onOpenLicenses) { Text(stringResource(R.string.licenses_title)) }
                    androidx.compose.material3.TextButton(onClick = { uriHandler.openUri(dev.martinvergara.pizarra.CrashLog.ISSUES_URL) }) { Text(stringResource(R.string.settings_report)) }
                    androidx.compose.material3.TextButton(onClick = {
                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Inkvault", dev.martinvergara.pizarra.CrashLog.diagnostics(context)))
                        if (android.os.Build.VERSION.SDK_INT < 33) toast(R.string.info_copied)
                    }) { Text(stringResource(R.string.settings_diagnostics)) }
                }
                Text(stringResource(R.string.settings_not_affiliated), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
        }

        // Bottom bar instead of a top app bar: back and title within thumb reach
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FilledTonalIconButton(onClick = onBack, modifier = Modifier.size(56.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.settings_back))
            }
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun <T> Choice(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == selected,
                onClick = { if (option != selected) onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label(option)) }
        }
    }
}

@Composable
private fun SwitchRow(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Switch) { onChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun AccentPicker(selected: Accent, onSelect: (Accent) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Accent.entries.forEach { accent ->
            val isSelected = accent == selected
            val scale by animateFloatAsState(
                if (isSelected) 1f else 0.82f,
                spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
                label = "accent",
            )
            val ring by animateColorAsState(
                if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                label = "ring",
            )
            Box(
                Modifier
                    .size(44.dp)
                    .scale(scale)
                    .border(2.dp, ring, CircleShape)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(accent.seed)
                    .clickable(role = Role.RadioButton) { onSelect(accent) },
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.animation.AnimatedVisibility(isSelected, enter = fadeIn(), exit = fadeOut()) {
                    Icon(Icons.Outlined.Check, contentDescription = accent.name, tint = Color.White)
                }
            }
        }
    }
}

private enum class Language(val tag: String) { System(""), English("en"), Spanish("es") }

@Composable
private fun LanguageChoice(tick: () -> Unit) {
    val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore('-')
    val selected = Language.entries.firstOrNull { it.tag == current && it != Language.System } ?: Language.System
    Choice(
        options = Language.entries,
        selected = selected,
        // Language names are shown in their own language
        label = {
            when (it) {
                Language.System -> stringResource(R.string.language_system)
                Language.English -> "English"
                Language.Spanish -> "Español"
            }
        },
        onSelect = {
            tick()
            AppCompatDelegate.setApplicationLocales(
                if (it == Language.System) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(it.tag),
            )
        },
    )
}
