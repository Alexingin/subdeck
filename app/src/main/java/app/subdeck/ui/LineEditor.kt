package app.subdeck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.subdeck.core.ActorCodes
import app.subdeck.EditorViewModel
import app.subdeck.core.Actors
import app.subdeck.core.AssTime
import app.subdeck.core.OverrideTags
import app.subdeck.core.SubEvent
import app.subdeck.ui.theme.Mono
import app.subdeck.ui.theme.StudioColors

/**
 * Панель правки текущей строки.
 * [compact] — режим с открытой клавиатурой: прячем блок таймингов, остаётся текст.
 */
@Composable
fun LineEditor(vm: EditorViewModel, modifier: Modifier = Modifier, compact: Boolean = false) {
    val e = vm.current
    if (e == null) {
        Box(modifier.fillMaxWidth().padding(16.dp)) {
            Text("Нет строк. Нажмите «+», чтобы добавить.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    // Состояние поля привязано к строке; внешние изменения (undo, замена) подтягиваем.
    var tfv by remember(e.id) { mutableStateOf(TextFieldValue(e.text, TextRange(e.text.length))) }
    LaunchedEffect(e.text) {
        if (e.text != tfv.text) {
            val sel = tfv.selection
            tfv = TextFieldValue(e.text, TextRange(sel.start.coerceAtMost(e.text.length), sel.end.coerceAtMost(e.text.length)))
        }
    }
    fun setTfv(raw: TextFieldValue) {
        // Enter на клавиатуре и вставленные переносы -> \N, иначе строка ASS развалится
        val v = if ('\n' !in raw.text) raw else {
            fun fix(s: String) = s.replace("\r", "").replace("\n", "\\N")
            val t = raw.text
            TextFieldValue(fix(t), TextRange(fix(t.take(raw.selection.start)).length, fix(t.take(raw.selection.end)).length))
        }
        tfv = v
        if (v.text != e.text) vm.setText(e.id, v.text)
    }
    fun insert(open: String, close: String = "") {
        val t = tfv.text
        val s = tfv.selection.min
        val en = tfv.selection.max
        val newText = t.substring(0, s) + open + t.substring(s, en) + close + t.substring(en)
        val cursor = if (en > s) en + open.length + close.length else s + open.length
        setTfv(TextFieldValue(newText, TextRange(cursor)))
    }
    var actorFocused by remember { mutableStateOf(false) }
    val splitPos = tfv.selection.start.takeIf { it in 1 until tfv.text.length }

    Column(modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!compact) TimingCard(vm, e)
        MetaRow(vm, e, onActorFocus = { actorFocused = it })
        if (actorFocused) ActorSuggestions(vm, e)
        TextBox(tfv, ::setTfv, e.isComment)
        if (compact && !actorFocused) TagRow(::insert) { setTfv(TextFieldValue(OverrideTags.strip(tfv.text, "\\N").replace(Regex("""\{[^}]*\}"""), ""))) }
        else ActionRow(vm, splitPos)
    }
}

// ---------------------------------------------------------------- тайминги

@Composable
private fun TimingCard(vm: EditorViewModel, e: SubEvent) {
    var editing by remember { mutableStateOf<String?>(null) } // "start" | "end" | "dur"
    val frame = vm.frameStepMs
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
        if (!vm.timingExpanded) {
            // свёрнутый вид: одна строка
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Развернуть тайминги") { vm.toggleTiming() }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(AssTime.format(e.start), style = Mono.medium, modifier = Modifier.clickable { editing = "start" })
                Text("  →  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(AssTime.format(e.end), style = Mono.medium, modifier = Modifier.clickable { editing = "end" })
                Text(
                    "   " + "%.2f".format(e.duration / 1000.0) + " с",
                    style = Mono.medium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Default.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            TimeRow("Начало", e.start, onEdit = { editing = "start" }, onNudge = { vm.nudgeStart(it) }, frame = frame,
                fromVideo = if (vm.hasVideo) ({ vm.setStartFromVideo() }) else null)
            TimeRow("Конец", e.end, onEdit = { editing = "end" }, onNudge = { vm.nudgeEnd(it) }, frame = frame,
                fromVideo = if (vm.hasVideo) ({ vm.setEndFromVideo() }) else null)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Длит.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    AssTime.format(e.duration).removePrefix("0:").removePrefix("00:"),
                    style = Mono.medium,
                    modifier = Modifier.padding(start = 8.dp).clickable(role = Role.Button) { editing = "dur" }.padding(4.dp),
                )
                Spacer(Modifier.weight(1f))
                val cps = OverrideTags.cps(e)
                Text(
                    "CPS ${"%.1f".format(cps)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = when { cps > 21 -> StudioColors.bad; cps > 17 -> StudioColors.warn; else -> MaterialTheme.colorScheme.onSurfaceVariant },
                )
                IconButton(onClick = { vm.toggleTiming() }) {
                    Icon(Icons.Default.KeyboardArrowUp, "Свернуть тайминги", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    editing?.let { which ->
        val (title, value) = when (which) {
            "start" -> "Начало" to e.start
            "end" -> "Конец" to e.end
            else -> "Длительность" to e.duration
        }
        TimeEditDialog(title, value, onDismiss = { editing = null }) { v ->
            when (which) {
                "start" -> vm.setStart(e.id, v)
                "end" -> vm.setEnd(e.id, v)
                else -> vm.setDuration(e.id, v)
            }
            editing = null
        }
    }
}

@Composable
private fun TimeRow(
    label: String, ms: Long, onEdit: () -> Unit, onNudge: (Long) -> Unit, frame: Long, fromVideo: (() -> Unit)?,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Изменить время", onClick = onEdit)
                .padding(vertical = 2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(AssTime.format(ms), style = Mono.large, maxLines = 1)
        }
        NudgeButton("−100") { onNudge(-100) }
        NudgeButton("−к") { onNudge(-frame) }
        if (fromVideo != null) {
            Box(
                Modifier.padding(horizontal = 2.dp, vertical = 2.dp).size(width = 42.dp, height = 40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClickLabel = "$label по кадру видео", onClick = fromVideo),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Download, "$label по кадру видео", tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp)) }
        }
        NudgeButton("+к") { onNudge(frame) }
        NudgeButton("+100") { onNudge(100) }
    }
}

@Composable
private fun NudgeButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.padding(horizontal = 2.dp, vertical = 2.dp).size(width = 42.dp, height = 40.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelMedium) }
}

@Composable
fun TimeEditDialog(title: String, initial: Long, onDismiss: () -> Unit, onConfirm: (Long) -> Unit) {
    var text by remember { mutableStateOf(TextFieldValue(AssTime.format(initial), TextRange(0, AssTime.format(initial).length))) }
    val parsed = parseTimeInput(text.text)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = parsed == null,
                    textStyle = Mono.large,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { parsed?.let(onConfirm) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Text(
                    if (parsed != null) "= " + AssTime.format(parsed) + "   ·   цифрами: 12345 → 0:01:23.45"
                    else "Не похоже на время",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        },
        confirmButton = { TextButton(enabled = parsed != null, onClick = { parsed?.let(onConfirm) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

// ---------------------------------------------------------------- стиль / актёр / комментарий

@Composable
private fun MetaRow(vm: EditorViewModel, e: SubEvent, onActorFocus: (Boolean) -> Unit) {
    var styleMenu by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            AssistChip(
                onClick = { styleMenu = true },
                label = { Text(e.style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 110.dp)) },
                leadingIcon = { Icon(Icons.Default.Style, null, Modifier.size(18.dp)) },
            )
            DropdownMenu(expanded = styleMenu, onDismissRequest = { styleMenu = false }) {
                vm.doc.styles.forEach { s ->
                    DropdownMenuItem(text = { Text(s.name) }, onClick = { styleMenu = false; vm.setStyleFor(setOf(e.id), s.name) })
                }
            }
        }
        ActorInlineField(vm, e, Modifier.weight(1f), onActorFocus)
        IconToggleButton(
            checked = e.isComment,
            onCheckedChange = { vm.toggleComment(setOf(e.id)) },
            colors = IconButtonDefaults.iconToggleButtonColors(
                checkedContainerColor = cs.secondaryContainer, checkedContentColor = cs.onSecondaryContainer,
                contentColor = cs.onSurfaceVariant,
            ),
        ) { Icon(Icons.AutoMirrored.Filled.Comment, if (e.isComment) "Комментарий: да" else "Комментарий: нет") }
    }
}

/** Поле актёра прямо в редакторе. «Ввод» на клавиатуре — следующая строка, курсор остаётся здесь. */
@Composable
private fun ActorInlineField(vm: EditorViewModel, e: SubEvent, modifier: Modifier, onFocus: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var text by remember(e.id) { mutableStateOf(TextFieldValue(e.actor, TextRange(e.actor.length))) }
    LaunchedEffect(e.actor) { if (e.actor != text.text) text = TextFieldValue(e.actor, TextRange(e.actor.length)) }
    val actor = text.text.trim()
    BasicTextField(
        value = text,
        onValueChange = { v -> text = v; if (v.text != e.actor) vm.setActor(e.id, v.text) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
        cursorBrush = SolidColor(cs.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { vm.move(1) }),
        modifier = modifier.heightIn(min = 40.dp).onFocusChanged { onFocus(it.isFocused) },
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp)
                    .background(cs.surfaceContainerHigh, MaterialTheme.shapes.small)
                    .border(1.dp, cs.outlineVariant, MaterialTheme.shapes.small)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (actor.isEmpty()) Icon(Icons.Default.Person, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
                else Box(Modifier.size(10.dp).background(Color(Actors.colorFor(Actors.primaryOf(actor))), CircleShape))
                Box(Modifier.padding(start = 8.dp).weight(1f)) {
                    if (text.text.isEmpty()) Text("Актёр", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    inner()
                }
            }
        },
    )
}

/** Подсказки для поля актёра: подходят к последнему набранному имени. */
@Composable
private fun ActorSuggestions(vm: EditorViewModel, e: SubEvent) {
    val all = remember(vm.doc) { Actors.names(vm.doc) }
    val field = e.actor
    val cut = field.indexOfLast { it in ";,/+&" }
    val prefix = if (cut >= 0) field.substring(0, cut + 1).trimEnd() + " " else ""
    val token = (if (cut >= 0) field.substring(cut + 1) else field).trim()
    val present = ActorCodes.tokens(field).toSet()
    val items = all.filter { n ->
        (n !in present || n == token) && (token.isEmpty() || n.contains(token, ignoreCase = true)) && n != token
    }.sortedBy { if (it.startsWith(token, ignoreCase = true)) 0 else 1 }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (items.isEmpty() && token.isNotEmpty()) {
            Text("новый актёр «$token»", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp))
        }
        items.forEach { n ->
            Row(
                Modifier.heightIn(min = 34.dp)
                    .background(Color(Actors.colorFor(n)).copy(alpha = 0.18f), MaterialTheme.shapes.small)
                    .clickable(role = Role.Button) { vm.setActor(e.id, prefix + n) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(Color(Actors.colorFor(n)), CircleShape))
                Text(n, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
            }
        }
        if (field.isNotBlank() && !field.trimEnd().endsWith(";")) {
            // добавить ещё одного актёра в эту реплику
            Box(
                Modifier.heightIn(min = 34.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.small)
                    .clickable(role = Role.Button) { vm.setActor(e.id, field.trimEnd() + "; ") }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("+ ещё актёр", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

// ---------------------------------------------------------------- текст

@Composable
private fun TextBox(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, isComment: Boolean) {
    val cs = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onChange,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (isComment) cs.onSurfaceVariant else cs.onSurface),
        cursorBrush = SolidColor(cs.primary),
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp, max = 160.dp),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth()
                    .background(cs.surfaceContainerHigh, MaterialTheme.shapes.medium)
                    .border(1.dp, cs.outlineVariant, MaterialTheme.shapes.medium)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (value.text.isEmpty()) Text(if (isComment) "Комментарий" else "Текст реплики", color = cs.onSurfaceVariant)
                inner()
            }
        },
    )
}

@Composable
private fun TagRow(insert: (String, String) -> Unit, clearTags: () -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TagChip("\\N") { insert("\\N", "") }
        TagChip("курсив") { insert("{\\i1}", "{\\i0}") }
        TagChip("жирный") { insert("{\\b1}", "{\\b0}") }
        TagChip("\\an8 вверх") { insert("{\\an8}", "") }
        TagChip("\\fad") { insert("{\\fad(200,200)}", "") }
        TagChip("подчеркн.") { insert("{\\u1}", "{\\u0}") }
        TagChip("убрать теги", onClick = clearTags)
    }
}

@Composable
private fun TagChip(text: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 32.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

// ---------------------------------------------------------------- команды

@Composable
private fun ActionRow(vm: EditorViewModel, splitPos: Int?) {
    var more by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.move(-1) }) { Icon(Icons.Default.KeyboardArrowUp, "Предыдущая строка") }
        IconButton(onClick = { vm.move(1) }) { Icon(Icons.Default.KeyboardArrowDown, "Следующая строка") }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { vm.addLineAfter() }) { Icon(Icons.Default.Add, "Добавить строку") }
        IconButton(onClick = { vm.splitCurrent(splitPos, atVideo = false) }) { Icon(Icons.Default.ContentCut, "Разделить по курсору") }
        IconButton(onClick = { vm.mergeSelected() }) { Icon(Icons.AutoMirrored.Filled.CallMerge, "Склеить со следующей") }
        IconButton(onClick = { vm.deleteSelected() }) { Icon(Icons.Default.Delete, "Удалить") }
        Box {
            IconButton(onClick = { more = true }) { Icon(Icons.Default.MoreHoriz, "Ещё") }
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                DropdownMenuItem(text = { Text("Добавить на кадре видео") }, enabled = vm.hasVideo, onClick = { more = false; vm.addLineAtVideo() })
                DropdownMenuItem(text = { Text("Разрезать по кадру видео") }, enabled = vm.hasVideo, onClick = { more = false; vm.splitCurrent(splitPos, atVideo = true) })
                DropdownMenuItem(text = { Text("Стык со следующей") }, onClick = { more = false; vm.linkToNext() })
                DropdownMenuItem(text = { Text("Дублировать") }, onClick = { more = false; vm.duplicateSelected() })
            }
        }
    }
}
