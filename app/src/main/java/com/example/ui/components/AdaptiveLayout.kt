package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Container-driven window width classes for adaptive layouts across phones,
 * foldables, tablets, Chromebooks, and Android Desktop / PC emulators.
 */
enum class HubWindowSize {
    COMPACT,   // < 600.dp (phones)
    MEDIUM,    // 600.dp..839.dp (portrait tablets, unfolded foldables)
    EXPANDED;  // >= 840.dp (landscape tablets, Chromebooks, desktop windows)

    val isLargeScreen: Boolean
        get() = this != COMPACT

    val isExpanded: Boolean
        get() = this == EXPANDED

    val horizontalPadding: Dp
        get() = when (this) {
            COMPACT -> 16.dp
            MEDIUM -> 20.dp
            EXPANDED -> 28.dp
        }

    val contentSpacing: Dp
        get() = when (this) {
            COMPACT -> 12.dp
            MEDIUM -> 16.dp
            EXPANDED -> 18.dp
        }

    companion object {
        fun fromWidth(maxWidth: Dp): HubWindowSize = when {
            maxWidth >= 840.dp -> EXPANDED
            maxWidth >= 600.dp -> MEDIUM
            else -> COMPACT
        }
    }
}

/**
 * Centers content and prevents awkward ultra-wide stretching on desktop monitors.
 */
@Composable
fun AdaptiveContentFrame(
    maxWidth: Dp = 1440.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
        ) {
            content()
        }
    }
}

/**
 * Adds mouse hand cursor affordance for desktop / Chromebook / tablet trackpad users.
 */
fun Modifier.desktopPointerHover(
    interactionSource: MutableInteractionSource? = null
): Modifier = composed {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    this
        .hoverable(interactionSource = source)
        .pointerHoverIcon(PointerIcon.Hand)
}

/**
 * Returns a subtle highlight border when hovered with a mouse/trackpad pointer.
 */
@Composable
fun rememberHoverBorder(
    interactionSource: MutableInteractionSource,
    defaultBorder: BorderStroke? = null
): BorderStroke? {
    val isHovered by interactionSource.collectIsHoveredAsState()
    return if (isHovered) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
    } else {
        defaultBorder
    }
}
