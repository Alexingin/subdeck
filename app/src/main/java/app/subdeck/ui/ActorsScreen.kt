package app.subdeck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.subdeck.EditorViewModel
import app.subdeck.QaScope
import app.subdeck.Screen
import app.subdeck.core.ActorInfo
import app.subdeck.core.Actors
import app.subdeck.core.OverrideTags

private sealed interface ActorDialog {
    data object Add : ActorDialog
    data class Rename(val name: String) : ActorDialog
    data class Merge(val name: String) : ActorDialog
    data class Delete(val name: String) : ActorDialog
    data object Extract : ActorDialog
    data object FromStyle : ActorDialog
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActorsScreen(vm: EditorViewModel) {
    var dialog by remember { mutableStateOf<ActorDialog?>(null) }
    val actors = remember(vm.doc) { Actors.list(vm.doc) }
    val unassigned = remember(vm.doc) { vm.doc.events.count { !it.isComment && it.actor.isBlank() } }
    val total = remember(vm.doc) { vm.doc.events.count { !it.isComment } }
    val selCount = vm.selection.size
    val context = androidx.compose.ui.platform.LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.screen = Screen.EDITOR }) { Icon(Icons.Default.ArrowBack, "Назад") } },
                title = { Text("Актёры (${actors.size})") },
                actions = {
                    IconButton(onClick = { shareDistribution(context, vm) }) { Icon(Icons.Default.Share, "Поделиться распредом") }
                    IconButton(onClick = { dialog = ActorDialog.Add }) { Icon(Icons.Default.PersonAdd, "Добавить актёра") }
                },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Bolt, null)
                            Text(" Быстрая расстановка", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            "Показываю строку за строкой — нажимаете на актёра, и сразу следующая. " +
                                "Без актёра: $unassigned из $total.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            Button(onClick = { vm.startQuickAssign(QaScope.UNASSIGNED) }, enabled = unassigned > 0) { Text("Без актёра ($unassigned)") }
                            OutlinedButton(onClick = { vm.startQuickAssign(QaScope.ALL) }, enabled = total > 0) { Text("Все строки") }
                            if (selCount > 0) OutlinedButton(onClick = { vm.startQuickAssign(QaScope.SELECTION) }) { Text("Выделенные ($selCount)") }
                        }
                    }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { dialog = ActorDialog.Extract }) {
                        Icon(Icons.Default.AutoFixHigh, null); Text(" Из текста «Имя: …»")
                    }
                    OutlinedButton(onClick = { dialog = ActorDialog.FromStyle }) { Text("Актёр = имя стиля") }
                    OutlinedButton(onClick = { vm.screen = Screen.DISTRIBUTION }) {
                        Icon(Icons.Default.Numbers, null); Text(" Распред: роли → актёры")
                    }
                }
            }
            if (actors.isEmpty()) item {
                Text(
                    "Актёров пока нет. Добавьте их кнопкой сверху — потом удобно расставить через «Быструю расстановку».",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            items(actors, key = { it.name }) { a -> ActorRow(vm, a, selCount) { dialog = it } }
            item { Box(Modifier.padding(32.dp)) }
        }
    }

    when (val d = dialog) {
        null -> {}
        ActorDialog.Add -> TextInputDialog("Новый актёр", label = "Имя", confirm = "Добавить", onDismiss = { dialog = null }) {
            vm.actorAdd(it); dialog = null
        }
        is ActorDialog.Rename -> TextInputDialog("Переименовать «${d.name}»", initial = d.name, label = "Новое имя", onDismiss = { dialog = null }) {
            vm.actorRename(d.name, it); dialog = null
        }
        is ActorDialog.Merge -> MergeDialog(vm, d.name) { dialog = null }
        is ActorDialog.Delete -> {
            val count = actors.firstOrNull { it.name == d.name }?.lineCount ?: 0
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Удалить «${d.name}»?") },
                text = { Text(if (count > 0) "У актёра строк: $count. Поле «актёр» у них будет очищено." else "Строк у актёра нет.") },
                confirmButton = { TextButton(onClick = { vm.actorRemove(d.name, true); dialog = null }) { Text("Удалить") } },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Отмена") } },
            )
        }
        ActorDialog.Extract -> ExtractDialog(vm) { dialog = null }
        ActorDialog.FromStyle -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Актёр = имя стиля") },
            text = { Text("Подходит для скриптов, где персонажи разведены по стилям. Поле «актёр» будет перезаписано.") },
            confirmButton = {
                Row {
                    if (selCount > 0) TextButton(onClick = { vm.actorsFromStyle(true); dialog = null }) { Text("Выделенным ($selCount)") }
                    TextButton(onClick = { vm.actorsFromStyle(false); dialog = null }) { Text("Всем строкам") }
                }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun ActorRow(vm: EditorViewModel, a: ActorInfo, selCount: Int, onDialog: (ActorDialog) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable { menu = true }) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).background(Color(Actors.colorFor(a.name)), CircleShape))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(a.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("строк: ${a.lineCount}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Действия") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (selCount > 0) DropdownMenuItem(
                        text = { Text("Назначить выделенным ($selCount)") },
                        onClick = { menu = false; vm.actorAssign(a.name) },
                    )
                    DropdownMenuItem(text = { Text("Показать только его строки") }, onClick = {
                        menu = false; vm.actorFilter = a.name; vm.screen = Screen.EDITOR
                    })
                    DropdownMenuItem(text = { Text("Выделить его строки") }, onClick = {
                        menu = false; vm.selectActor(a.name); vm.screen = Screen.EDITOR
                    })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Переименовать…") }, onClick = { menu = false; onDialog(ActorDialog.Rename(a.name)) })
                    DropdownMenuItem(text = { Text("Объединить с…") }, onClick = { menu = false; onDialog(ActorDialog.Merge(a.name)) })
                    DropdownMenuItem(text = { Text("Выше в списке") }, onClick = { menu = false; vm.actorMove(a.name, -1) })
                    DropdownMenuItem(text = { Text("Ниже в списке") }, onClick = { menu = false; vm.actorMove(a.name, 1) })
                    DropdownMenuItem(text = { Text("Удалить…") }, onClick = { menu = false; onDialog(ActorDialog.Delete(a.name)) })
                }
            }
        }
    }
}

