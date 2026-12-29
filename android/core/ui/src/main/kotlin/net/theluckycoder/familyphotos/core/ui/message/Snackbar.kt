package net.theluckycoder.familyphotos.core.ui.message

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.IntOffset
import net.theluckycoder.familyphotos.core.ui.LocalSnackbarAnchors
import net.theluckycoder.familyphotos.core.ui.LocalSnackbarHostState

class TypedSnackbarVisuals(
    override val message: String,
    val type: UiMessageType,
    override val actionLabel: String? = null,
    override val withDismissAction: Boolean = true,
    override val duration: SnackbarDuration = SnackbarDuration.Short,
) : SnackbarVisuals

@Composable
private fun CollectUiMessages(snackbarManager: SnackbarManager) {
    val resources = LocalResources.current
    val snackbarHostState = LocalSnackbarHostState.current
    val currentResources = rememberUpdatedState(resources)

    LaunchedEffect(snackbarManager) {
        snackbarManager.messages.collect { message ->
            val res = currentResources.value
            val text = when (message) {
                is UiMessage.Text -> message.value
                is UiMessage.Resource -> {
                    if (message.args.isEmpty()) {
                        res.getString(message.resId)
                    } else {
                        res.getString(message.resId, *message.args.toTypedArray())
                    }
                }

                is UiMessage.PluralResource -> {
                    if (message.args.isEmpty()) {
                        res.getQuantityString(message.resId, message.quantity, message.quantity)
                    } else {
                        res.getQuantityString(
                            message.resId,
                            message.quantity,
                            *message.args.toTypedArray()
                        )
                    }
                }
            }
            snackbarHostState.showSnackbar(
                TypedSnackbarVisuals(message = text, type = message.type)
            )
        }
    }
}

@Composable
fun BoxScope.TypedSnackbar(snackbarManager: SnackbarManager) {
    CollectUiMessages(snackbarManager)

    val snackbarHostState = LocalSnackbarHostState.current
    val clearance = maxOf(
        LocalSnackbarAnchors.current.clearance,
        WindowInsets.navigationBars.getBottom(LocalDensity.current),
    )
    val animatedClearance = animateIntAsState(
        targetValue = clearance,
        // Only a visible snackbar moves, a new one starts in its place
        animationSpec = if (snackbarHostState.currentSnackbarData == null) snap() else spring(),
        label = "snackbarClearance",
    )

    SwipeableSnackbarHost(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .offset { IntOffset(0, -animatedClearance.value) }
    )
}

/**
 * Shows the global messages inside a bottom sheet: the sheet has its own window, which covers
 * the app's [TypedSnackbar].
 */
@Composable
fun BoxScope.SheetSnackbar() = SwipeableSnackbarHost(
    Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
)

@Composable
private fun SwipeableSnackbarHost(modifier: Modifier) {
    val snackbarHostState = LocalSnackbarHostState.current
    val dismissBoxState = rememberSwipeToDismissBoxState()

    LaunchedEffect(dismissBoxState.currentValue) {
        if (dismissBoxState.currentValue != SwipeToDismissBoxValue.Settled) {
            snackbarHostState.currentSnackbarData?.dismiss()
            dismissBoxState.reset()
        }
    }

    SwipeToDismissBox(
        state = dismissBoxState,
        backgroundContent = {},
        modifier = modifier
    ) {
        TypedSnackbarHost(snackbarHostState)
    }
}

/** A [SnackbarHost] that colors its snackbars by their [TypedSnackbarVisuals.type]. */
@Composable
fun TypedSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState = hostState, modifier = modifier) { snackbarData ->
        val visuals = snackbarData.visuals
        val type = (visuals as? TypedSnackbarVisuals)?.type ?: UiMessageType.Info

        val containerColor = when (type) {
            UiMessageType.Success -> MaterialTheme.colorScheme.primaryContainer
            UiMessageType.Error -> MaterialTheme.colorScheme.errorContainer
            UiMessageType.Info -> MaterialTheme.colorScheme.inverseSurface
        }

        val contentColor = when (type) {
            UiMessageType.Success -> MaterialTheme.colorScheme.onPrimaryContainer
            UiMessageType.Error -> MaterialTheme.colorScheme.onErrorContainer
            UiMessageType.Info -> MaterialTheme.colorScheme.inverseOnSurface
        }

        Snackbar(
            snackbarData = snackbarData,
            containerColor = containerColor,
            contentColor = contentColor,
            dismissActionContentColor = contentColor,
        )
    }
}