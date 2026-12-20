package app.subdeck

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import app.subdeck.core.Actors
import app.subdeck.render.AssRenderer
import app.subdeck.render.FontManager
import app.subdeck.core.AssStyle
import app.subdeck.core.History
import app.subdeck.core.ShiftTarget
import app.subdeck.core.SubEvent
import app.subdeck.core.SubFormat
import app.subdeck.core.SubtitleDocument
import app.subdeck.core.SubtitleIO
import app.subdeck.core.Tools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class Screen { HOME, EDITOR, STYLES, ACTORS, QUICK_ASSIGN, DISTRIBUTION }

enum class ShiftScope(val title: String) { ALL("Все строки"), SELECTED("Выделенные"), FROM_CURRENT("От текущей и дальше") }

enum class QaScope(val title: String) { UNASSIGNED("Только без актёра"), ALL("Все строки"), SELECTION("Выделенные") }

class EditorViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val fonts = FontManager(app)
    val renderer = AssRenderer(fonts)
    private val history = History(SubtitleDocument.newDocument())

    var doc by mutableStateOf(history.current); private set
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    var dirty by mutableStateOf(false); private set

    var screen by mutableStateOf(Screen.HOME)
    var fileUri by mutableStateOf<Uri?>(null); private set
    var fileName by mutableStateOf("Без названия.ass"); private set
    var fileFormat by mutableStateOf(SubFormat.ASS); private set

    var currentId by mutableStateOf<Long?>(null); private set
    var selection by mutableStateOf<Set<Long>>(emptySet()); private set
    var actorFilter by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)

    /** Сообщение с кнопкой действия (например, «Вернуть»). */
    data class Snack(val text: String, val action: String, val onAction: () -> Unit)
    var snack by mutableStateOf<Snack?>(null)

    /** Номер «запроса прокрутки» таблицы к текущей строке. */
    var scrollRequest by mutableStateOf(0); private set

    var recent by mutableStateOf(prefs.recent()); private set

    /** Проигрывать строку целиком при её выборе в списке / переходе ↑↓. */
    var autoPlayOnSelect by mutableStateOf(prefs.autoPlayOnSelect); private set
    fun toggleAutoPlayOnSelect() {
        autoPlayOnSelect = !autoPlayOnSelect
        prefs.autoPlayOnSelect = autoPlayOnSelect
        message = if (autoPlayOnSelect) "Автопроигрывание строки при выборе: включено" else "Автопроигрывание выключено"
    }

    var timingExpanded by mutableStateOf(prefs.timingExpanded); private set
    fun toggleTiming() { timingExpanded = !timingExpanded; prefs.timingExpanded = timingExpanded }

    var gridTwoLines by mutableStateOf(prefs.gridTwoLines); private set
    fun setGridTwoLinesPref(v: Boolean) { gridTwoLines = v; prefs.gridTwoLines = v }
    var seekOnSelect by mutableStateOf(prefs.seekOnSelect); private set
    fun setSeekOnSelectPref(v: Boolean) { seekOnSelect = v; prefs.seekOnSelect = v }
    var hasAutosave by mutableStateOf(autosaveFile().exists()); private set

    // ---------------- Видео ----------------
    var videoUri by mutableStateOf<Uri?>(null); private set
    var videoName by mutableStateOf<String?>(null); private set
    var positionMs by mutableStateOf(0L); private set
    var durationMs by mutableStateOf(0L); private set
    var isPlaying by mutableStateOf(false); private set
    var videoWidth by mutableStateOf(0); private set
    var videoHeight by mutableStateOf(0); private set
    var videoVisible by mutableStateOf(true)
    private var stopAtMs: Long? = null

    private var _player: ExoPlayer? = null
    val player: ExoPlayer
        get() = _player ?: ExoPlayer.Builder(getApplication()).build().also { p ->
            _player = p
            // встроенные дорожки субтитров видео не показываем — рисуем свои
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            p.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
                override fun onVideoSizeChanged(size: VideoSize) {
                    if (size.width > 0 && size.height > 0) {
                        // учитываем неквадратные пиксели
                        videoWidth = (size.width * size.pixelWidthHeightRatio).toInt()
                        videoHeight = size.height
                    }
                }
                override fun onPlaybackStateChanged(state: Int) {
                    val d = p.duration
                    if (d != C.TIME_UNSET && d > 0) durationMs = d
                }
                override fun onPlayerError(error: PlaybackException) {
                    message = "Не удалось воспроизвести видео: ${error.errorCodeName}"
                }
            })
            startPositionLoop()
        }

    val hasVideo: Boolean get() = videoUri != null

    /** Длительность кадра (мс) по частоте кадров видео, по умолчанию 23.976. */
    val frameMs: Double
        get() {
            val fps = _player?.videoFormat?.frameRate?.takeIf { it > 1f } ?: 23.976f
            return 1000.0 / fps
        }

    private fun startPositionLoop() {
        viewModelScope.launch {
            while (isActive) {
                val p = _player
                if (p != null && p.isPlaying) {
                    val pos = p.currentPosition
                    positionMs = pos
                    stopAtMs?.let { if (pos >= it) { p.pause(); stopAtMs = null } }
                }
                delay(16)
            }
        }
    }

    // ---------------- Документ и история ----------------

    fun commit(newDoc: SubtitleDocument, coalesceKey: String? = null) {
        if (newDoc == doc) return
        history.commit(newDoc, coalesceKey)
        applyHistory()
        dirty = true
        scheduleAutosave()
    }

    private fun applyHistory() {
        doc = history.current
        canUndo = history.canUndo
        canRedo = history.canRedo
        val ids = doc.events.map { it.id }.toHashSet()
        if (currentId !in ids) currentId = doc.events.firstOrNull()?.id
        if (selection.any { it !in ids }) selection = selection.filter { it in ids }.toSet()
    }

    fun undo() { if (history.undo() != null) { applyHistory(); dirty = true; scheduleAutosave() } }
    fun redo() { if (history.redo() != null) { applyHistory(); dirty = true; scheduleAutosave() } }

    val current: SubEvent? get() = currentId?.let { id -> doc.events.firstOrNull { it.id == id } }

    /** Выделение, к которому применяются команды: выделенные строки или текущая. */
    fun targetIds(): Set<Long> = selection.ifEmpty { setOfNotNull(currentId) }

    fun visibleEvents(): List<SubEvent> {
        val f = actorFilter ?: return doc.events
        return doc.events.filter { app.subdeck.core.ActorCodes.hasActor(it.actor, f) }
    }

    // ---------------- Выделение / навигация ----------------

    fun select(id: Long, seek: Boolean = seekOnSelect || !hasVideo) {
        if (currentId != id) history.breakCoalescing()
        currentId = id
        if (selection.isNotEmpty() && id !in selection) selection = emptySet()
        val e = doc.events.firstOrNull { it.id == id } ?: return
        if (autoPlayOnSelect && hasVideo) playRange(e.start, e.end)
        else if (seek) seekTo(e.start, pause = true)
    }

    fun toggleSelect(id: Long) {
        val base = if (selection.isEmpty()) setOfNotNull(currentId) else selection
        selection = if (id in base) base - id else base + id
        currentId = id
    }

    fun selectAll() { selection = visibleEvents().map { it.id }.toSet() }
    fun clearSelection() { selection = emptySet() }
    fun selectActor(name: String) {
        selection = doc.events.filter { app.subdeck.core.ActorCodes.hasActor(it.actor, name) }.map { it.id }.toSet()
        selection.firstOrNull()?.let { currentId = it; scrollRequest++ }
    }

    fun move(delta: Int) {
        val list = visibleEvents()
        if (list.isEmpty()) return
        val i = list.indexOfFirst { it.id == currentId }
        val j = (if (i < 0) 0 else i + delta).coerceIn(0, list.size - 1)
        selection = emptySet()
        select(list[j].id)
        scrollRequest++
    }

    // ---------------- Правка строк ----------------

    private fun updateEvent(id: Long, key: String?, f: (SubEvent) -> SubEvent) {
        val idx = doc.eventIndex(id)
        if (idx < 0) return
        val list = doc.events.toMutableList()
        list[idx] = f(list[idx])
        commit(doc.copy(events = list), key)
    }

    fun setText(id: Long, text: String) = updateEvent(id, "text:$id") { it.copy(text = text) }
    fun setActor(id: Long, actor: String) = updateEvent(id, "actor:$id") { it.copy(actor = actor) }
    fun setEffect(id: Long, v: String) = updateEvent(id, "effect:$id") { it.copy(effect = v) }
    fun setLayer(id: Long, v: Int) = updateEvent(id, null) { it.copy(layer = v) }

    fun setStyleFor(ids: Set<Long>, style: String) =
        commit(doc.copy(events = doc.events.map { if (it.id in ids) it.copy(style = style) else it }))

    fun setStart(id: Long, ms: Long) = updateEvent(id, null) {
        val s = ms.coerceAtLeast(0); it.copy(start = s, end = maxOf(it.end, s))
    }

    fun setEnd(id: Long, ms: Long) = updateEvent(id, null) {
        val e = ms.coerceAtLeast(0); it.copy(end = e, start = minOf(it.start, e))
    }

    fun setDuration(id: Long, ms: Long) = updateEvent(id, null) { it.copy(end = it.start + ms.coerceAtLeast(0)) }

    fun toggleComment(ids: Set<Long> = targetIds()) {
        val allComment = doc.events.filter { it.id in ids }.all { it.isComment }
        commit(doc.copy(events = doc.events.map { if (it.id in ids) it.copy(isComment = !allComment) else it }))
    }

    fun setStartFromVideo() = currentId?.let { setStart(it, positionMs) }
    fun setEndFromVideo() = currentId?.let { setEnd(it, positionMs) }

    fun addLineAfter() {
        val (d, id) = Tools.insertAfter(doc, currentId)
        commit(d)
        selection = emptySet(); currentId = id; scrollRequest++
    }

    fun addLineAtVideo() {
        val (d, id) = Tools.insertAfter(doc, currentId)
        val dd = d.copy(events = d.events.map { if (it.id == id) it.copy(start = positionMs, end = positionMs + 2000) else it })
        commit(dd)
        selection = emptySet(); currentId = id; scrollRequest++
    }

    fun deleteSelected() {
        val ids = targetIds()
        if (ids.isEmpty()) return
        val list = doc.events
        val firstIdx = list.indexOfFirst { it.id in ids }
        commit(Tools.delete(doc, ids))
        selection = emptySet()
        currentId = doc.events.getOrNull(firstIdx.coerceAtMost(doc.events.size - 1))?.id
        message = "Удалено строк: ${ids.size}"
    }

    /** Удаление одной строки свайпом — с кнопкой «Вернуть». */
    fun deleteWithUndo(id: Long) {
        val idx = doc.eventIndex(id)
        if (idx < 0) return
        commit(Tools.delete(doc, setOf(id)))
        if (currentId == id || currentId == null) currentId = doc.events.getOrNull(idx.coerceAtMost(doc.events.size - 1))?.id
        selection = selection - id
        snack = Snack("Строка ${idx + 1} удалена", "Вернуть") { undo() }
    }

    /** Сдвиг начала/конца текущей строки на [deltaMs]. */
    fun nudgeStart(deltaMs: Long) { current?.let { setStart(it.id, it.start + deltaMs) } }
    fun nudgeEnd(deltaMs: Long) { current?.let { setEnd(it.id, it.end + deltaMs) } }
    val frameStepMs: Long get() = Math.round(frameMs)

    fun duplicateSelected() { commit(Tools.duplicate(doc, targetIds())) }

    fun splitCurrent(textPos: Int?, atVideo: Boolean) {
        val id = currentId ?: return
        val at = if (atVideo) positionMs else null
        val (d, newId) = Tools.split(doc, id, textPos, at)
        commit(d)
        newId?.let { currentId = it; scrollRequest++ }
    }

    fun mergeSelected() {
        val ids = if (selection.size >= 2) selection else {
            val i = doc.eventIndex(currentId ?: return)
            val next = doc.events.getOrNull(i + 1) ?: return
            setOf(currentId!!, next.id)
        }
        val (d, id) = Tools.merge(doc, ids)
        commit(d)
        selection = emptySet()
        id?.let { currentId = it }
    }

    /** Склеить время: конец текущей = начало следующей. */
    fun linkToNext() {
        val i = doc.eventIndex(currentId ?: return)
        val next = doc.events.getOrNull(i + 1) ?: return
        setEnd(doc.events[i].id, next.start)
    }

    fun shift(deltaMs: Long, target: ShiftTarget, scope: ShiftScope) {
        val ids: Set<Long>? = when (scope) {
            ShiftScope.ALL -> null
            ShiftScope.SELECTED -> targetIds()
            ShiftScope.FROM_CURRENT -> {
                val i = doc.eventIndex(currentId ?: return)
                doc.events.drop(maxOf(i, 0)).map { it.id }.toSet()
            }
        }
        commit(Tools.shift(doc, ids, deltaMs, target))
        message = "Сдвинуто на ${if (deltaMs >= 0) "+" else ""}${deltaMs} мс"
    }

    fun sort(kind: Int) {
        commit(when (kind) { 1 -> Tools.sortByActor(doc); 2 -> Tools.sortByStyle(doc); else -> Tools.sortByTime(doc) })
        scrollRequest++
    }

    fun findNext(o: Tools.FindOptions): Boolean {
        val from = doc.eventIndex(currentId ?: -1)
        val i = Tools.findNext(doc, o, from)
        if (i < 0) { message = "Ничего не найдено"; return false }
        actorFilter = null
        selection = emptySet()
        select(doc.events[i].id)
        scrollRequest++
        return true
    }

    fun replaceAll(o: Tools.FindOptions, replacement: String, onlySelected: Boolean) {
        val (d, n) = Tools.replaceAll(doc, o, replacement, if (onlySelected) targetIds() else null)
        commit(d)
        message = "Замен: $n"
    }

    fun updateScriptInfo(values: Map<String, String?>) {
        var d = doc
        values.forEach { (k, v) -> d = d.withInfo(k, v) }
        commit(d)
    }

    // ---------------- Стили ----------------

    fun saveStyle(oldName: String?, style: AssStyle) {
        if (oldName == null) commit(doc.copy(styles = doc.styles + style))
        else commit(Tools.renameStyle(doc, oldName, style))
    }

    fun deleteStyle(name: String) {
        val replacement = doc.styles.firstOrNull { it.name != name }?.name ?: "Default"
        var d = Tools.deleteStyle(doc, name, replacement)
        if (d.styles.isEmpty()) d = d.copy(styles = listOf(AssStyle()))
        commit(d)
    }

    fun duplicateStyle(name: String) {
        val s = doc.styles.firstOrNull { it.name == name } ?: return
        val copy = s.copy(name = Tools.uniqueStyleName(doc, s.name + " copy"))
        val idx = doc.styles.indexOf(s)
        val list = doc.styles.toMutableList().apply { add(idx + 1, copy) }
        commit(doc.copy(styles = list))
    }

    fun moveStyle(name: String, delta: Int) {
        val l = doc.styles.toMutableList()
        val i = l.indexOfFirst { it.name == name }
        if (i < 0) return
        val j = (i + delta).coerceIn(0, l.size - 1)
        val s = l.removeAt(i); l.add(j, s)
        commit(doc.copy(styles = l))
    }

    // ---------------- Актёры ----------------

    fun actorAdd(name: String) = commit(Actors.add(doc, name))
    fun actorRename(old: String, new: String) {
        commit(Actors.rename(doc, old, new))
        if (actorFilter == old) actorFilter = new.trim()
    }
    fun actorMerge(from: Collection<String>, into: String) = commit(Actors.merge(doc, from, into))
    fun actorRemove(name: String, clearLines: Boolean) {
        commit(Actors.remove(doc, name, clearLines))
        if (actorFilter == name) actorFilter = null
    }
    fun actorMove(name: String, delta: Int) = commit(Actors.moveInList(doc, name, delta))
    fun actorAssign(actor: String, ids: Set<Long> = targetIds()) = commit(Actors.assign(doc, ids, actor))
    fun actorsFromStyle(onlySelected: Boolean) = commit(Actors.fromStyle(doc, if (onlySelected) targetIds() else null))
    fun actorsFromCodes(map: Map<String, String>, joiner: String, split: Boolean) {
        val (d, n) = app.subdeck.core.ActorCodes.apply(doc, map, joiner, split)
        commit(d)
        message = "Расписано строк: $n"
    }

    fun actorsExtract(items: List<Actors.Extracted>) {
        commit(Actors.applyExtracted(doc, items))
        message = "Актёров расставлено: ${items.size}"
    }

    // ---------------- Быстрая расстановка ----------------

    var qaIds by mutableStateOf<List<Long>>(emptyList()); private set
    var qaIndex by mutableStateOf(0); private set
    var qaScope by mutableStateOf(QaScope.UNASSIGNED); private set
    var qaAutoPlay by mutableStateOf(prefs.qaAutoPlay)
        private set

    fun setQaAutoPlayPref(v: Boolean) { qaAutoPlay = v; prefs.qaAutoPlay = v }

    fun startQuickAssign(scope: QaScope) {
        qaScope = scope
        val events = doc.events.filter { !it.isComment }
        qaIds = when (scope) {
            QaScope.UNASSIGNED -> events.filter { it.actor.isBlank() }
            QaScope.ALL -> events
            QaScope.SELECTION -> events.filter { it.id in targetIds() }
        }.map { it.id }
        // начинаем с текущей строки, если она в списке
        qaIndex = qaIds.indexOf(currentId).coerceAtLeast(0)
        screen = Screen.QUICK_ASSIGN
        qaOnMove()
    }

    val qaCurrent: SubEvent? get() = qaIds.getOrNull(qaIndex)?.let { id -> doc.events.firstOrNull { it.id == id } }

    private fun qaOnMove() {
        val e = qaCurrent ?: return
        currentId = e.id
        if (hasVideo) {
            if (qaAutoPlay) playRange(e.start, e.end) else seekTo(e.start, pause = true)
        } else positionMs = e.start
    }

    fun qaAssign(actor: String) {
        val e = qaCurrent ?: return
        commit(Actors.assign(doc, setOf(e.id), actor))
        qaNext()
    }

    fun qaRepeatPrevious() {
        val e = qaCurrent ?: return
        val idx = doc.eventIndex(e.id)
        val prevActor = doc.events.take(idx).lastOrNull { !it.isComment && it.actor.isNotBlank() }?.actor ?: return
        qaAssign(prevActor)
    }

    fun qaClear() {
        val e = qaCurrent ?: return
        commit(doc.copy(events = doc.events.map { if (it.id == e.id) it.copy(actor = "") else it }))
    }

    fun qaNext() { if (qaIndex < qaIds.size) { qaIndex++; qaOnMove() } }
    fun qaPrev() { if (qaIndex > 0) { qaIndex--; qaOnMove() } }
    fun qaReplay() { qaCurrent?.let { playRange(it.start, it.end) } }

    // ---------------- Плеер ----------------

    fun seekTo(ms: Long, pause: Boolean = false) {
        val v = ms.coerceAtLeast(0)
        positionMs = v
        stopAtMs = null
        if (hasVideo) {
            player.seekTo(v)
            if (pause) player.pause()
        }
    }

    fun pauseForBackground() { _player?.pause() }

    fun togglePlay() {
        if (!hasVideo) return
        stopAtMs = null
        if (player.isPlaying) player.pause() else player.play()
    }

    fun playRange(start: Long, end: Long) {
        if (!hasVideo) { positionMs = start; return }
        player.seekTo(start.coerceAtLeast(0))
        positionMs = start
        stopAtMs = end
        player.play()
    }

    fun playCurrentLine() { current?.let { playRange(it.start, it.end) } }

    fun stepFrames(n: Int) {
        val target = (positionMs + n * frameMs).toLong()
        seekTo(target, pause = true)
    }

    private fun clearVideo() {
        videoUri = null; videoName = null
        videoWidth = 0; videoHeight = 0; durationMs = 0
        _player?.stop(); _player?.clearMediaItems()
    }

    fun setVideo(uri: Uri?) {
        if (uri == null) {
            clearVideo()
            fileUri?.let { prefs.setVideoFor(it.toString(), null) }
            return
        }
        takePermission(uri, write = false)
        videoUri = uri
        videoName = displayName(uri)
        videoWidth = 0; videoHeight = 0
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.seekTo(positionMs)
        videoVisible = true
        fileUri?.let { prefs.setVideoFor(it.toString(), uri.toString()) }
    }

    // ---------------- Файлы ----------------

    private val ctx get() = getApplication<Application>()

    private fun takePermission(uri: Uri, write: Boolean) {
        val cr = ctx.contentResolver
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or (if (write) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            cr.takePersistableUriPermission(uri, flags)
        } catch (_: Exception) {
            try { cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        }
    }

    fun displayName(uri: Uri): String {
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { return it }
            }
        } catch (_: Exception) {}
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    fun openSubtitle(uri: Uri) {
        viewModelScope.launch {
            try {
                takePermission(uri, write = true)
                val name = displayName(uri)
                val bytes = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Файл недоступен")
                }
                val (d, fmt) = withContext(Dispatchers.Default) { SubtitleIO.parse(SubtitleIO.decode(bytes), name) }
                loadDocument(d, uri, name, fmt)
                prefs.addRecent(uri.toString(), name)
                recent = prefs.recent()
                // восстанавливаем видео, привязанное к этому файлу
                prefs.videoFor(uri.toString())?.let { v ->
                    val vu = Uri.parse(v)
                    if (ctx.contentResolver.persistedUriPermissions.any { it.uri == vu }) setVideo(vu)
                }
                if (fmt == SubFormat.SRT) message = "Открыт SRT. Стили сохранятся только в ASS («Сохранить как…»)."
            } catch (e: Exception) {
                message = "Не удалось открыть: ${e.message}"
                prefs.removeRecent(uri.toString()); recent = prefs.recent()
            }
        }
    }

    private fun loadDocument(d: SubtitleDocument, uri: Uri?, name: String, fmt: SubFormat) {
        history.reset(d)
        applyHistory()
        dirty = false
        fileUri = uri; fileName = name; fileFormat = fmt
        currentId = d.events.firstOrNull()?.id
        selection = emptySet()
        actorFilter = null
        clearVideo()
        positionMs = d.events.firstOrNull()?.start ?: 0
        screen = Screen.EDITOR
        scrollRequest++
    }

    fun newDocument() {
        loadDocument(SubtitleDocument.newDocument(), null, "Без названия.ass", SubFormat.ASS)
    }

    /** true — сохранено; false — нужно «Сохранить как» (нет файла или нет прав). */
    fun save(onDone: (() -> Unit)? = null): Boolean {
        val uri = fileUri ?: return false
        writeTo(uri, fileFormat, onDone)
        return true
    }

    fun saveAs(uri: Uri, onDone: (() -> Unit)? = null) {
        takePermission(uri, write = true)
        val name = displayName(uri)
        val fmt = SubFormat.fromName(name) ?: SubFormat.ASS
        fileUri = uri; fileName = name; fileFormat = fmt
        prefs.addRecent(uri.toString(), name); recent = prefs.recent()
        videoUri?.let { prefs.setVideoFor(uri.toString(), it.toString()) }
        writeTo(uri, fmt, onDone)
    }

    fun exportTo(uri: Uri, fmt: SubFormat) {
        viewModelScope.launch {
            try {
                val bytes = SubtitleIO.encode(doc, fmt)
                withContext(Dispatchers.IO) { writeBytes(uri, bytes) }
                message = "Экспортировано: ${displayName(uri)}"
            } catch (e: Exception) {
                message = "Ошибка экспорта: ${e.message}"
            }
        }
    }

    private fun writeBytes(uri: Uri, bytes: ByteArray) {
        val cr = ctx.contentResolver
        val out = try { cr.openOutputStream(uri, "wt") } catch (_: Exception) { null } ?: cr.openOutputStream(uri, "w")
        out?.use { it.write(bytes) } ?: error("Нет доступа на запись")
    }

    private fun writeTo(uri: Uri, fmt: SubFormat, onDone: (() -> Unit)?) {
        val snapshot = doc
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.Default) { SubtitleIO.encode(snapshot, fmt) }
                withContext(Dispatchers.IO) { writeBytes(uri, bytes) }
                if (doc == snapshot) dirty = false
                clearAutosave()
                message = "Сохранено: $fileName"
                onDone?.invoke()
            } catch (e: Exception) {
                message = "Ошибка сохранения: ${e.message}. Попробуйте «Сохранить как…»"
            }
        }
    }

    fun openRecent(r: RecentFile) = openSubtitle(Uri.parse(r.uri))
    fun removeRecent(r: RecentFile) { prefs.removeRecent(r.uri); recent = prefs.recent() }

    fun closeDocument() {
        _player?.pause()
        screen = Screen.HOME
        hasAutosave = autosaveFile().exists()
    }

    // ---------------- Автосохранение ----------------

    private var autosaveJob: Job? = null
    private fun autosaveFile() = File(ctx.filesDir, "autosave.ass")

    private fun scheduleAutosave() {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(4000)
            val snapshot = doc
            val name = fileName
            val uri = fileUri?.toString()
            withContext(Dispatchers.IO) {
                try {
                    autosaveFile().writeBytes(SubtitleIO.encode(snapshot, SubFormat.ASS))
                    prefs.autosaveName = name
                    prefs.autosaveUri = uri
                } catch (_: Exception) {}
            }
        }
    }

    private fun clearAutosave() {
        autosaveJob?.cancel()
        autosaveFile().delete()
        hasAutosave = false
    }

    val autosaveLabel: String get() = prefs.autosaveName ?: "автосохранение"

    fun restoreAutosave() {
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { autosaveFile().readBytes() }
                val (d, _) = SubtitleIO.parse(SubtitleIO.decode(bytes), "autosave.ass")
                val origUri = prefs.autosaveUri?.let { Uri.parse(it) }?.takeIf { u ->
                    ctx.contentResolver.persistedUriPermissions.any { it.uri == u }
                }
                val name = prefs.autosaveName ?: "Восстановлено.ass"
                loadDocument(d, origUri, name, SubFormat.fromName(name) ?: SubFormat.ASS)
                dirty = true
                message = "Восстановлено из автосохранения"
            } catch (e: Exception) {
                message = "Не удалось восстановить: ${e.message}"
            }
        }
    }

    fun discardAutosave() = clearAutosave()

    // ---------------- Обновления ----------------

    sealed interface UpdateState {
        data object Idle : UpdateState
        data object Checking : UpdateState
        data object UpToDate : UpdateState
        data class Available(val info: UpdateInfo) : UpdateState
        data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
        data class Ready(val info: UpdateInfo, val file: File) : UpdateState
        data class Failed(val error: String) : UpdateState
    }

    var update by mutableStateOf<UpdateState>(UpdateState.Idle); private set

    fun checkUpdates(silent: Boolean = false) {
        if (update is UpdateState.Checking || update is UpdateState.Downloading) return
        update = UpdateState.Checking
        viewModelScope.launch {
            update = try {
                Updater.check()?.let { UpdateState.Available(it) } ?: UpdateState.UpToDate
            } catch (e: Exception) {
                if (silent) UpdateState.Idle else UpdateState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun downloadAndInstall() {
        val info = when (val u = update) {
            is UpdateState.Available -> u.info
            is UpdateState.Ready -> { installUpdate(u.file); return }
            else -> return
        }
        update = UpdateState.Downloading(info, 0f)
        viewModelScope.launch {
            try {
                val file = Updater.download(ctx, info) { p -> update = UpdateState.Downloading(info, p) }
                update = UpdateState.Ready(info, file)
                installUpdate(file)
            } catch (e: Exception) {
                update = UpdateState.Failed("Не удалось скачать: ${e.message}")
            }
        }
    }

    private fun installUpdate(file: File) {
        if (!Updater.canInstall(ctx)) {
            message = "Разрешите SubDeck устанавливать приложения, вернитесь и нажмите «Установить»"
            Updater.openInstallPermissionSettings(ctx)
            return
        }
        try { Updater.install(ctx, file) } catch (e: Exception) { message = "Не удалось запустить установку: ${e.message}" }
    }

    init { checkUpdates(silent = true) }

    override fun onCleared() {
        _player?.release()
        _player = null
        super.onCleared()
    }
}
