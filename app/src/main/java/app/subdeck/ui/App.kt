package app.subdeck.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.unit.dp
import app.subdeck.EditorViewModel
import app.subdeck.Screen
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
        if (!vm.save(onDone)) saveAs(onDone)
    }
}

@Composable
fun App(vm: EditorViewModel) {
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
        if (uris.isNotEmpty()) {
            val n = vm.fonts.import(uris)
            vm.message = if (n > 0) "Импортировано шрифтов: $n" else "Не удалось прочитать шрифты (нужны .ttf/.otf/.ttc)"
        }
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
    LaunchedEffect(vm.message) {
        val m = vm.message ?: return@LaunchedEffect
        vm.message = null
        snackbar.showSnackbar(m)
    }

    var confirmClose by remember { mutableStateOf(false) }
    fun requestClose() { if (vm.dirty) confirmClose = true else vm.closeDocument() }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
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
                    BackHandler { vm.screen = Screen.ACTORS }
                    DistributionScreen(vm)
                }
                Screen.QUICK_ASSIGN -> {
                    BackHandler { vm.screen = Screen.ACTORS }
                    QuickAssignScreen(vm)
                }
            }
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 8.dp),
            )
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
                Box {
                    TextButton(onClick = { confirmClose = false; vm.closeDocument() }) { Text("Не сохранять") }
                }
            },
        )
    }
}
