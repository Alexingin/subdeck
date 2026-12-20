package app.subdeck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.subdeck.EditorViewModel
import app.subdeck.ShiftScope
import app.subdeck.core.Actors
import app.subdeck.core.SearchField
import app.subdeck.core.ShiftTarget
import app.subdeck.core.Tools

@Composable
private fun RadioRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(text)
    }
}

@Composable
private fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(text)
    }
}

@Composable
fun ShiftDialog(vm: EditorViewModel, onDismiss: () -> Unit) {
    var amount by remember { mutableStateOf(1000L) }
    var forward by remember { mutableStateOf(true) }
    var target by remember { mutableStateOf(ShiftTarget.BOTH) }
    var scope by remember { mutableStateOf(if (vm.selection.isNotEmpty()) ShiftScope.SELECTED else ShiftScope.ALL) }
    val cur = vm.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сдвиг времени") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TimeField("На сколько", amount, { amount = kotlin.math.abs(it) }, Modifier.fillMaxWidth())
                Row {
                    FilterChip(selected = forward, onClick = { forward = true }, label = { Text("Вперёд (+)") })
                    Box(Modifier.padding(4.dp))
                    FilterChip(selected = !forward, onClick = { forward = false }, label = { Text("Назад (−)") })
                }
                if (vm.hasVideo && cur != null) {
                    TextButton(onClick = {
                        val d = vm.positionMs - cur.start
                        amount = kotlin.math.abs(d); forward = d >= 0
                    }) { Text("Чтобы текущая строка начиналась с кадра видео") }
                }
                SectionTitle("Что сдвигать")
                RadioRow("Начало и конец", target == ShiftTarget.BOTH) { target = ShiftTarget.BOTH }
                RadioRow("Только начало", target == ShiftTarget.START) { target = ShiftTarget.START }
                RadioRow("Только конец", target == ShiftTarget.END) { target = ShiftTarget.END }
                SectionTitle("Какие строки")
                ShiftScope.entries.forEach { s -> RadioRow(s.title, scope == s) { scope = s } }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.shift(if (forward) amount else -amount, target, scope); onDismiss() }) { Text("Сдвинуть") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FindReplaceDialog(vm: EditorViewModel, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf(lastFind) }
    var replacement by remember { mutableStateOf(lastReplace) }
    var matchCase by remember { mutableStateOf(false) }
    var regex by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(SearchField.TEXT) }
    var onlySelected by remember { mutableStateOf(false) }
    fun opts() = Tools.FindOptions(query, field, matchCase, regex).also { lastFind = query; lastReplace = replacement }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Найти и заменить") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(query, { query = it }, label = { Text("Найти") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(replacement, { replacement = it }, label = { Text("Заменить на") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(SearchField.TEXT to "Текст", SearchField.ACTOR to "Актёр", SearchField.STYLE to "Стиль", SearchField.EFFECT to "Эффект").forEach { (f, t) ->
                        FilterChip(selected = field == f, onClick = { field = f }, label = { Text(t) })
                    }
                }
                CheckRow("Учитывать регистр", matchCase) { matchCase = it }
                CheckRow("Регулярное выражение", regex) { regex = it }
                CheckRow("Заменять только в выделенных", onlySelected) { onlySelected = it }
                if (regex && query.isNotEmpty() && Tools.buildRegex(opts()) == null) {
                    Text("Ошибка в регулярном выражении", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { vm.replaceAll(opts(), replacement, onlySelected) }) { Text("Заменить всё") }
                TextButton(onClick = { vm.findNext(opts()) }) { Text("Найти далее") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

private var lastFind = ""
private var lastReplace = ""

@Composable
fun ScriptPropertiesDialog(vm: EditorViewModel, onDismiss: () -> Unit) {
    val d = vm.doc
    var title by remember { mutableStateOf(d.info("Title") ?: "") }
    var resX by remember { mutableStateOf(d.playRes.first.toString()) }
    var resY by remember { mutableStateOf(d.playRes.second.toString()) }
    var wrap by remember { mutableStateOf(d.wrapStyle) }
    var scaled by remember { mutableStateOf(d.scaledBorderAndShadow) }
    var matrix by remember { mutableStateOf(d.info("YCbCr Matrix") ?: "None") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Свойства скрипта") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SectionTitle("Разрешение (PlayRes)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(resX, { resX = it.filter(Char::isDigit) }, label = { Text("Ширина") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(resY, { resY = it.filter(Char::isDigit) }, label = { Text("Высота") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                if (vm.videoWidth > 0) {
                    TextButton(onClick = { resX = vm.videoWidth.toString(); resY = vm.videoHeight.toString() }) {
                        Text("Взять из видео (${vm.videoWidth}×${vm.videoHeight})")
                    }
                }
                Text(
                    "Меняется только разрешение скрипта; размеры шрифтов и позиции не пересчитываются.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SectionTitle("Перенос строк (WrapStyle)")
                listOf(
                    0 to "0: умный, верхняя строка шире", 1 to "1: по концу строки",
                    2 to "2: без переноса (только \\N и \\n)", 3 to "3: умный, нижняя строка шире",
                ).forEach { (v, t) -> RadioRow(t, wrap == v) { wrap = v } }
                CheckRow("Масштабировать контур и тень", scaled) { scaled = it }
                OutlinedTextField(matrix, { matrix = it }, label = { Text("YCbCr Matrix") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.updateScriptInfo(
                    mapOf(
                        "Title" to title,
                        "PlayResX" to (resX.toIntOrNull()?.takeIf { it > 0 }?.toString() ?: d.playRes.first.toString()),
                        "PlayResY" to (resY.toIntOrNull()?.takeIf { it > 0 }?.toString() ?: d.playRes.second.toString()),
                        "WrapStyle" to wrap.toString(),
                        "ScaledBorderAndShadow" to if (scaled) "yes" else "no",
                        "YCbCr Matrix" to matrix.ifBlank { null },
                    ),
                )
                onDismiss()
            }) { Text("Применить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Назначить актёра выделенным строкам. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssignActorDialog(vm: EditorViewModel, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    val count = vm.targetIds().size
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Актёр для $count стр.") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Actors.names(vm.doc).forEach { n ->
                        FilterChip(
                            selected = false,
                            onClick = { vm.actorAssign(n); onDismiss() },
                            label = { Text(n, color = Color(Actors.colorFor(n))) },
                        )
                    }
                }
                OutlinedTextField(newName, { newName = it }, label = { Text("Новый актёр") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = { if (newName.isNotBlank()) { vm.actorAssign(newName.trim()); onDismiss() } }) { Text("Назначить нового") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.actorAssign(""); onDismiss() }) { Text("Очистить") }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        },
    )
}

@Composable
fun StylePickDialog(vm: EditorViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Стиль для ${vm.targetIds().size} стр.") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                vm.doc.styles.forEach { s ->
                    Text(
                        s.name,
                        Modifier.fillMaxWidth().clickable { vm.setStyleFor(vm.targetIds(), s.name); onDismiss() }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
