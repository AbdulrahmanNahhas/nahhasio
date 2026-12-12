package io.nahhasio.client

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import java.awt.AWTEvent
import java.awt.Toolkit
import java.awt.event.AWTEventListener
import java.awt.event.MouseEvent
import javax.swing.SwingUtilities

@Composable
internal actual fun Modifier.platformShelfWheel(onStep: (Float) -> Boolean): Modifier {
    if (System.getenv("DISPLAY").isNullOrEmpty()) return this
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val step by rememberUpdatedState(onStep)
    DisposableEffect(Unit) {
        val toolkit = Toolkit.getDefaultToolkit()
        val listener = AWTEventListener { raw ->
            val event = raw as? MouseEvent ?: return@AWTEventListener
            if (event.id != MouseEvent.MOUSE_PRESSED || event.isConsumed) return@AWTEventListener
            // X11 wheel 6/7 reaches OpenJDK as an extra-button press, not a Compose scroll event.
            val direction = when (event.button) {
                4 -> -1f
                5 -> 1f
                else -> return@AWTEventListener
            }
            val component = event.component
            val window = SwingUtilities.getWindowAncestor(component) as? ComposeWindow ?: return@AWTEventListener
            if (!window.isFocused) return@AWTEventListener
            val point = SwingUtilities.convertPoint(component, event.point, window.contentPane)
            val transform = window.graphicsConfiguration.defaultTransform
            val position = Offset((point.x * transform.scaleX).toFloat(), (point.y * transform.scaleY).toFloat())
            if (bounds.contains(position) && step(direction)) event.consume()
        }
        toolkit.addAWTEventListener(listener, AWTEvent.MOUSE_EVENT_MASK)
        onDispose { toolkit.removeAWTEventListener(listener) }
    }
    return onGloballyPositioned { bounds = it.boundsInWindow() }
}
