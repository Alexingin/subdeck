package app.subdeck.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.subdeck.EditorViewModel
import app.subdeck.Screen
import app.subdeck.core.AssColor
import app.subdeck.core.AssStyle
import app.subdeck.core.SubEvent
import app.subdeck.core.Tools

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StylesScreen(vm: EditorViewModel, actions: FileActions) {
    var editing by remember { mutableStateOf<Pair<String?, AssStyle>?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var fontsVersion by remember { mutableIntStateOf(0) }
    val usage = remember(vm.doc) { vm.doc.events.groupingBy { it.style }.eachCount() }
    val userFonts = remember(fontsVersion, vm.message) { vm.fonts.userFamilies() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.screen = Screen.EDITOR }) { Icon(Icons.Default.ArrowBack, "Назад") } },
                title = { Text("Стили") },
                actions = {
                    IconButton(onClick = {
                        editing = null to AssStyle(name = Tools.uniqueStyleName(vm.doc, "Новый стиль"))
                    }) { Icon(Icons.Default.Add, "Новый стиль") }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(vm.doc.styles, key = { it.name }) { s ->
                Card(Modifier.fillMaxWidth().clickable { editing = s.name to s }) {
                    Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${s.fontName}, ${fmtNum(s.fontSize)} · строк: ${usage[s.name] ?: 0}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                                ColorSwatch(s.primary, size = 18)
                                ColorSwatch(s.secondary, size = 18)
                                ColorSwatch(s.outlineColor, size = 18)
                                ColorSwatch(s.back, size = 18)
                            }
                        }
                        Column {
                            IconButton(onClick = { vm.moveStyle(s.name, -1) }) { Icon(Icons.Default.KeyboardArrowUp, "Выше") }
                            IconButton(onClick = { vm.moveStyle(s.name, 1) }) { Icon(Icons.Default.KeyboardArrowDown, "Ниже") }
                        }
                        Column {
                            IconButton(onClick = { editing = s.name to s }) { Icon(Icons.Default.Edit, "Изменить") }
                            IconButton(onClick = { vm.duplicateStyle(s.name) }) { Icon(Icons.Default.ContentCopy, "Копия") }
                        }
                        IconButton(onClick = { deleting = s.name }) { Icon(Icons.Default.Delete, "Удалить") }
                    }
                }
            }
            item {
                SectionTitle("Свои шрифты")
                Text(
                    "Шрифты из скрипта, которых нет в системе, можно импортировать (.ttf/.otf/.ttc). " +
                        "Они используются только для превью в приложении.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(onClick = actions.importFonts, modifier = Modifier.padding(vertical = 8.dp)) {
                    Icon(Icons.Default.FontDownload, null); Spacer(Modifier.width(8.dp)); Text("Импортировать шрифты")
                }
                val missing = remember(vm.doc, fontsVersion, vm.message) {
                    val have = vm.fonts.familyNames().map { it.lowercase() }.toSet()
                    vm.doc.styles.map { it.fontName }.distinct().filter { it.lowercase() !in have && it.lowercase() !in SYSTEM_FONTS }
                }
                if (missing.isNotEmpty()) {
                    Text(
                        "Могут отсутствовать: " + missing.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFC857),
                    )
                }
            }
            items(userFonts, key = { "font:" + it.second }) { (name, file) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f))
                    IconButton(onClick = { vm.fonts.delete(file); fontsVersion++ }) { Icon(Icons.Default.Delete, "Удалить шрифт") }
                }
            }
            item { Spacer(Modifier.padding(32.dp)) }
        }
    }

    editing?.let { (old, style) ->
        StyleEditorDialog(
            vm = vm,
            oldName = old,
            initial = style,
            onDismiss = { editing = null },
            onSave = { vm.saveStyle(old, it); editing = null },
        )
    }
    deleting?.let { name ->
        val used = usage[name] ?: 0
        ConfirmDialog(
            title = "Удалить стиль «$name»?",
            text = if (used > 0) "Его используют строк: $used. Им будет назначен другой стиль." else "Стиль не используется.",
            confirm = "Удалить",
            onDismiss = { deleting = null },
            onConfirm = { vm.deleteStyle(name); deleting = null },
        )
    }
}

private val SYSTEM_FONTS = setOf("arial", "sans-serif", "serif", "monospace", "times new roman", "courier new", "roboto", "helvetica")

