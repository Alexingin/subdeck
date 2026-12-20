package app.subdeck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.subdeck.EditorViewModel
import app.subdeck.core.ActorCodes
import app.subdeck.core.Actors

/**
 * Выбор актёра для строк [ids]. Нажатие — назначить и закрыть.
 * Переключатель «несколько» — собрать группу («Петров; Сидоров»).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActorPickerSheet(vm: EditorViewModel, ids: Set<Long>, current: String, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val names = remember(vm.doc) { Actors.names(vm.doc) }
    val initial = remember { ActorCodes.tokens(current) }
    var multi by remember { mutableStateOf(initial.size > 1) }
    val picked = remember { mutableStateListOf<String>().apply { addAll(initial) } }
    var newName by remember { mutableStateOf("") }

    fun assign(value: String) { vm.actorAssign(value, ids); onDismiss() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding().imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (ids.size > 1) "Актёр для ${ids.size} строк" else "Актёр",
                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
                Text("несколько", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Switch(checked = multi, onCheckedChange = { multi = it }, modifier = Modifier.padding(start = 8.dp))
            }
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                if (names.isEmpty()) Text("Актёров пока нет — впишите имя ниже.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    names.forEach { n ->
                        val sel = n in picked
                        FilterChip(
                            selected = sel,
                            onClick = {
                                if (multi) { if (sel) picked.remove(n) else picked.add(n) } else assign(n)
                            },
                            label = { Text(n) },
                            leadingIcon = { Box(Modifier.size(10.dp).background(Color(Actors.colorFor(n)), CircleShape)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(Actors.colorFor(n)).copy(alpha = 0.25f),
                            ),
                        )
                    }
                }
            }
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text("Новый актёр") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    val n = newName.trim()
                    if (n.isNotEmpty()) { if (multi) { picked.add(n); newName = "" } else assign(n) }
                }),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { assign("") }) { Text("Очистить") }
                Box(Modifier.weight(1f))
                if (multi) {
                    Button(onClick = {
                        val all = (picked + listOfNotNull(newName.trim().ifEmpty { null })).distinct()
                        assign(all.joinToString("; "))
                    }) { Text("Готово (${picked.size + if (newName.isBlank()) 0 else 1})") }
                } else if (newName.isNotBlank()) {
                    Button(onClick = { assign(newName.trim()) }) { Text("Назначить") }
                }
            }
        }
    }
}
