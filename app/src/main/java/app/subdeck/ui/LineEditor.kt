package app.subdeck.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.subdeck.EditorViewModel
import app.subdeck.core.Actors
import app.subdeck.core.OverrideTags
import app.subdeck.core.SubEvent

@Composable
fun LineEditor(vm: EditorViewModel, modifier: Modifier = Modifier) {
    val e = vm.current
    if (e == null) {
        Box(modifier.fillMaxWidth().padding(16.dp)) { Text("Нет строк. Нажмите «+», чтобы добавить.") }
        return
    }
    // Состояние поля текста привязано к строке; внешние изменения (undo, замена) подтягиваем.
    var tfv by remember(e.id) { mutableStateOf(TextFieldValue(e.text, TextRange(e.text.length))) }
    LaunchedEffect(e.text) {
        if (e.text != tfv.text) {
            val sel = tfv.selection
            tfv = TextFieldValue(e.text, TextRange(sel.start.coerceAtMost(e.text.length), sel.end.coerceAtMost(e.text.length)))
        }
    }
    fun setTfv(v: TextFieldValue) {
        tfv = v
        if (v.text != e.text) vm.setText(e.id, v.text)
    }

    /** Вставка/обёртка тегом по курсору или выделению. */
    fun insert(open: String, close: String = "") {
        val t = tfv.text
        val s = tfv.selection.min
        val en = tfv.selection.max
        val newText = t.substring(0, s) + open + t.substring(s, en) + close + t.substring(en)
        val cursor = if (en > s) en + open.length + close.length else s + open.length
        setTfv(TextFieldValue(newText, TextRange(cursor)))
    }

    Column(modifier.padding(horizontal = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TimeField("Начало", e.start, { vm.setStart(e.id, it) }, Modifier.weight(1f))
            TimeField("Конец", e.end, { vm.setEnd(e.id, it) }, Modifier.weight(1f))
            TimeField("Длит.", e.duration, { vm.setDuration(e.id, it) }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            DropdownField(
                "Стиль", e.style, vm.doc.styles.map { it.name }, { it },
                { vm.setStyleFor(setOf(e.id), it) }, Modifier.weight(1f),
            )
            ActorField(vm, e, Modifier.weight(1f))
        }
        OutlinedTextField(
            value = tfv,
            onValueChange = { setTfv(it) },
            label = { Text(if (e.isComment) "Комментарий" else "Текст") },
            textStyle = TextStyle(fontSize = 16.sp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 160.dp),
        )
        // Быстрые теги
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val cps = OverrideTags.cps(e)
            Text(
                "CPS ${"%.1f".format(cps)}",
                color = when { cps > 21 -> Color(0xFFFF6B6B); cps > 17 -> Color(0xFFFFC857); else -> MaterialTheme.colorScheme.onSurfaceVariant },
                style = MaterialTheme.typography.labelMedium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = e.isComment, onCheckedChange = { vm.toggleComment(setOf(e.id)) })
                Text("Коммент.", style = MaterialTheme.typography.labelMedium)
            }
            AssistChip(onClick = { insert("\\N") }, label = { Text("\\N") })
            AssistChip(onClick = { insert("{\\i1}", "{\\i0}") }, label = { Text("курсив") })
            AssistChip(onClick = { insert("{\\b1}", "{\\b0}") }, label = { Text("жирный") })
            AssistChip(onClick = { insert("{\\u1}", "{\\u0}") }, label = { Text("подч.") })
            AssistChip(onClick = { insert("{\\an8}") }, label = { Text("\\an8 вверх") })
            AssistChip(onClick = { insert("{\\fad(200,200)}") }, label = { Text("\\fad") })
            AssistChip(onClick = { setTfv(TextFieldValue(OverrideTags.strip(tfv.text, "\\N").replace(Regex("""\{[^}]*\}"""), ""))) }, label = { Text("убрать теги") })
        }
        HorizontalDivider()
        // Команды над строками
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.move(-1) }) { Icon(Icons.Default.KeyboardArrowUp, "Предыдущая") }
            IconButton(onClick = { vm.move(1) }) { Icon(Icons.Default.KeyboardArrowDown, "Следующая") }
            IconButton(onClick = { vm.playCurrentLine() }, enabled = vm.hasVideo) { Icon(Icons.Default.PlayCircle, "Проиграть строку") }
            SmallTextButton("Нач.←видео", enabled = vm.hasVideo) { vm.setStartFromVideo() }
            SmallTextButton("Кон.←видео", enabled = vm.hasVideo) { vm.setEndFromVideo() }
            IconButton(onClick = { vm.addLineAfter() }) { Icon(Icons.Default.Add, "Добавить строку") }
            SmallTextButton("+ на видео", enabled = vm.hasVideo) { vm.addLineAtVideo() }
            IconButton(onClick = { vm.splitCurrent(tfv.selection.start.takeIf { it in 1 until tfv.text.length }, atVideo = false) }) {
                Icon(Icons.Default.ContentCut, "Разделить по курсору")
            }
            SmallTextButton("Разрез по видео", enabled = vm.hasVideo) {
                vm.splitCurrent(tfv.selection.start.takeIf { it in 1 until tfv.text.length }, atVideo = true)
            }
            IconButton(onClick = { vm.mergeSelected() }) { Icon(Icons.Default.CallMerge, "Склеить") }
            SmallTextButton("Стык со след.") { vm.linkToNext() }
            IconButton(onClick = { vm.duplicateSelected() }) { Icon(Icons.Default.ContentCopy, "Дублировать") }
            IconButton(onClick = { vm.deleteSelected() }) { Icon(Icons.Default.Delete, "Удалить") }
        }
    }
}

@Composable
fun SmallTextButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick, enabled = enabled) {
        Text(text, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ActorField(vm: EditorViewModel, e: SubEvent, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    var text by remember(e.id) { mutableStateOf(e.actor) }
    LaunchedEffect(e.actor) { if (e.actor != text) text = e.actor }
    Box(modifier) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it; vm.setActor(e.id, it) },
            label = { Text("Актёр") },
            singleLine = true,
            trailingIcon = {
                IconButton(onClick = { open = true }) { Icon(Icons.Default.ArrowDropDown, "Список актёров") }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val names = Actors.names(vm.doc)
            if (names.isEmpty()) DropdownMenuItem(text = { Text("Актёров пока нет") }, onClick = { open = false })
            names.forEach { n ->
                DropdownMenuItem(
                    text = { Text(n, color = Color(Actors.colorFor(n))) },
                    onClick = { open = false; text = n; vm.setActor(e.id, n) },
                )
            }
            if (e.actor.isNotEmpty()) DropdownMenuItem(text = { Text("— очистить —") }, onClick = { open = false; text = ""; vm.setActor(e.id, "") })
        }
    }
}
