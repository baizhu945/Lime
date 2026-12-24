package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.keyboard.SpatialCosts
import java.util.Locale
import kotlin.math.exp

private val decimalSigma = Regex("[0-9]?(?:[.,][0-9]{1,2})?")

internal fun parseSpatialSigma(text: String): Float? = text.trim()
    .takeIf { decimalSigma.matches(it) }?.replace(',', '.')?.toFloatOrNull()
    ?.takeIf { it in SpatialCosts.sigmaRange }

private fun Float.sigmaText() = String.format(Locale.ROOT, "%.2f", this)

@Composable
internal fun SpatialSigmaSetting(value: Float, onChange: (Float) -> Unit) {
    val focus = LocalFocusManager.current
    // Don't reformat a partially typed decimal (0. → 0.5 → 0.52) or move the cursor.
    var draft by remember { mutableStateOf<String?>(null) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val current = drag ?: value
    val invalid = draft?.let { parseSpatialSigma(it) == null } == true
    val hintColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.settingsSearchAnchor("高斯标准差 σ").padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("高斯标准差 σ", style = MaterialTheme.typography.titleSmall)
        Text("越小越相信落点，越大越容易把邻键纳入纠错。只调节触摸概率，不改变键位。",
            style = MaterialTheme.typography.bodySmall, color = hintColor)
        SigmaCurve(current)
        Slider(value = current, valueRange = SpatialCosts.sigmaRange, steps = 89,
            modifier = Modifier.testTag("spatial-sigma-slider").semantics { contentDescription = "高斯标准差 σ" },
            colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
            onValueChange = {
                if (draft != null) focus.clearFocus()
                draft = null
                drag = SpatialCosts.normalizeSigma(it)
            },
            onValueChangeFinished = {
                drag?.let(onChange)
                drag = null
            })
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = draft ?: current.sigmaText(), onValueChange = { text ->
                draft = text
                parseSpatialSigma(text)?.let(onChange)
            }, singleLine = true, label = { Text("σ（0.10–1.00）") }, isError = invalid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.weight(1f).testTag("spatial-sigma-input").onFocusChanged {
                    if (!it.isFocused) draft = null
                })
            TextButton(modifier = Modifier.testTag("spatial-sigma-reset"), onClick = {
                focus.clearFocus()
                draft = null
                drag = null
                onChange(SpatialCosts.SIGMA)
            }) { Text("恢复默认") }
        }
        Text(if (invalid) "请输入 0.10 至 1.00，最多两位小数。" else "默认 ${SpatialCosts.SIGMA.sigmaText()}，每档 0.01。",
            style = MaterialTheme.typography.bodySmall,
            color = if (invalid) MaterialTheme.colorScheme.error else hintColor,
            modifier = Modifier.padding(top = 4.dp))
    }
}

/** Horizontal slice through the actual touch kernel, relative to its peak at the key centre. */
@Composable
private fun SigmaCurve(sigma: Float) {
    val ink = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().padding(top = 12.dp).height(56.dp)) {
        val key = LetterKeyRect(-0.5f, -0.5f, 1f, 1f)
        val curve = Path()
        for (i in 0..120) {
            val x = i / 120f
            val weight = exp(SpatialCosts.logDensity(3f * x - 1.5f, 0f, key, sigma))
            val y = size.height - (size.height - 1.dp.toPx()) * weight
            if (i == 0) curve.moveTo(0f, y) else curve.lineTo(size.width * x, y)
        }
        for (i in 0..2) {
            val x = size.width * (i + 0.5f) / 3f
            drawLine(guide, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
        drawPath(curve, ink, style = Stroke(2.dp.toPx()))
        curve.lineTo(size.width, size.height)
        curve.lineTo(0f, size.height)
        curve.close()
        drawPath(curve, ink.copy(alpha = 0.12f))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
        for (label in listOf("邻键", "本键", "邻键")) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
