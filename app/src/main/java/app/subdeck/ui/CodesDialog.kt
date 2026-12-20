package app.subdeck.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.subdeck.EditorViewModel
import app.subdeck.core.ActorCodes
import app.subdeck.core.Actors

private val JOINERS = listOf(", " to "Иванов, Петров", " / " to "Иванов / Петров", " + " to "Иванов + Петров", " и " to "Иванов и Петров")

/** «Номер → имя»: превращает распред цифрами в фамилии, пары подставляются сами. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CodesDialog(vm: EditorViewModel, onDismiss: () -> Unit) {
    val codes = remember { ActorCodes.collect(vm.doc) }
    val groups = remember { ActorCodes.groups(vm.doc) }
    val saved = remember { ActorCodes.load(vm.doc) }
    val map = remember { mutableStateMapOf<String, String>().apply { codes.forEach { put(it.code, saved[it.code] ?: "") } } }
    var joiner by remember { mutableStateOf(", ") }
    var split by remember { mutableStateOf(false) }
    val existing = remember { Actors.names(vm.doc).filter { !ActorCodes.isCodeField(it) } }
    val base = remember { ActorCodes.baseCodes(vm.doc) }
    val filled = map.values.count { it.isNotBlank() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Закрыть") } },
                    title = { Text("Номера → имена") },
                    actions = {
                        TextButton(enabled = filled > 0, onClick = {
                            vm.actorsFromCodes(map.toMap(), joiner, split); onDismiss()
                        }) { Text("Применить") }
                    },
                )
            },
        ) { pad ->
            LazyColumn(
                Modifier.fillMaxSize().padding(pad).imePadding().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    Text(
                        "Экспериментально. Впишите имя для каждого номера — строки с несколькими номерами " +
                            "(«2 5», «2, 5», «1 2 3»; слитное «25» — это номер 25) получат всех актёров сразу. Пустые номера не трогаются. " +
                            "Отменить можно кнопкой «Отменить» в редакторе.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(codes, key = { it.code }) { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(64.dp)) {
                            Text(c.code, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("${c.lineCount} стр.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(Modifier.weight(1f)) {
                            OutlinedTextField(
                                value = map[c.code] ?: "",
                                onValueChange = { map[c.code] = it },
                                placeholder = { Text("Фамилия") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if ((map[c.code] ?: "").isBlank() && existing.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    existing.take(8).forEach { n ->
                                        Text(
                                            n, color = Color(Actors.colorFor(n)),
                                            style = MaterialTheme.typography.labelMedium,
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
                        JOINERS.forEach { (j, label) -> FilterChip(selected = joiner == j && !split, onClick = { joiner = j; split = false }, label = { Text(label) }) }
                    }
                    Row(Modifier.fillMaxWidth().clickable { split = !split }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = split, onCheckedChange = { split = it })
                        Text("Размножить строку: отдельная копия на каждого актёра")
                    }
                }
                if (groups.isNotEmpty()) {
                    item { SectionTitle("Пары и группы — что получится") }
                    items(groups, key = { "g:" + it.raw }) { g ->
                        val result = if (split) g.codes.map { map[it]?.trim()?.ifEmpty { null } ?: it }.distinct().joinToString("  |  ")
                        else ActorCodes.resolve(g.raw, map, base + map.filterValues { it.isNotBlank() }.keys, joiner) ?: g.raw
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                            Text(g.raw, Modifier.width(80.dp), style = MaterialTheme.typography.titleSmall)
                            Text("→ ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(result, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${g.lineCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
                item { Box(Modifier.padding(40.dp)) }
            }
        }
    }
}
