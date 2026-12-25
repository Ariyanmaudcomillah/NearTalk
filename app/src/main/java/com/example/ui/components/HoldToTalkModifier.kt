package com.example.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Reliable Push-to-Talk (hold-to-talk) gesture modifier.
 *
 * Uses [PointerEventPass.Initial] with a stable [Unit] key so parent scrollable
 * containers or live UI recompositions (mic level meter, radio badge, timer)
 * never steal or cancel the active press while the user is holding the button.
 */
@Composable
fun Modifier.holdToTalkGesture(
    onPressStart: () -> Boolean,
    onPressEnd: () -> Unit,
): Modifier = composed {
    val currentOnStart by rememberUpdatedState(onPressStart)
    val currentOnEnd by rememberUpdatedState(onPressEnd)
    var activeHold by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            if (activeHold) {
                activeHold = false
                currentOnEnd()
            }
        }
    }

    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial,
            )
            down.consume()

            val started = currentOnStart()
            if (!started) {
                // Drain pointer until physical release without calling onPressEnd.
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val tracked = event.changes.firstOrNull { it.id == down.id }
                    if (tracked == null || !tracked.pressed) {
                        break
                    }
                }
                return@awaitEachGesture
            }

            activeHold = true
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val tracked = event.changes.firstOrNull { it.id == down.id }
                    if (tracked == null || !tracked.pressed) {
                        break
                    }
                    event.changes.forEach { change ->
                        if (change.pressed) {
                            change.consume()
                        }
                    }
                }
            } finally {
                if (activeHold) {
                    activeHold = false
                    currentOnEnd()
                }
            }
        }
    }
}
