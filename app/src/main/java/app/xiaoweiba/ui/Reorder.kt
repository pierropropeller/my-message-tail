package app.xiaoweiba.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

/**
 * A column whose rows can be dragged by their handle (≡). [onMove] gets the whole new order
 * once the finger lifts. [keyOf] must be unique per row.
 */
@Composable
fun <T> ReorderColumn(
    items: List<T>,
    keyOf: (T) -> Any,
    onMove: (List<T>) -> Unit,
    divider: Boolean = true,
    row: @Composable (item: T, handle: Modifier) -> Unit,
) {
    var local by remember { mutableStateOf(items) }
    var dragging by remember { mutableStateOf<Any?>(null) }
    // Follow outside changes while no drag is in progress.
    if (dragging == null && local != items) local = items
    var offset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableStateMapOf<Any, Int>() }
    val commit by rememberUpdatedState(onMove)
    Column(Modifier.fillMaxWidth()) {
        local.forEachIndexed { i, item ->
            val k = keyOf(item)
            key(k) {
                val isDragging = dragging == k
                val handle = Modifier.pointerInput(k) {
                    detectDragGestures(
                        onDragStart = { dragging = k; offset = 0f },
                        onDragEnd = { dragging = null; offset = 0f; commit(local) },
                        onDragCancel = { dragging = null; offset = 0f; commit(local) },
                    ) { change, drag ->
                        change.consume()
                        offset += drag.y
                        val list = local
                        val idx = list.indexOfFirst { keyOf(it) == k }
                        if (idx < 0) return@detectDragGestures
                        if (offset > 0 && idx < list.lastIndex) {
                            val h = heights[keyOf(list[idx + 1])] ?: return@detectDragGestures
                            if (offset > h / 2f) {
                                local = list.toMutableList().apply { add(idx + 1, removeAt(idx)) }
                                offset -= h
                            }
                        } else if (offset < 0 && idx > 0) {
                            val h = heights[keyOf(list[idx - 1])] ?: return@detectDragGestures
                            if (-offset > h / 2f) {
                                local = list.toMutableList().apply { add(idx - 1, removeAt(idx)) }
                                offset += h
                            }
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth()
                        .onSizeChanged { heights[k] = it.height }
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer { translationY = if (isDragging) offset else 0f }
                        .then(if (isDragging) Modifier.shadow(6.dp) else Modifier)
                        .background(if (isDragging) C.card else Color.Transparent),
                ) {
                    if (divider && i > 0) Div()
                    row(item, handle)
                }
            }
        }
    }
}

/** The ≡ grip. */
@Composable
fun Grip(handle: Modifier) {
    Box(handle.padding(horizontal = 6.dp, vertical = 8.dp)) { Text("≡", fontSize = 20.sp, color = Color(0xFFB9B5AC)) }
}
