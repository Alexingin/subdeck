package app.subdeck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.subdeck.core.AssColor
import app.subdeck.core.AssTime

/**
 * Разбор времени, введённого с цифровой клавиатуры: только цифры читаются справа налево,
 * как в Aegisub: "12345" -> 0:01:23.45. Иначе — обычный формат H:MM:SS.CC.
 */
fun parseTimeInput(s: String): Long? {
    val t = s.trim()
    if (t.isNotEmpty() && t.all { it.isDigit() }) {
        val p = t.padStart(7, '0')
        val cs = p.takeLast(2).toLong()
        val ss = p.dropLast(2).takeLast(2).toLong()
        val mm = p.dropLast(4).takeLast(2).toLong()
        val hh = p.dropLast(6).toLong()
        return ((hh * 60 + mm) * 60 + ss) * 1000 + cs * 10
    }
    return AssTime.parse(t)
}

@Composable
fun TimeField(
    label: String,
    ms: Long,
    onCommit: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val formatted = AssTime.format(ms)
    var text by remember { mutableStateOf(formatted) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(formatted) { if (!focused) text = formatted }
    val focus = LocalFocusManager.current
    fun commit() {
        val v = parseTimeInput(text)
        if (v != null) { onCommit(v); text = AssTime.format(v) } else text = formatted
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { commit(); focus.clearFocus() }),
        modifier = modifier.onFocusChanged {
            if (focused && !it.isFocused) commit()
            focused = it.isFocused
        },
    )
}

@Composable
fun NumberField(
    label: String,
    value: Double,
    onCommit: (Double) -> Unit,
    modifier: Modifier = Modifier,
    integer: Boolean = false,
) {
    val shown = if (integer || value == Math.floor(value)) value.toLong().toString() else value.toString()
    var text by remember(shown) { mutableStateOf(shown) }
    OutlinedTextField(
        value = text,
        onValueChange = { s ->
            text = s
            s.replace(',', '.').toDoubleOrNull()?.let { onCommit(if (integer) Math.round(it).toDouble() else it) }
        },
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@Composable
fun <T> DropdownField(
    label: String,
    value: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label, maxLines = 1) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
            modifier = Modifier.fillMaxWidth(),
        )
        // прозрачный слой поверх поля ловит нажатия
        Box(Modifier.matchParentSize().clickable { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(text = { Text(optionLabel(o)) }, onClick = { open = false; onSelect(o) })
            }
        }
    }
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String = "",
    label: String = "",
    confirm: String = "OK",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, label = { Text(label) }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onConfirm(text.trim()) }),
            )
        },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String = "Да",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun ColorSwatch(color: AssColor, modifier: Modifier = Modifier, size: Int = 28, onClick: (() -> Unit)? = null) {
    Box(
        modifier
            .size(size.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF888888))
            .background(Color(color.toArgb()))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
    )
}

private fun hsvToColor(h: Float, s: Float, v: Float): Int = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(
    title: String,
    initial: AssColor,
    onDismiss: () -> Unit,
    onPick: (AssColor) -> Unit,
) {
    val hsv = remember {
        FloatArray(3).also { android.graphics.Color.RGBToHSV(initial.r, initial.g, initial.b, it) }
    }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var s by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    var alpha by remember { mutableFloatStateOf(initial.a.toFloat()) }
    val rgb = hsvToColor(h, s, v)
    val current = AssColor.fromArgb(rgb).copy(a = alpha.toInt())
    var hex by remember { mutableStateOf(current.toHexRgb()) }
    LaunchedEffect(rgb) { if (AssColor.parseHexRgb(hex)?.copy(a = 0) != current.copy(a = 0)) hex = current.toHexRgb() }

    fun setFrom(c: AssColor) {
        val arr = FloatArray(3)
        android.graphics.Color.RGBToHSV(c.r, c.g, c.b, arr)
        h = arr[0]; s = arr[1]; v = arr[2]
    }

    val presets = listOf(
        0xFFFFFFFF, 0xFF000000, 0xFFFFFF00, 0xFFFFC857, 0xFFFF8A00, 0xFFFF3B30, 0xFFFF2D95,
        0xFFAF52DE, 0xFF5856D6, 0xFF007AFF, 0xFF5AC8FA, 0xFF34C759, 0xFF8E8E93, 0xFF3A3A3C,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(56.dp).background(Color(current.toArgb()), RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { t -> hex = t; AssColor.parseHexRgb(t)?.let { setFrom(it) } },
                        label = { Text("HEX") },
                        singleLine = true,
                        modifier = Modifier.width(140.dp),
                    )
                }
                Text("Оттенок", style = MaterialTheme.typography.labelMedium)
                Slider(value = h, onValueChange = { h = it }, valueRange = 0f..360f)
                Text("Насыщенность", style = MaterialTheme.typography.labelMedium)
                Slider(value = s, onValueChange = { s = it })
                Text("Яркость", style = MaterialTheme.typography.labelMedium)
                Slider(value = v, onValueChange = { v = it })
                Text("Прозрачность: ${(alpha / 255f * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = alpha, onValueChange = { alpha = it }, valueRange = 0f..255f)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { p ->
                        Box(
                            Modifier.size(26.dp).background(Color(p.toInt()), CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable { setFrom(AssColor.fromArgb(p.toInt())) },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(current) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}
