package org.t1dy.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private const val TURN_MILLIS = 1_000
private const val FULL_TURN = 360f

fun Modifier.button(
    enabled: Boolean = true,
    onClick: () -> Unit,
) = clickable(enabled, role = Role.Button, onClick = onClick)

/** Turns while T1Dy waits. It stands still when the phone has animations off. */
@Composable
fun Waiting(modifier: Modifier = Modifier) {
    val angle by rememberInfiniteTransition("waiting").animateFloat(
        0f,
        FULL_TURN,
        infiniteRepeatable(tween(TURN_MILLIS, easing = LinearEasing)),
        "angle",
    )
    Icon(
        Icons.waiting,
        contentDescription = null,
        modifier.size(24.dp).graphicsLayer { rotationZ = angle },
        tint = LocalPalette.current.muted,
    )
}
