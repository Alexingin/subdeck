package app.subdeck.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.subdeck.EditorViewModel
import app.subdeck.Screen
import app.subdeck.core.ActorCodes
import app.subdeck.core.Actors
import app.subdeck.core.AssTime
import app.subdeck.core.OverrideTags
import app.subdeck.core.SubEvent

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickAssignScreen(vm: EditorViewModel) {
    var addDialog by remember { mutableStateOf(false) }
    val e = vm.qaCurrent
    val total = vm.qaIds.size
    val done = vm.qaIndex >= total

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.screen = Screen.ACTORS }) { Icon(Icons.Default.ArrowBack, "Назад") } },
                title = { Text(if (done) "Готово" else "Строка ${vm.qaIndex + 1} из $total") },
                actions = {
                    IconButton(onClick = { vm.undo() }, enabled = vm.canUndo) { Icon(Icons.Default.Undo, "Отменить") }
                    if (vm.hasVideo) IconButton(onClick = { vm.setQaAutoPlayPref(!vm.qaAutoPlay) }) {
                        Icon(if (vm.qaAutoPlay) Icons.Default.VolumeUp else Icons.Default.VolumeOff, "Автовоспроизведение")
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            LinearProgressIndicator(
                progress = { if (total == 0) 1f else vm.qaIndex.toFloat() / total },
                modifier = Modifier.fillMaxWidth(),
            )
            if (vm.hasVideo) VideoSurface(vm, maxHeight = 180.dp)

            if (done || e == null) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (total == 0) "Нет строк для расстановки" else "Все строки пройдены 🎉", style = MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
                        if (total > 0) OutlinedButton(onClick = { vm.qaPrev() }) { Text("← К последней") }
                        Button(onClick = { vm.screen = Screen.EDITOR }) { Text("В редактор") }
                    }
                }
            } else {
                QaBody(vm, e) { addDialog = true }
            }
        }
    }

    if (addDialog) {
        TextInputDialog("Новый актёр", label = "Имя", confirm = "Назначить", onDismiss = { addDialog = false }) {
            addDialog = false
            vm.qaAssign(it)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.QaBody(vm: EditorViewModel, e: SubEvent, onAdd: () -> Unit) {

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                val idx = vm.doc.eventIndex(e.id)
                vm.doc.events.getOrNull(idx - 1)?.let { ContextLine(it) }
                Card(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${AssTime.format(e.start)} → ${AssTime.format(e.end)}",
                                fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (vm.hasVideo) IconButton(onClick = { vm.qaReplay() }) { Icon(Icons.Default.Replay, "Прослушать") }
                        }
                        Text(OverrideTags.strip(e.text, "\n"), fontSize = 20.sp, lineHeight = 26.sp)
                        Text(
                            if (e.actor.isBlank()) "актёр не назначен" else "сейчас: ${e.actor}",
                            color = if (e.actor.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Color(Actors.colorFor(e.actor.trim())),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                vm.doc.events.getOrNull(idx + 1)?.let { ContextLine(it) }
                vm.doc.events.getOrNull(idx + 2)?.let { ContextLine(it) }
            }

            // Кнопки актёров
            Column(
                Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Actors.names(vm.doc).forEach { n ->
                        val c = Color(Actors.colorFor(n))
                        val isCurrent = ActorCodes.hasActor(e.actor, n)
                        Button(
                            onClick = { vm.qaAssign(n) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isCurrent) c else c.copy(alpha = 0.22f),
                                contentColor = if (isCurrent) Color.Black else MaterialTheme.colorScheme.onSurface,
                            ),
                            border = BorderStroke(1.dp, c),
                        ) { Text(n, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    OutlinedButton(onClick = { onAdd() }) { Text("+ Новый") }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = { vm.qaPrev() }, enabled = vm.qaIndex > 0) { Text("← Назад") }
                TextButton(onClick = { vm.qaRepeatPrevious() }) { Text("Как пред.") }
                TextButton(onClick = { vm.qaClear() }) { Text("Очистить") }
                TextButton(onClick = { vm.qaNext() }) { Text("Пропуск →") }
            }
            Box(Modifier.padding(bottom = 8.dp))
}

@Composable
private fun ContextLine(e: SubEvent) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Text(
            e.actor.ifBlank { "—" },
            color = if (e.actor.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Color(Actors.colorFor(e.actor.trim())),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.35f).padding(end = 8.dp),
        )
        Text(
            OverrideTags.strip(e.text, " / "),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
