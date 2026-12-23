package dev.martinvergara.pizarra.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.render.Colors

/** Any color: hue, saturation and brightness sliders, plus a hex field. Returns "#rrggbb". */
@Composable
fun ColorPickerDialog(initial: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.colorToHSV(Colors.parse(initial.takeIf { it != "transparent" } ?: "#1971c2"), it) }
    }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var s by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    val argb = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
    val hex = String.format("#%06x", argb and 0xFFFFFF)
    var text by remember { mutableStateOf(hex) }
    var editingText by remember { mutableStateOf(false) }
    if (!editingText && text != hex) text = hex

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.color_custom)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(48.dp).clip(MaterialTheme.shapes.large).background(Color(argb))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large),
                )
                Track(Brush.horizontalGradient((0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }))
                Slider(h, { h = it; editingText = false }, valueRange = 0f..360f, colors = SliderDefaults.colors(thumbColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, 1f, 1f)))))
                Text(stringResource(R.string.color_saturation), style = MaterialTheme.typography.labelMedium)
                Slider(s, { s = it; editingText = false })
                Text(stringResource(R.string.color_brightness), style = MaterialTheme.typography.labelMedium)
                Slider(v, { v = it; editingText = false })
                OutlinedTextField(
                    text,
                    { t ->
                        text = t; editingText = true
                        val clean = t.trim().removePrefix("#")
                        if (clean.length == 6 && clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                            val out = FloatArray(3)
                            android.graphics.Color.colorToHSV(("FF$clean").toLong(16).toInt(), out)
                            h = out[0]; s = out[1]; v = out[2]
                        }
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.color_hex)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onPick(hex); onDismiss() }) { Text(stringResource(R.string.action_done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun Track(brush: Brush) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(brush))
}

/** The "any color" swatch: a little color wheel. */
@Composable
fun RainbowSwatch(modifier: Modifier = Modifier) {
    val colors = (0..6).map { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 0.75f, 0.95f))) }
    Box(modifier.size(40.dp).clip(CircleShape).background(Brush.sweepGradient(colors)), contentAlignment = Alignment.Center) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
    }
}

@Suppress("unused")
private fun Color.css() = String.format("#%06x", toArgb() and 0xFFFFFF)
