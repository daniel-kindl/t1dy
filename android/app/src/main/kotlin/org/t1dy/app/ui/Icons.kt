package org.t1dy.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The line icons of the approved design. */
object Icons {
    val settings =
        icon(
            "settings",
            "M4 7h9M17 7h3M4 17h3M11 17h9M13 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M7 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            2f,
        )
    val back = icon("back", "M20 12H4M10 6l-6 6 6 6", 2f)
    val arrow = icon("arrow", "M3 12h18M13 4l8 8-8 8", 2f)
    val doubleArrow = icon("double arrow", "M3 12h18M13 4l8 8-8 8M6 4l8 8-8 8", 2f)
    val offline =
        icon(
            "offline",
            "M3 3l18 18M8.5 15.5a5 5 0 0 1 7 0M5 12a10 10 0 0 1 4-2.4M19 12a10 10 0 0 0-5-2.7M12 19.5v.01",
        )
    val key = icon("key", "M4 15a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M11 12l8-8M16 7l3 3")
    val clock = icon("clock", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M12 7v5l3 2")
    val warning = icon("warning", "M12 4L2.5 20h19zM12 10v4M12 17v.01")
    val unknown =
        icon(
            "unknown",
            "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.7.3-1 .8-1 1.7M12 16.5v.01",
        )
    val check = icon("check", "M5 12.5l4.5 4.5L19 7.5")
    val waiting = icon("waiting", "M12 3a9 9 0 1 0 9 9")

    private fun icon(
        name: String,
        path: String,
        strokeWidth: Float = 2.4f,
    ): ImageVector =
        ImageVector
            .Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).build()
}
