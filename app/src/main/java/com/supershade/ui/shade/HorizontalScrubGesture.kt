package com.supershade.ui.shade

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs

/**
 * Shared horizontal scrub gesture handler for sliders and media seekbars.
 *
 * Waits for touch-slop with horizontal dominance before claiming the gesture so vertical
 * scrolling and shade collapse drags yield immediately without jumping slider values on touch-down.
 * Tapping (releasing within touch-slop without parent consumption) still updates to the tapped position.
 */
suspend fun PointerInputScope.handleHorizontalScrub(
    onSwipeActive: (Boolean) -> Unit = {},
    onDragStart: (x: Float, width: Float) -> Unit,
    onDragUpdate: (x: Float, width: Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit = onDragEnd,
) {
    val touchSlop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val width = size.width.toFloat().coerceAtLeast(1f)
        var lockedHorizontal = false
        var totalDx = 0f
        var totalDy = 0f
        var started = false
        var ended = false

        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                if (!change.pressed) {
                    if (lockedHorizontal) {
                        change.consume()
                        ended = true
                        onDragEnd()
                    } else if (!change.isConsumed) {
                        change.consume()
                        onDragStart(change.position.x, width)
                        onDragUpdate(change.position.x, width)
                        ended = true
                        onDragEnd()
                    }
                    break
                }

                if (!lockedHorizontal && change.isConsumed) {
                    break
                }

                val delta = change.positionChange()
                totalDx += delta.x
                totalDy += delta.y

                if (!lockedHorizontal) {
                    val absDx = abs(totalDx)
                    val absDy = abs(totalDy)
                    if (absDy > touchSlop && absDy >= absDx) {
                        // Yield vertical gesture to scrollable parent or shade collapse
                        break
                    }
                    if (absDx > touchSlop && absDx > absDy * 1.2f) {
                        lockedHorizontal = true
                        started = true
                        onSwipeActive(true)
                        change.consume()
                        onDragStart(change.position.x, width)
                        onDragUpdate(change.position.x, width)
                    }
                } else {
                    change.consume()
                    onDragUpdate(change.position.x, width)
                }
            }
        } catch (t: Throwable) {
            if (started && !ended) {
                ended = true
                onDragCancel()
            }
            throw t
        } finally {
            if (started) {
                if (!ended) {
                    onDragCancel()
                }
                onSwipeActive(false)
            }
        }
    }
}
