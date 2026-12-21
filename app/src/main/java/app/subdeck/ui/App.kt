package app.subdeck.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.subdeck.EditorViewModel
import app.subdeck.Screen
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Subject
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import app.subdeck.core.SubFormat

/** Действия, требующие системных диалогов выбора файлов. */
class FileActions(
    val openSubtitles: () -> Unit,
    val saveAs: (onDone: (() -> Unit)?) -> Unit,
    val export: (SubFormat) -> Unit,
    val openVideo: () -> Unit,
    val importFonts: () -> Unit,
) {
    /** Сохранить; если файла ещё нет — «Сохранить как». */
    fun save(vm: EditorViewModel, onDone: (() -> Unit)? = null) {
        when {
            vm.srtWouldLoseData -> srtWarning = SrtWarning(onDone)
            !vm.save(onDone) -> saveAs(onDone)
        }
    }

    class SrtWarning(val onDone: (() -> Unit)?)
    var srtWarning by mutableStateOf<SrtWarning?>(null)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun App(vm: EditorViewModel, imeVisible: Boolean = WindowInsets.isImeVisible) {
    var pendingAfterSave by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingExport by remember { mutableStateOf(SubFormat.SRT) }

    val openSubs = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { vm.openSubtitle(it) }
    }
    val saveAsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.saveAs(uri, pendingAfterSave)
        pendingAfterSave = null
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri?.let { vm.exportTo(it, pendingExport) }
    }
    val openVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.setVideo(it) }
    }
    val importFonts = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importFonts(uris)
    }

    val actions = remember {
        FileActions(
            openSubtitles = { openSubs.launch(arrayOf("*/*")) },
            saveAs = { done ->
                pendingAfterSave = done
                val base = vm.fileName.substringBeforeLast('.')
                saveAsLauncher.launch("$base.ass")
            },
            export = { fmt ->
                pendingExport = fmt
                val base = vm.fileName.substringBeforeLast('.')
                exportLauncher.launch("$base.${fmt.ext}")
            },
            openVideo = { openVideo.launch(arrayOf("video/*", "audio/*")) },
            importFonts = { importFonts.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/vnd.ms-opentype", "application/octet-stream", "*/*")) },
        )
    }

    val snackbar = remember { SnackbarHostState() }
    // Ключ эффекта — не само сообщение: его сброс в null отменил бы показ в тот же миг.
    LaunchedEffect(vm) {
        snapshotFlow { vm.message }.filterNotNull().collectLatest { m ->
            vm.message = null
            snackbar.showSnackbar(m)
        }
    }
    LaunchedEffect(vm) {
        snapshotFlow { vm.snack }.filterNotNull().collectLatest { sn ->
            vm.snack = null
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(sn.text, actionLabel = sn.action, duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) sn.onAction()
        }
    }

    var confirmClose by remember { mutableStateOf(false) }
    fun requestClose() { if (vm.dirty) confirmClose = true else vm.closeDocument() }

    val tab = Tab.of(vm.screen)
    val showBar = tab != null && !imeVisible

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                CompositionLocalProvider(LocalHasBottomBar provides showBar, LocalImeVisible provides imeVisible) {
                    when (vm.screen) {
                        Screen.HOME -> HomeScreen(vm, actions)
                        Screen.EDITOR -> {
                            BackHandler { requestClose() }
                            EditorScreen(vm, actions, onClose = { requestClose() })
                        }
                        Screen.STYLES -> {
                            BackHandler { vm.screen = Screen.EDITOR }
                            StylesScreen(vm, actions)
                        }
                        Screen.ACTORS -> {
                            BackHandler { vm.screen = Screen.EDITOR }
                            ActorsScreen(vm)
                        }
                        Screen.DISTRIBUTION -> {
                            BackHandler { vm.screen = Screen.EDITOR }
                            DistributionScreen(vm)
                        }
                        Screen.QUICK_ASSIGN -> {
                            BackHandler { vm.screen = Screen.ACTORS }
                            QuickAssignScreen(vm)
                        }
                    }
                }
                SnackbarHost(
                    snackbar,
                    Modifier.align(Alignment.BottomCenter)
                        .then(if (showBar) Modifier else Modifier.navigationBarsPadding().imePadding())
                        .padding(bottom = 8.dp),
                )
            }
            if (showBar) BottomBar(tab!!) { vm.screen = it.screen }
        }
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("Несохранённые изменения") },
            text = { Text("Сохранить «${vm.fileName}» перед закрытием?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClose = false
                    actions.save(vm) { vm.closeDocument() }
                }) { Text("Сохранить") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmClose = false }) { Text("Отмена") }
                    TextButton(onClick = { confirmClose = false; vm.closeDocument() }) { Text("Не сохранять") }
                }
            },
        )
    }

    vm.pendingOpen?.let { uri ->
        fun proceed() { vm.pendingOpen = null; vm.openSubtitle(uri) }
        AlertDialog(
            onDismissRequest = { vm.pendingOpen = null },
            title = { Text("Открыть другой файл?") },
            text = { Text("В «${vm.fileName}» есть несохранённые изменения.") },
            confirmButton = { TextButton(onClick = { actions.save(vm) { proceed() } }) { Text("Сохранить и открыть") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { vm.pendingOpen = null }) { Text("Отмена") }
                    TextButton(onClick = { proceed() }) { Text("Не сохранять") }
                }
            },
        )
    }

    actions.srtWarning?.let { w ->
        AlertDialog(
            onDismissRequest = { actions.srtWarning = null },
            title = { Text("SRT не сохранит актёров и стили") },
            text = { Text("В формате SRT есть только текст и время. Актёры, стили и комментарии пропадут. Сохранить в ASS?") },
            confirmButton = { TextButton(onClick = { actions.srtWarning = null; actions.saveAs(w.onDone) }) { Text("В ASS") } },
            dismissButton = { TextButton(onClick = { actions.srtWarning = null; vm.save(w.onDone) }) { Text("Всё равно в SRT") } },
        )
    }
}

/** Есть ли под экраном нижняя панель вкладок (тогда экран не добавляет нижний отступ сам). */
val LocalHasBottomBar = staticCompositionLocalOf { false }

/** Открыта ли клавиатура (экраны ужимаются под набор текста). */
val LocalImeVisible = staticCompositionLocalOf { false }

/** Отступы для Scaffold экранов-вкладок. */
@Composable
fun screenInsets(): WindowInsets =
    if (LocalHasBottomBar.current) WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    else ScaffoldDefaults.contentWindowInsets

enum class Tab(val screen: Screen, val title: String, val icon: ImageVector) {
    LINES(Screen.EDITOR, "Строки", Icons.AutoMirrored.Filled.Subject),
    ACTORS(Screen.ACTORS, "Актёры", Icons.Default.Groups),
    DIST(Screen.DISTRIBUTION, "Распред", Icons.Default.Numbers),
    STYLES(Screen.STYLES, "Стили", Icons.Default.Palette);

    companion object {
        fun of(s: Screen): Tab? = entries.firstOrNull { it.screen == s }
    }
}

/** Компактная нижняя панель (ниже стандартной 80dp — место нужнее списку строк). */
@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(cs.surfaceContainerLow)) {
        HorizontalDivider(color = cs.outlineVariant)
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(60.dp)) {
            Tab.entries.forEach { t ->
                val sel = t == current
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .selectable(selected = sel, role = Role.Tab, onClick = { onSelect(t) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.size(width = 52.dp, height = 28.dp)
                            .background(if (sel) cs.primaryContainer else Color.Transparent, MaterialTheme.shapes.large),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(t.icon, null, tint = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        t.title, style = MaterialTheme.typography.labelSmall,
                        color = if (sel) cs.onSurface else cs.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}
