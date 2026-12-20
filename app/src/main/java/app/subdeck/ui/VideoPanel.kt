package app.subdeck.ui

import android.graphics.Color as AColor
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.subdeck.EditorViewModel
import app.subdeck.core.AssTime

/** Видео (или «пустое видео» с разрешением скрипта) + наложенные субтитры. */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(vm: EditorViewModel, maxHeight: Dp, modifier: Modifier = Modifier) {
    val (resX, resY) = vm.doc.playRes
    val aspect = if (vm.videoWidth > 0 && vm.videoHeight > 0) vm.videoWidth.toFloat() / vm.videoHeight
    else resX.toFloat() / resY
    Box(
        modifier.fillMaxWidth().heightIn(max = maxHeight).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.aspectRatio(aspect.coerceIn(0.3f, 4f))) {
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
                    update = { if (it.player !== vm.player) it.player = vm.player },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Default.Subtitles, null,
                    tint = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.align(Alignment.Center).size(64.dp),
                )
            }
            Canvas(Modifier.fillMaxSize()) {
                val doc = vm.doc
                val t = vm.positionMs
                drawIntoCanvas { c -> vm.renderer.render(c.nativeCanvas, doc, t, size.width, size.height) }
            }
        }
    }
}

@Composable
fun PlayerControls(vm: EditorViewModel, modifier: Modifier = Modifier) {
    val total = if (vm.hasVideo && vm.durationMs > 0) vm.durationMs
    else (vm.doc.events.maxOfOrNull { it.end } ?: 0L) + 5000
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.stepFrames(-1) }, enabled = vm.hasVideo) { Icon(Icons.Default.SkipPrevious, "Кадр назад") }
            IconButton(onClick = { vm.togglePlay() }, enabled = vm.hasVideo) {
                Icon(if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Пуск/пауза")
            }
            IconButton(onClick = { vm.stepFrames(1) }, enabled = vm.hasVideo) { Icon(Icons.Default.SkipNext, "Кадр вперёд") }
            Text(
                AssTime.format(vm.positionMs),
                fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Slider(
                value = (vm.positionMs.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f),
                onValueChange = { vm.seekTo((it * total).toLong()) },
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
        }
        if (!vm.hasVideo) {
            Text(
                "Видео не открыто — превью по таймингу выбранной строки",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
            )
        }
    }
}