@Composable
private fun MergeDialog(vm: EditorViewModel, from: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("«$from» → объединить с") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                Actors.names(vm.doc).filter { it != from }.forEach { n ->
                    Text(
                        n, color = Color(Actors.colorFor(n)),
                        modifier = Modifier.fillMaxWidth().clickable { vm.actorMerge(listOf(from), n); onDismiss() }.padding(vertical = 12.dp),
                    )
                }
                Text(
                    "Все строки «$from» получат выбранного актёра, «$from» исчезнет из списка.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtractDialog(vm: EditorViewModel, onDismiss: () -> Unit) {
    var style by remember { mutableStateOf(Actors.PrefixStyle.COLON) }
    var onlySelected by remember { mutableStateOf(false) }
    val found = remember(vm.doc, style, onlySelected) {
        Actors.findPrefixed(vm.doc, style, if (onlySelected) vm.targetIds() else null)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Актёры из текста") },
        text = {
            Column {
                Text("Имя переносится в поле «актёр» и убирается из текста.", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Actors.PrefixStyle.entries.forEach { p ->
                        FilterChip(selected = style == p, onClick = { style = p }, label = { Text(p.title) })
                    }
                    if (vm.selection.isNotEmpty()) FilterChip(selected = onlySelected, onClick = { onlySelected = !onlySelected }, label = { Text("только выделенные") })
                }
                Text("Найдено строк: ${found.size}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    found.take(100).forEach { f ->
                        Row(Modifier.padding(vertical = 3.dp)) {
                            Text(f.actor, color = Color(Actors.colorFor(f.actor)), style = MaterialTheme.typography.labelMedium)
                            Text(" " + OverrideTags.strip(f.newText), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.actorsExtract(found); onDismiss() }, enabled = found.isNotEmpty()) { Text("Применить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Итог распреда текстом — в Telegram, заметки и т.п. */
fun distributionText(vm: EditorViewModel): String {
    val doc = vm.doc
    val stats = app.subdeck.core.ActorCodes.stats(doc)
    val sb = StringBuilder()
    sb.append("Распред: ").append(vm.fileName.substringBeforeLast('.')).append("\n\n")
    stats.forEach { s ->
        sb.append(s.name).append(" — ").append(s.total).append(" стр.")
        if (s.inGroups > 0) sb.append(" (соло ").append(s.solo).append(", в группах ").append(s.inGroups).append(")")
        sb.append("\n")
    }
    val un = app.subdeck.core.ActorCodes.unassignedCount(doc)
    if (un > 0) sb.append("\nБез актёра — ").append(un).append(" стр.")
    sb.append("\nВсего реплик: ").append(doc.events.count { !it.isComment })
    return sb.toString()
}

fun shareDistribution(context: android.content.Context, vm: EditorViewModel) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(android.content.Intent.EXTRA_TEXT, distributionText(vm))
    context.startActivity(android.content.Intent.createChooser(send, "Поделиться распредом"))
}
