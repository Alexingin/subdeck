package app.subdeck.ui

import android.graphics.Color as AColor
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.subdeck.EditorViewModel
import app.subdeck.core.AssTime
import app.subdeck.ui.theme.Mono
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val JUMP_MS = 2000L
/** Протягивание на всю ширину кадра = столько миллисекунд. */
private const val SCRUB_FULL_WIDTH_MS = 30_000f

/** Видео (или пустой кадр по разрешению скрипта) + субтитры + жесты. */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(vm: EditorViewModel, maxHeight: Dp, modifier: Modifier = Modifier) {
    val (resX, resY) = vm.doc.playRes
    val aspect = if (vm.videoWidth > 0 && vm.videoHeight > 0) vm.videoWidth.toFloat() / vm.videoHeight
    else resX.toFloat() / resY

    // всплывающая подсказка поверх кадра («+2 с», «пауза», время при перемотке)
    var flash by remember { mutableStateOf<String?>(null) }
    var flashId by remember { mutableIntStateOf(0) }
    LaunchedEffect(flashId) { if (flash != null) { delay(700); flash = null } }
    fun show(text: String) { flash = text; flashId++ }

    var scrubbing by remember { mutableStateOf(false) }
    var scrubFrom by remember { mutableLongStateOf(0L) }
    var scrubDx by remember { mutableFloatStateOf(0f) }

    Box(
        modifier.fillMaxWidth().heightIn(max = maxHeight).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.aspectRatio(aspect.coerceIn(0.3f, 4f))
                .pointerInput(vm.hasVideo) {
                    if (!vm.hasVideo) return@pointerInput
                    detectTapGestures(
                        onTap = {
                            show(if (vm.isPlaying) "Пауза" else "▶")
                            vm.togglePlay()
                        },
                        onDoubleTap = { o ->
                            val third = size.width / 3f
                            when {
                                o.x < third -> { vm.seekTo(vm.positionMs - JUMP_MS); show("−2 с") }
                                o.x > third * 2 -> { vm.seekTo(vm.positionMs + JUMP_MS); show("+2 с") }
                                else -> { vm.togglePlay() }
                            }
                        },
                    )
                }
                .pointerInput(vm.hasVideo) {
                    if (!vm.hasVideo) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { scrubbing = true; scrubFrom = vm.positionMs; scrubDx = 0f; vm.setScrubbing(true) },
                        onDragEnd = { scrubbing = false; vm.setScrubbing(false) },
                        onDragCancel = { scrubbing = false; vm.setScrubbing(false) },
                    ) { change, dx ->
                        change.consume()
                        scrubDx += dx
                        val target = (scrubFrom + scrubDx / size.width * SCRUB_FULL_WIDTH_MS).toLong()
                            .coerceIn(0, vm.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
                        vm.seekTo(target, pause = true)
                    }
                }
                .semantics { contentDescription = "Видео. Нажатие — пуск или пауза, двойное по краям — перемотка на 2 секунды" },
        ) {
            if (vm.hasVideo) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShutterBackgroundColor(AColor.BLACK)
                            subtitleView?.visibility = android.view.View.GONE
                            player = vm.player
                        }
                    },
                    update = {
                        if (it.player !== vm.player) it.player = vm.player
                        it.keepScreenOn = vm.isPlaying
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Default.Subtitles, null,
                    tint = Color.White.copy(alpha = 0.06f),
                    modifier = Modifier.align(Alignment.Center).size(56.dp),
                )
            }
            Canvas(Modifier.fillMaxSize()) {
                val doc = vm.doc
                val t = vm.positionMs
                vm.fontsVersion // импортировали шрифт — перерисовать
                drawIntoCanvas { c -> vm.renderer.render(c.nativeCanvas, doc, t, size.width, size.height) }
            }
            val bubble = if (scrubbing) {
                val d = vm.positionMs - scrubFrom
                AssTime.format(vm.positionMs) + "  (" + (if (d >= 0) "+" else "−") + "%.1f".format(abs(d) / 1000f) + " с)"
            } else flash
            AnimatedVisibility(
                visible = bubble != null,
                enter = fadeIn(), exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Text(
                    bubble ?: "",
                    style = Mono.large,
                    color = Color.White,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** Тонкая полоса перемотки: прогресс, отрезок текущей строки, бегунок. */
@Composable
fun SeekBar(vm: EditorViewModel, modifier: Modifier = Modifier) {
    val total = (if (vm.hasVideo && vm.durationMs > 0) vm.durationMs
    else (vm.doc.events.maxOfOrNull { it.end } ?: 0L) + 5000).coerceAtLeast(1)
    val cs = MaterialTheme.colorScheme
    val line = vm.current
    fun seekAt(x: Float, w: Float) = vm.seekTo(((x / w).coerceIn(0f, 1f) * total).toLong(), pause = !vm.isPlaying)
    Canvas(
        modifier.fillMaxWidth().height(24.dp)
            .pointerInput(total) { detectTapGestures { seekAt(it.x, size.width.toFloat()) } }
            .pointerInput(total) {
                detectHorizontalDragGestures(
                    onDragStart = { vm.setScrubbing(true) },
                    onDragEnd = { vm.setScrubbing(false) },
                    onDragCancel = { vm.setScrubbing(false) },
                ) { change, _ ->
                    change.consume(); seekAt(change.position.x, size.width.toFloat())
                }
            }
            .semantics { contentDescription = "Перемотка" },
    ) {
        val cy = size.height / 2
        val h = 4.dp.toPx()
        val r = CornerRadius(h / 2)
        drawRoundRect(cs.outlineVariant, Offset(0f, cy - h / 2), Size(size.width, h), r)
        if (line != null) {
            val x1 = size.width * line.start / total
            val x2 = size.width * line.end / total
            drawRoundRect(cs.secondary.copy(alpha = 0.55f), Offset(x1, cy - h), Size((x2 - x1).coerceAtLeast(3.dp.toPx()), h * 2), r)
        }
        val px = size.width * (vm.positionMs.toFloat() / total).coerceIn(0f, 1f)
        drawRoundRect(cs.primary, Offset(0f, cy - h / 2), Size(px, h), r)
        drawCircle(cs.primary, radius = 7.dp.toPx(), center = Offset(px, cy))
    }
}

/** Строка управления: кадр назад, пуск, кадр вперёд, проиграть строку, время, полоса. */
@Composable
fun PlayerControls(vm: EditorViewModel, modifier: Modifier = Modifier) {
    Column(modifier) {
    SeekBar(vm, Modifier.padding(horizontal = 12.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.stepFrames(-1) }, enabled = vm.hasVideo) { Icon(Icons.Default.SkipPrevious, "Кадр назад") }
        FilledIconButton(
            onClick = { vm.togglePlay() }, enabled = vm.hasVideo,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
        ) {
            Icon(if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Пуск/пауза")
        }
        IconButton(onClick = { vm.stepFrames(1) }, enabled = vm.hasVideo) { Icon(Icons.Default.SkipNext, "Кадр вперёд") }
        IconButton(onClick = { vm.playCurrentLine() }, enabled = vm.hasVideo && vm.current != null) {
            Icon(Icons.Default.PlayCircleOutline, "Проиграть строку")
        }
        // переключатель: проигрывать строку сразу при выборе
        IconToggleButton(
            checked = vm.autoPlayOnSelect,
            onCheckedChange = { vm.toggleAutoPlayOnSelect() },
            enabled = vm.hasVideo,
            colors = IconButtonDefaults.iconToggleButtonColors(
                checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        ) {
            Icon(Icons.AutoMirrored.Filled.PlaylistPlay, "Автопроигрывание строки при выборе")
        }
        Spacer(Modifier.weight(1f))
        Text(
            AssTime.format(vm.positionMs), style = Mono.medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
    }
    }
}
