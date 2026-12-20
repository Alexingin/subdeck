package app.subdeck.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.subdeck.EditorViewModel
import app.subdeck.core.Actors
import app.subdeck.core.AssTime
import app.subdeck.core.OverrideTags
import app.subdeck.core.SubEvent

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LineGrid(vm: EditorViewModel, modifier: Modifier = Modifier) {
    val events = vm.visibleEvents()
    val indexById = remember(vm.doc) { vm.doc.events.withIndex().associate { it.value.id to it.index } }
    val state = rememberLazyListState()
    LaunchedEffect(vm.scrollRequest) {
        val i = events.indexOfFirst { it.id == vm.currentId }
        if (i >= 0) {
            val visible = state.layoutInfo.visibleItemsInfo
            val inView = visible.size > 2 && i > visible.first().index && i < visible.last().index
            if (!inView) state.animateScrollToItem((i - 2).coerceAtLeast(0))
        }
    }
    val selectionMode = vm.selection.isNotEmpty()
    val twoLines = vm.gridTwoLines
    val pos = vm.positionMs

    LazyColumn(modifier, state = state) {
        itemsIndexed(events, key = { _, e -> e.id }) { _, e ->
            GridRow(
                e = e,
                number = (indexById[e.id] ?: 0) + 1,
                isCurrent = e.id == vm.currentId,
                isSelected = e.id in vm.selection,
                isActiveAtTime = pos >= e.start && pos < e.end,
                twoLines = twoLines,
                onClick = { if (selectionMode) vm.toggleSelect(e.id) else vm.select(e.id) },
                onLongClick = { vm.toggleSelect(e.id) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridRow(
    e: SubEvent,
    number: Int,
    isCurrent: Boolean,
    isSelected: Boolean,
    isActiveAtTime: Boolean,
    twoLines: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val bg = when {
        isSelected -> cs.secondaryContainer
        isCurrent -> cs.primaryContainer
        e.isComment -> cs.surfaceContainerLow
        else -> Color.Transparent
    }
    val cps = OverrideTags.cps(e)
    Row(
        Modifier.fillMaxWidth().background(bg).combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(3.dp).height(if (twoLines) 52.dp else 40.dp)
                .background(if (isActiveAtTime) cs.secondary else Color.Transparent),
        )
        Text(
            "$number", Modifier.width(36.dp).padding(start = 4.dp),
            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
        )
        Column(Modifier.width(74.dp)) {
            Text(AssTime.format(e.start), fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1)
            Text(AssTime.format(e.end), fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, color = cs.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).padding(start = 4.dp, top = 4.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (e.actor.isNotBlank()) {
                    Box(Modifier.size(8.dp).background(Color(Actors.colorFor(e.actor.trim())), CircleShape))
                    Text(
                        e.actor, Modifier.padding(start = 4.dp, end = 6.dp),
                        style = MaterialTheme.typography.labelSmall, color = Color(Actors.colorFor(e.actor.trim())),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (e.style != "Default") {
                    Text(
                        e.style, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (cps > 17) {
                    Text(
                        " ${cps.toInt()} cps", style = MaterialTheme.typography.labelSmall,
                        color = if (cps > 21) Color(0xFFFF6B6B) else Color(0xFFFFC857),
                    )
                }
            }
            Text(
                OverrideTags.strip(e.text, " ↵ ").ifEmpty { if (e.text.isNotEmpty()) "{…}" else "" },
                maxLines = if (twoLines) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 14.sp,
                fontStyle = if (e.isComment) FontStyle.Italic else FontStyle.Normal,
                color = if (e.isComment) cs.onSurfaceVariant else cs.onSurface,
            )
        }
    }
}