private fun fmtNum(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun StyleEditorDialog(
    vm: EditorViewModel,
    oldName: String?,
    initial: AssStyle,
    onDismiss: () -> Unit,
    onSave: (AssStyle) -> Unit,
) {
    var s by remember { mutableStateOf(initial) }
    var colorEdit by remember { mutableStateOf<Int?>(null) }
    var fontMenu by remember { mutableStateOf(false) }
    var previewText by remember { mutableStateOf("Пример текста AaBb 123") }
    val nameTaken = s.name.isBlank() || vm.doc.styles.any { it.name == s.name && it.name != oldName }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.ArrowBack, "Отмена") } },
                    title = { Text(if (oldName == null) "Новый стиль" else "Стиль: $oldName", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    actions = { TextButton(onClick = { onSave(s) }, enabled = !nameTaken) { Text("Сохранить") } },
                )
            },
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
                // Превью
                val (rx, ry) = vm.doc.playRes
                Box(Modifier.fillMaxWidth().aspectRatio((rx.toFloat() / ry).coerceIn(0.5f, 3f)).background(Color(0xFF3A3F4A))) {
                    Canvas(Modifier.fillMaxSize()) {
                        val previewDoc = vm.doc.copy(
                            styles = listOf(s),
                            events = listOf(SubEvent(start = 0, end = 10_000, style = s.name, text = previewText)),
                        )
                        drawIntoCanvas { vm.renderer.render(it.nativeCanvas, previewDoc, 1000, size.width, size.height) }
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                    OutlinedTextField(previewText, { previewText = it }, label = { Text("Текст превью") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        s.name, { s = s.copy(name = it.replace(",", "")) },
                        label = { Text("Название") }, singleLine = true, isError = nameTaken,
                        supportingText = { if (nameTaken) Text("Имя пустое или уже занято") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SectionTitle("Шрифт")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(2f)) {
                            OutlinedTextField(
                                s.fontName, { s = s.copy(fontName = it.replace(",", "")) },
                                label = { Text("Шрифт") }, singleLine = true,
                                trailingIcon = { IconButton(onClick = { fontMenu = true }) { Icon(Icons.Default.ArrowDropDown, null) } },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            DropdownMenu(expanded = fontMenu, onDismissRequest = { fontMenu = false }) {
                                (vm.fonts.familyNames() + listOf("Arial", "Times New Roman", "Courier New", "sans-serif", "serif", "monospace", "sans-serif-condensed", "casual"))
                                    .distinct().forEach { f ->
                                        DropdownMenuItem(text = { Text(f) }, onClick = { s = s.copy(fontName = f); fontMenu = false })
                                    }
                            }
                        }
                        NumberField("Размер", s.fontSize, { s = s.copy(fontSize = it) }, Modifier.weight(1f))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(s.bold, { s = s.copy(bold = !s.bold) }, label = { Text("Жирный") })
                        FilterChip(s.italic, { s = s.copy(italic = !s.italic) }, label = { Text("Курсив") })
                        FilterChip(s.underline, { s = s.copy(underline = !s.underline) }, label = { Text("Подчёркнутый") })
                        FilterChip(s.strikeOut, { s = s.copy(strikeOut = !s.strikeOut) }, label = { Text("Зачёркнутый") })
                    }
                    SectionTitle("Цвета (нажмите, чтобы изменить)")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf("Основной" to s.primary, "Вторичный" to s.secondary, "Контур" to s.outlineColor, "Тень" to s.back)
                            .forEachIndexed { i, (label, c) ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    ColorSwatch(c, size = 40) { colorEdit = i }
                                    Text(label, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                    }
                    SectionTitle("Контур и тень")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Контур", s.outline, { s = s.copy(outline = it.coerceAtLeast(0.0)) }, Modifier.weight(1f))
                        NumberField("Тень", s.shadow, { s = s.copy(shadow = it.coerceAtLeast(0.0)) }, Modifier.weight(1f))
                    }
                    Row(Modifier.clickable { s = s.copy(borderStyle = if (s.borderStyle == 3) 1 else 3) }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = s.borderStyle == 3, onCheckedChange = { s = s.copy(borderStyle = if (it) 3 else 1) })
                        Text("Непрозрачная плашка вместо контура")
                    }
                    SectionTitle("Выравнивание и отступы")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AlignmentPicker(s.alignment) { s = s.copy(alignment = it) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            NumberField("Слева", s.marginL.toDouble(), { s = s.copy(marginL = it.toInt()) }, Modifier.fillMaxWidth(), integer = true)
                            NumberField("Справа", s.marginR.toDouble(), { s = s.copy(marginR = it.toInt()) }, Modifier.fillMaxWidth(), integer = true)
                            NumberField("Вертик.", s.marginV.toDouble(), { s = s.copy(marginV = it.toInt()) }, Modifier.fillMaxWidth(), integer = true)
                        }
                    }
                    SectionTitle("Прочее")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Масштаб X %", s.scaleX, { s = s.copy(scaleX = it) }, Modifier.weight(1f))
                        NumberField("Масштаб Y %", s.scaleY, { s = s.copy(scaleY = it) }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Интервал", s.spacing, { s = s.copy(spacing = it) }, Modifier.weight(1f))
                        NumberField("Поворот °", s.angle, { s = s.copy(angle = it) }, Modifier.weight(1f))
                        NumberField("Кодировка", s.encoding.toDouble(), { s = s.copy(encoding = it.toInt()) }, Modifier.weight(1f), integer = true)
                    }
                    Spacer(Modifier.padding(24.dp))
                }
            }
        }
    }

    colorEdit?.let { idx ->
        val (title, c) = when (idx) {
            0 -> "Основной цвет" to s.primary
            1 -> "Вторичный (караоке)" to s.secondary
            2 -> "Цвет контура" to s.outlineColor
            else -> "Цвет тени / плашки" to s.back
        }
        ColorPickerDialog(title, c, onDismiss = { colorEdit = null }) { picked: AssColor ->
            s = when (idx) {
                0 -> s.copy(primary = picked)
                1 -> s.copy(secondary = picked)
                2 -> s.copy(outlineColor = picked)
                else -> s.copy(back = picked)
            }
            colorEdit = null
        }
    }
}

/** Сетка 3×3 в раскладке нумпада: 7 8 9 / 4 5 6 / 1 2 3. */
@Composable
fun AlignmentPicker(value: Int, onChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(listOf(7, 8, 9), listOf(4, 5, 6), listOf(1, 2, 3)).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { n ->
                    val sel = n == value
                    Box(
                        Modifier.size(40.dp)
                            .background(
                                if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(6.dp),
                            )
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                            .clickable { onChange(n) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("$n", color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
