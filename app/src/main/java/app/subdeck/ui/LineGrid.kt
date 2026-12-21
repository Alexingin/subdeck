package app.subdeck.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.subdeck.EditorViewModel
import app.subdeck.core.Actors
import app.subdeck.core.AssTime
import app.subdeck.core.OverrideTags
import app.subdeck.core.SubEvent
import app.subdeck.ui.theme.Mono
import app.subdeck.ui.theme.StudioColors

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LineGrid(vm: EditorViewModel, modifier: Modifier = Modifier) {
    val events = remember(vm.doc, vm.actorFilter) { vm.visibleEvents() }
    val indexById = remember(vm.doc) { vm.doc.events.withIndex().associate { it.value.id to it.index } }
    val state = rememberLazyListState()
    var actorFor by remember { mutableStateOf<SubEvent?>(null) }
    LaunchedEffect(vm.scrollRequest) {
        val i = events.indexOfFirst { it.id == vm.currentId }
        if (i >= 0) {
            val visible = state.layoutInfo.visibleItemsInfo
            val inView = visible.size > 2 && i > visible.first().index && i < visible.last().index
            if (!inView) state.animateScrollToItem((i - 2).coerceAtLeast(0))
        }
    }
    val selectionMode = vm.selection.isNotEmpty()

    LazyColumn(modifier.fillMaxSize(), state = state) {
        items(events, key = { it.id }) { e ->
            // позиция видео меняется каждый кадр: перерисовываем только строки, у которых сменилось состояние
            val active by remember(e.start, e.end) { derivedStateOf { vm.positionMs in e.start until e.end } }
            SwipeRow(
                onDelete = { vm.deleteWithUndo(e.id) },
                onActor = { actorFor = e },
            ) {
                GridRow(
                    e = e,
                    number = (indexById[e.id] ?: 0) + 1,
                    isCurrent = e.id == vm.currentId,
                    isSelected = e.id in vm.selection,
                    isActiveAtTime = active,
                    twoLines = vm.gridTwoLines,
                    onClick = { if (selectionMode) vm.toggleSelect(e.id) else vm.select(e.id) },
                    onLongClick = { vm.toggleSelect(e.id) },
                    onDelete = { vm.deleteWithUndo(e.id) },
                    onActor = { actorFor = e },
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
    }
    actorFor?.let { e ->
        ActorPickerSheet(vm, setOf(e.id), current = e.actor) { actorFor = null }
    }
}

/** Свайп влево — удалить, вправо — выбрать актёра. Строка возвращается на место. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeRow(onDelete: () -> Unit, onActor: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            when (v) {
                SwipeToDismissBoxValue.EndToStart -> onDelete()
                SwipeToDismissBoxValue.StartToEnd -> onActor()
                SwipeToDismissBoxValue.Settled -> {}
            }
            false
        },
        positionalThreshold = { it * 0.35f },
    )
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val dir = state.dismissDirection
            val cs = MaterialTheme.colorScheme
            val (bg, icon, align) = when (dir) {
                SwipeToDismissBoxValue.EndToStart -> Triple(cs.errorContainerSafe(), Icons.Default.Delete, Alignment.CenterEnd)
                SwipeToDismissBoxValue.StartToEnd -> Triple(cs.secondaryContainer, Icons.Default.Person, Alignment.CenterStart)
                else -> Triple(Color.Transparent, null, Alignment.Center)
            }
            Box(Modifier.fillMaxSize().background(bg).padding(horizontal = 24.dp), contentAlignment = align) {
                if (icon != null) Icon(icon, null, tint = cs.onSurface)
            }
        },
        content = { content() },
    )
}

@Composable
private fun androidx.compose.material3.ColorScheme.errorContainerSafe() = error.copy(alpha = 0.35f)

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
    onDelete: () -> Unit,
    onActor: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val bg = when {
        isSelected -> cs.secondaryContainer
        isCurrent -> cs.surfaceContainerHighest
        else -> cs.background
    }
    val actor = e.actor.trim()
    val actorColor = if (actor.isEmpty()) Color.Transparent else Color(Actors.colorFor(Actors.primaryOf(actor)))
    val cps = if (e.isComment) 0.0 else OverrideTags.cps(e)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Выделить")
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Удалить строку") { onDelete(); true },
                    CustomAccessibilityAction("Выбрать актёра") { onActor(); true },
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // слева: цвет актёра; текущая строка — янтарная метка
        Box(Modifier.width(4.dp).height(52.dp).background(if (isCurrent) cs.primary else actorColor))
        Column(Modifier.width(36.dp).padding(start = 6.dp), horizontalAlignment = Alignment.Start) {
            Text("$number", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            if (isActiveAtTime) Box(Modifier.padding(top = 4.dp).size(6.dp).background(cs.primary, CircleShape))
        }
        Column(Modifier.width(78.dp)) {
            Text(AssTime.format(e.start), style = Mono.small, maxLines = 1)
            Text(AssTime.format(e.end), style = Mono.small, maxLines = 1, color = cs.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)) {
            if (actor.isNotEmpty() || e.style != "Default" || cps > 17) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (actor.isNotEmpty()) Text(
                        actor, style = MaterialTheme.typography.labelSmall, color = actorColor,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                    )
                    if (e.style != "Default") Text(
                        e.style, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
                    )
                    if (cps > 17) Text(
                        "${cps.toInt()} cps", style = MaterialTheme.typography.labelSmall,
                        color = if (cps > 21) StudioColors.bad else StudioColors.warn,
                    )
                }
            }
            Text(
                OverrideTags.strip(e.text, " ↵ ").ifEmpty { if (e.text.isNotEmpty()) "{…}" else "" },
                maxLines = if (twoLines) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = if (e.isComment) FontStyle.Italic else FontStyle.Normal,
                color = if (e.isComment) cs.onSurfaceVariant else cs.onSurface,
            )
        }
    }
}
