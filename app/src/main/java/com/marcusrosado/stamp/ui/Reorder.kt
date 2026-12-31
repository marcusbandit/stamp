package com.marcusrosado.stamp.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Puts a trip's stops in order: one short row each, held and dragged to where it belongs, the
 * others moving out of its way as it passes. The handle drags at once; anywhere else on a row
 * drags after a press and hold, and a screen reader moves a row up or down. Hands back the new
 * order as indexes into [names].
 */
@Composable
fun StopOrderDialog(names: List<String>, onDone: (List<Int>) -> Unit, onDismiss: () -> Unit) {
    var order by remember { mutableStateOf(names.indices.toList()) }
    var dragging by remember { mutableStateOf<Int?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { ROW.toPx() }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // Each row's glide to its slot, kept here so a released row can glide home too.
    val slides = remember { names.indices.map { Animatable(0f) } }
    fun lift(id: Int) {
        dragging = id
        offset = 0f
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    fun drag(dy: Float) {
        val id = dragging ?: return
        offset += dy
        val at = order.indexOf(id)
        val to = (at + (offset / rowPx).roundToInt()).coerceIn(0, order.lastIndex)
        if (to != at) {
            order = order.toMutableList().apply { add(to, removeAt(at)) }
            // The row stays under the finger: what it moved is taken off what is left to drag.
            offset -= (to - at) * rowPx
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    // The released row glides the rest of the way into its slot, as the others do.
    fun drop() {
        val id = dragging ?: return
        val left = offset
        dragging = null
        offset = 0f
        scope.launch { slides[id].snapTo(left); slides[id].animateTo(0f) }
    }
    // Held near the top or bottom edge, the list scrolls under the row, which stays under the
    // finger: what the list moved counts as dragged.
    val list = androidx.compose.foundation.rememberScrollState()
    LaunchedEffect(dragging) {
        while (dragging != null) {
            androidx.compose.runtime.withFrameNanos { }
            val id = dragging ?: break
            val top = order.indexOf(id) * rowPx + offset - list.value
            val step = edgeScroll(top, top + rowPx, list.viewportSize.toFloat(), rowPx)
            if (step != 0f) drag(list.scrollBy(step))
        }
    }
    fun move(id: Int, by: Int) {
        val at = order.indexOf(id)
        val to = (at + by).coerceIn(0, order.lastIndex)
        if (to != at) order = order.toMutableList().apply { add(to, removeAt(at)) }
    }
    SeamAlertDialog(
        onDismissRequest = onDismiss,
        outsideCloses = order == names.indices.toList(),
        title = { Text("Order of stops") },
        scroll = list,
        text = {
            Column {
                // Laid out in the order they started in, each moved to its place, so a row keeps
                // its gesture while the list changes under it.
                names.indices.forEach { id ->
                    key(id) {
                        val at = order.indexOf(id)
                        val lifted = dragging == id
                        // Rows that make room glide to their new place rather than jump.
                        val slide = slides[id]
                        var was by remember { mutableIntStateOf(at) }
                        LaunchedEffect(at) {
                            // Noted before the glide, so a glide cut short by the next move
                            // carries on from where it was and never leaves a row astray.
                            val from = was
                            was = at
                            if (!lifted && from != at) {
                                slide.snapTo(slide.value + (from - at) * rowPx)
                                slide.animateTo(0f)
                            } else if (lifted) slide.snapTo(0f)
                        }
                        // The gestures sit on an outer box that only moves; the lift's scale is on
                        // the row inside, so a drag reads the finger at its true distance.
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(ROW)
                                .zIndex(if (lifted) 1f else 0f)
                                .graphicsLayer { translationY = (at - id) * rowPx + if (lifted) offset else slide.value }
                                .semantics {
                                    customActions = listOfNotNull(
                                        if (at > 0) CustomAccessibilityAction("Move up") { move(id, -1); true } else null,
                                        if (at < order.lastIndex) CustomAccessibilityAction("Move down") { move(id, 1); true } else null,
                                    )
                                }
                                .pointerInput(id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { lift(id) },
                                        onDrag = { change, d -> change.consume(); drag(d.y) },
                                        onDragEnd = { drop() },
                                        onDragCancel = { drop() },
                                    )
                                },
                        ) {
                            Row(
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        if (lifted) { scaleX = 1.03f; scaleY = 1.03f; shadowElevation = 8.dp.toPx() }
                                        shape = RoundedCornerShape(14.dp)
                                        clip = true
                                    }
                                    .background(if (lifted) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("${at + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                                }
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    names[id], style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                )
                                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Filled.DragHandle, contentDescription = "Drag to move", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            // The handle's own catch, over the icon but outside the scaled row.
                            Box(
                                Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).size(44.dp).pointerInput(id) {
                                    detectDragGestures(
                                        onDragStart = { lift(id) },
                                        onDrag = { change, d -> change.consume(); drag(d.y) },
                                        onDragEnd = { drop() },
                                        onDragCancel = { drop() },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = { TextButton(onClick = { onDone(order) }) { Text("Done") } },
    )
}

private val ROW = 56.dp

/**
 * How far, in px a frame, a list scrolls while a row held in it is between [top] and [bottom] of
 * a view [height] tall: nothing until it comes within half a [row] of an edge, then faster the
 * closer it gets and the further it is past it. Up is negative.
 */
internal fun edgeScroll(top: Float, bottom: Float, height: Float, row: Float): Float {
    val zone = row / 2
    if (height < row + 2 * zone) return 0f
    val up = zone - top
    val down = bottom - (height - zone)
    val most = row / 5
    return when {
        up > 0 && up >= down -> -(up / zone).coerceAtMost(2f) / 2 * most
        down > 0 -> (down / zone).coerceAtMost(2f) / 2 * most
        else -> 0f
    }
}
