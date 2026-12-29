package net.theluckycoder.familyphotos.core.ui.message

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import net.theluckycoder.familyphotos.core.ui.LocalSnackbarAnchors
import kotlin.math.roundToInt

/** The bottom bars on screen, which the global [TypedSnackbar] stays above. */
class SnackbarAnchors {
    private val clearances = mutableStateMapOf<Any, Int>()

    /** Distance in pixels from the bottom of the window to the top of the highest bar */
    val clearance: Int get() = clearances.values.maxOrNull() ?: 0

    internal fun update(key: Any, clearance: Int) {
        if (clearances[key] != clearance) clearances[key] = clearance
    }

    internal fun remove(key: Any) {
        clearances.remove(key)
    }
}

/**
 * Keeps the global snackbar above this element while it is on screen.
 *
 * On a bar that slides in or hides on scroll, put it on the container that doesn't move
 * (e.g. the `AnimatedVisibility`), or the snackbar would slide along with the bar.
 */
fun Modifier.snackbarAnchor(): Modifier = this then SnackbarAnchorElement

private data object SnackbarAnchorElement : ModifierNodeElement<SnackbarAnchorNode>() {
    override fun create() = SnackbarAnchorNode()

    override fun update(node: SnackbarAnchorNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "snackbarAnchor"
    }
}

private class SnackbarAnchorNode : Modifier.Node(), GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    private var anchors: SnackbarAnchors? = null

    override fun onAttach() {
        anchors = currentValueOf(LocalSnackbarAnchors)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val rootHeight = coordinates.findRootCoordinates().size.height
        anchors?.update(this, rootHeight - coordinates.positionInRoot().y.roundToInt())
    }

    override fun onDetach() {
        anchors?.remove(this)
        anchors = null
    }
}
