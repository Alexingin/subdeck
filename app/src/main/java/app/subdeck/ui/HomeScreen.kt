package app.subdeck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.subdeck.EditorViewModel
import app.subdeck.Updater

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: EditorViewModel, actions: FileActions) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("SubDeck") }) },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    "Редактор субтитров ASS / SRT",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.padding(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = actions.openSubtitles, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("Открыть")
                    }
                    FilledTonalButton(onClick = { vm.newDocument() }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.NoteAdd, null); Spacer(Modifier.width(8.dp)); Text("Новый")
                    }
                }
            }
            item { UpdateCard(vm) }
            if (vm.hasAutosave) item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Есть автосохранение", style = MaterialTheme.typography.titleSmall)
                        Text(vm.autosaveLabel, style = MaterialTheme.typography.bodySmall)
                        Row {
                            TextButton(onClick = { vm.restoreAutosave() }) {
                                Icon(Icons.Default.Restore, null); Spacer(Modifier.width(6.dp)); Text("Восстановить")
                            }
                            TextButton(onClick = { vm.discardAutosave() }) { Text("Удалить") }
                        }
                    }
                }
            }
            if (vm.recent.isNotEmpty()) item {
                Text("Недавние", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp))
            }
            items(vm.recent, key = { it.uri }) { r ->
                Card(Modifier.fillMaxWidth().clickable { vm.openRecent(r) }) {
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Subtitles, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            r.name, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 14.dp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        IconButton(onClick = { vm.removeRecent(r) }) { Icon(Icons.Default.Close, "Убрать из списка") }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateCard(vm: EditorViewModel) {
    val u = vm.update
    val highlight = u is EditorViewModel.UpdateState.Available || u is EditorViewModel.UpdateState.Ready ||
        u is EditorViewModel.UpdateState.Downloading
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SystemUpdate, null)
                Text(
                    "  Версия ${Updater.currentVersion}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
            }
            when (u) {
                EditorViewModel.UpdateState.Idle -> {}
                EditorViewModel.UpdateState.Checking -> Text("Проверяю…", style = MaterialTheme.typography.bodySmall)
                EditorViewModel.UpdateState.UpToDate -> Text("Установлена последняя версия", style = MaterialTheme.typography.bodySmall)
                is EditorViewModel.UpdateState.Available -> Text(
                    "Доступна сборка ${u.info.build}" + if (u.info.sizeBytes > 0) " (${u.info.sizeBytes / 1024 / 1024 + 1} МБ)" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
                is EditorViewModel.UpdateState.Downloading -> {
                    Text("Скачиваю сборку ${u.info.build}…", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(progress = { u.progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                }
                is EditorViewModel.UpdateState.Ready -> Text("Сборка ${u.info.build} скачана", style = MaterialTheme.typography.bodySmall)
                is EditorViewModel.UpdateState.Failed -> Text(u.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row {
                when (u) {
                    is EditorViewModel.UpdateState.Available -> Button(onClick = { vm.downloadAndInstall() }) { Text("Скачать и установить") }
                    is EditorViewModel.UpdateState.Ready -> Button(onClick = { vm.downloadAndInstall() }) { Text("Установить") }
                    is EditorViewModel.UpdateState.Downloading, EditorViewModel.UpdateState.Checking -> {}
                    else -> TextButton(onClick = { vm.checkUpdates() }) { Text("Проверить обновления") }
                }
            }
        }
    }
}
