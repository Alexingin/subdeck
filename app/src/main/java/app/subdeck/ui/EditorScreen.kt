package app.subdeck.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.subdeck.EditorViewModel
import app.subdeck.Screen
import app.subdeck.core.SubFormat

private enum class EditorDialog { NONE, SHIFT, FIND, PROPS, ASSIGN_ACTOR, PICK_STYLE }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(vm: EditorViewModel, actions: FileActions, onClose: () -> Unit) {
    var dialog by remember { mutableStateOf(EditorDialog.NONE) }
    var menuOpen by remember { mutableStateOf(false) }

    val imeVisible = WindowInsets.isImeVisible
    Scaffold(
        contentWindowInsets = screenInsets(),
        topBar = {
            if (vm.selection.isNotEmpty()) {
                SelectionBar(vm, onAssignActor = { dialog = EditorDialog.ASSIGN_ACTOR }, onPickStyle = { dialog = EditorDialog.PICK_STYLE })
            } else {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Закрыть") } },
                    title = {
                        Text(
                            (if (vm.dirty) "• " else "") + vm.fileName,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    },
                    actions = {
                        IconButton(onClick = { vm.undo() }, enabled = vm.canUndo) { Icon(Icons.Default.Undo, "Отменить") }
                        IconButton(onClick = { vm.redo() }, enabled = vm.canRedo) { Icon(Icons.Default.Redo, "Повторить") }
                        IconButton(onClick = { actions.save(vm) }) { Icon(Icons.Default.Save, "Сохранить") }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "Меню") }
                            EditorMenu(vm, actions, menuOpen, onDismiss = { menuOpen = false }, onDialog = { dialog = it })
                        }
                    },
                )
            }
        },
    ) { pad ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(pad).imePadding()) {
            val landscape = maxWidth > maxHeight
            val h = maxHeight
            if (landscape) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1.1f).fillMaxSize().verticalScroll(rememberScrollState())) {
                        if (vm.videoVisible) {
                            VideoSurface(vm, maxHeight = h * 0.6f)
                            PlayerControls(vm)
                        }
                        LineEditor(vm, compact = imeVisible)
                    }
                    VerticalDivider()
                    Column(Modifier.weight(1f).fillMaxSize()) {
                        FilterBar(vm)
                        LineGrid(vm, Modifier.weight(1f))
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    if (vm.videoVisible) {
                        VideoSurface(vm, maxHeight = h * if (imeVisible) 0.22f else 0.3f)
                        if (!imeVisible) PlayerControls(vm)
                    }
                    LineEditor(vm, Modifier.padding(top = 8.dp, bottom = 4.dp), compact = imeVisible)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    FilterBar(vm)
                    LineGrid(vm, Modifier.weight(1f))
                }
            }
        }
    }

    when (dialog) {
        EditorDialog.SHIFT -> ShiftDialog(vm) { dialog = EditorDialog.NONE }
        EditorDialog.FIND -> FindReplaceDialog(vm) { dialog = EditorDialog.NONE }
        EditorDialog.PROPS -> ScriptPropertiesDialog(vm) { dialog = EditorDialog.NONE }
        EditorDialog.ASSIGN_ACTOR -> ActorPickerSheet(vm, vm.targetIds(), current = "") { dialog = EditorDialog.NONE }
        EditorDialog.PICK_STYLE -> StylePickDialog(vm) { dialog = EditorDialog.NONE }
        EditorDialog.NONE -> {}
    }
}

@Composable
private fun FilterBar(vm: EditorViewModel) {
    val f = vm.actorFilter ?: return
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        InputChip(
            selected = true,
            onClick = { vm.actorFilter = null },
            label = { Text("Только: $f (${vm.visibleEvents().size})") },
            trailingIcon = { Icon(Icons.Default.Close, "Сбросить фильтр") },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(vm: EditorViewModel, onAssignActor: () -> Unit, onPickStyle: () -> Unit) {
    TopAppBar(
        navigationIcon = { IconButton(onClick = { vm.clearSelection() }) { Icon(Icons.Default.Close, "Снять выделение") } },
        title = { Text("Выбрано: ${vm.selection.size}") },
        actions = {
            IconButton(onClick = { vm.selectAll() }) { Icon(Icons.Default.SelectAll, "Выделить все") }
            IconButton(onClick = onAssignActor) { Icon(Icons.Default.Person, "Актёр") }
            IconButton(onClick = onPickStyle) { Icon(Icons.Default.Style, "Стиль") }
            IconButton(onClick = { vm.toggleComment() }) { Icon(Icons.Default.Comment, "Комментарий") }
            IconButton(onClick = { vm.deleteSelected() }) { Icon(Icons.Default.Delete, "Удалить") }
        },
    )
}

@Composable
private fun EditorMenu(
    vm: EditorViewModel,
    actions: FileActions,
    open: Boolean,
    onDismiss: () -> Unit,
    onDialog: (EditorDialog) -> Unit,
) {
    var sortOpen by remember { mutableStateOf(false) }
    DropdownMenu(expanded = open, onDismissRequest = { onDismiss(); sortOpen = false }) {
        if (!sortOpen) {
            MenuItem("Сдвиг времени…", onDismiss) { onDialog(EditorDialog.SHIFT) }
            MenuItem("Найти и заменить…", onDismiss) { onDialog(EditorDialog.FIND) }
            MenuItem("Свойства скрипта…", onDismiss) { onDialog(EditorDialog.PROPS) }
            DropdownMenuItem(text = { Text("Сортировка ›") }, onClick = { sortOpen = true })
            HorizontalDivider()
            MenuItem(if (vm.hasVideo) "Сменить видео…" else "Открыть видео…", onDismiss) { actions.openVideo() }
            if (vm.hasVideo) MenuItem("Закрыть видео", onDismiss) { vm.setVideo(null) }
            MenuItem(if (vm.videoVisible) "Скрыть превью" else "Показать превью", onDismiss) { vm.videoVisible = !vm.videoVisible }
            HorizontalDivider()
            MenuItem("Сохранить как (ASS)…", onDismiss) { actions.saveAs(null) }
            MenuItem("Экспорт в SRT…", onDismiss) { actions.export(SubFormat.SRT) }
            MenuItem("Экспорт в ASS…", onDismiss) { actions.export(SubFormat.ASS) }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Переходить к строке в видео") },
                trailingIcon = { if (vm.seekOnSelect) Icon(Icons.Default.Check, null) },
                onClick = { vm.setSeekOnSelectPref(!vm.seekOnSelect) },
            )
            DropdownMenuItem(
                text = { Text("Две строки текста в таблице") },
                trailingIcon = { if (vm.gridTwoLines) Icon(Icons.Default.Check, null) },
                onClick = { vm.setGridTwoLinesPref(!vm.gridTwoLines) },
            )
        } else {
            DropdownMenuItem(text = { Text("‹ Назад") }, onClick = { sortOpen = false })
            MenuItem("По времени", onDismiss) { vm.sort(0); sortOpen = false }
            MenuItem("По актёру", onDismiss) { vm.sort(1); sortOpen = false }
            MenuItem("По стилю", onDismiss) { vm.sort(2); sortOpen = false }
        }
    }
}

@Composable
private fun MenuItem(text: String, onDismiss: () -> Unit, action: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, onClick = { onDismiss(); action() })
}
