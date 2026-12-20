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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.subdeck.EditorViewModel
import app.subdeck.Screen
import app.subdeck.core.ActorCodes
import app.subdeck.core.Actors

private val JOINERS = listOf("; " to "Иванов; Петров", " / " to "Иванов / Петров", " + " to "Иванов + Петров")

/** Распред: роли → актёры, итог по актёрам, группировки. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DistributionScreen(vm: EditorViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    val saved = remember { ActorCodes.load(vm.doc) }
    val map = remember { mutableStateMapOf<String, String>() }
    var joiner by remember { mutableStateOf("; ") }
    var split by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val filled = map.values.count { it.isNotBlank() }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = { vm.screen = Screen.ACTORS }) { Icon(Icons.Default.ArrowBack, "Назад") } },
                    title = { Text("Распред") },
                    actions = {
                        IconButton(onClick = { shareDistribution(context, vm) }) { Icon(Icons.Default.Share, "Поделиться") }
                        TextButton(enabled = filled > 0, onClick = {
                            vm.actorsFromCodes(map.toMap(), joiner, split)
                            map.clear()
                            tab = 1
                        }) { Text("Применить") }
                    },
                )
                TabRow(selectedTabIndex = tab) {
                    listOf("Роли", "Итог", "Группы").forEachIndexed { i, t ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).imePadding()) {
            when (tab) {
                0 -> RolesTab(vm, map, saved, joiner, { joiner = it }, split, { split = it })
                1 -> SummaryTab(vm, map)
                else -> GroupsTab(vm, map, joiner, split)
            }
        }
    }
}

private fun preview(map: Map<String, String>) = map.filterValues { it.isNotBlank() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RolesTab(
    vm: EditorViewModel,
    map: SnapshotStateMap<String, String>,
    saved: Map<String, String>,
    joiner: String, onJoiner: (String) -> Unit,
    split: Boolean, onSplit: (Boolean) -> Unit,
) {
    val roles = remember(vm.doc) { ActorCodes.collect(vm.doc) }
    // актёры, которых можно подставить одним нажатием
    val suggestions = remember(vm.doc) { (Actors.stored(vm.doc) + saved.values).filter { !ActorCodes.isCodeField(it) }.distinct() }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Text(
                "Роль — то, что сейчас стоит в поле «актёр»: номер, имя персонажа и т.п. Впишите, кто её озвучивает. " +
                    "Несколько ролей в одном поле разделяются «;», «/», «+», «&» или запятой (в файл запятая пишется как «;», иначе ASS ломается) (номера — ещё и пробелом). " +
                    "Пустые поля не трогаются, отменить можно кнопкой «Отменить» в редакторе.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (roles.isEmpty()) item { Text("В строках ещё нет ни одной роли.", modifier = Modifier.padding(vertical = 16.dp)) }
        items(roles, key = { it.code }) { c ->
            val value = map[c.code] ?: ""
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(96.dp).padding(end = 8.dp)) {
                    Text(c.code, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${c.lineCount} стр.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { map[c.code] = it },
                        placeholder = { Text(saved[c.code]?.let { "было: $it" } ?: "Актёр") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (value.isBlank()) {
                        val hint = listOfNotNull(saved[c.code]) + suggestions.filter { it != c.code && it != saved[c.code] }.take(6)
                        if (hint.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            hint.forEach { n ->
                                Text(
                                    n, color = Color(Actors.colorFor(n)), style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.clickable { map[c.code] = n }.padding(4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            SectionTitle("Как писать несколько актёров")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                JOINERS.forEach { (j, label) -> FilterChip(selected = joiner == j && !split, onClick = { onJoiner(j); onSplit(false) }, label = { Text(label) }) }
            }
            Row(Modifier.fillMaxWidth().clickable { onSplit(!split) }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = split, onCheckedChange = onSplit)
                Text("Размножить строку: отдельная копия на каждого актёра")
            }
        }
        item { Box(Modifier.padding(40.dp)) }
    }
}

@Composable
private fun SummaryTab(vm: EditorViewModel, map: Map<String, String>) {
    val pv = preview(map)
    val stats = remember(vm.doc, pv) { ActorCodes.stats(vm.doc, pv) }
    val unassigned = remember(vm.doc) { ActorCodes.unassignedCount(vm.doc) }
    val total = remember(vm.doc) { vm.doc.events.count { !it.isComment } }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Text(
                (if (pv.isNotEmpty()) "С учётом введённого (ещё не применено). " else "") +
                    "Всего реплик: $total, без актёра: $unassigned.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Row(Modifier.padding(vertical = 4.dp)) {
                Text("Актёр", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Text("всего", Modifier.width(52.dp), style = MaterialTheme.typography.labelMedium)
                Text("соло", Modifier.width(52.dp), style = MaterialTheme.typography.labelMedium)
                Text("в группе", Modifier.width(64.dp), style = MaterialTheme.typography.labelMedium)
            }
            HorizontalDivider()
        }
        items(stats, key = { it.name }) { s ->
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(Color(Actors.colorFor(s.name)), CircleShape))
                Text(s.name, Modifier.weight(1f).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${s.total}", Modifier.width(52.dp), fontWeight = FontWeight.Bold)
                Text("${s.solo}", Modifier.width(52.dp))
                Text("${s.inGroups}", Modifier.width(64.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
        item { Box(Modifier.padding(40.dp)) }
    }
}

@Composable
private fun GroupsTab(vm: EditorViewModel, map: Map<String, String>, joiner: String, split: Boolean) {
    val groups = remember(vm.doc) { ActorCodes.groups(vm.doc) }
    val pv = preview(map)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Text(
                if (groups.isEmpty()) "Строк с несколькими ролями нет." else "Сочетания ролей и что из них получится:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        items(groups, key = { it.raw }) { g ->
            val result = if (split) g.codes.map { pv[it]?.trim() ?: it }.distinct().joinToString("  |  ")
            else ActorCodes.resolve(g.raw, pv, joiner)
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(g.raw, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (result != null && result != g.raw) Text("→ $result", color = MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text("${g.lineCount} стр.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
        item { Box(Modifier.padding(40.dp)) }
    }
}
