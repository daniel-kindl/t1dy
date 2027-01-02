package org.t1dy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

val EDGE = 24.dp
private val CONTROL_HEIGHT = 56.dp
val ControlShape = RoundedCornerShape(16.dp)

/** The one button of a page. */
@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
) {
    val palette = LocalPalette.current
    val color = if (busy) palette.muted else palette.onAccent
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = CONTROL_HEIGHT)
            .clip(ControlShape)
            .background(if (busy) palette.band else palette.accent)
            .button(enabled = !busy, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) Waiting()
        Text(text, style = Type.strongBody, color = color, textAlign = TextAlign.Center)
    }
}

@Composable
fun PageIcon(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick, modifier.size(48.dp)) {
        Icon(icon, description, Modifier.size(24.dp), tint = LocalPalette.current.muted)
    }
}

/** A choice between a few values. */
@Composable
fun <T> Segments(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val palette = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(ControlShape)
            .background(palette.band)
            .padding(4.dp),
    ) {
        for ((value, text) in options) {
            val chosen = value == selected
            Box(
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (chosen) palette.foreground else palette.band)
                    .selectable(chosen, role = Role.RadioButton) { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(text, style = Type.strongBody, color = if (chosen) palette.background else palette.muted)
            }
        }
    }
}
