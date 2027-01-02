package io.github.drlight09.adentro.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Todos los iconos de línea de la app, con el mismo trazo. Icon() les pone el color. */
object AppIcons {
    private fun icon(name: String, path: String, filled: Boolean = false) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = addPathNodes(path),
            fill = if (filled) SolidColor(Color.Black) else null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()

    val Tune = icon("tune", "M4,7h9M18,7h2M13,7a2.500,2.500 0 1,0 5,0a2.500,2.500 0 1,0 -5,0M4,17h2M11,17h9M6,17a2.500,2.500 0 1,0 5,0a2.500,2.500 0 1,0 -5,0")
    val Photos = icon("photos", "M6,3.500h12a2.500,2.500 0 0 1 2.500,2.500v12a2.500,2.500 0 0 1 -2.500,2.500h-12a2.500,2.500 0 0 1 -2.500,-2.500v-12a2.500,2.500 0 0 1 2.500,-2.500zM7.500,9a1.500,1.500 0 1,0 3,0a1.500,1.500 0 1,0 -3,0M4.500,18l5,-5l3,3l3.500,-4l4.500,5")
    val Albums = icon("albums", "M6,3.500h12a2.500,2.500 0 0 1 2.500,2.500v12a2.500,2.500 0 0 1 -2.500,2.500h-12a2.500,2.500 0 0 1 -2.500,-2.500v-12a2.500,2.500 0 0 1 2.500,-2.500zM10,8l1.200,2.800l2.800,1.200l-2.800,1.200l-1.200,2.800l-1.200,-2.800l-2.800,-1.200l2.800,-1.200zM15.500,6.500v3M14,8h3")
    val Back = icon("back", "M15,5l-7,7l7,7")
    val Next = icon("next", "M9,5l7,7l-7,7")
    val Close = icon("close", "M6,6l12,12M18,6l-12,12")
    val Check = icon("check", "M5,12.5l4.5,4.5l9.5,-10")
    val More = icon("more", "M12,5.5v0.01M12,12v0.01M12,18.5v0.01")
    val Search = icon("search", "M4.5,10.5a6,6 0 1,0 12,0a6,6 0 1,0 -12,0M15,15l5,5")
    val Share = icon("share", "M12,15v-11M8,7.5l4,-4l4,4M8,10.5h-2v10h12v-10h-2")
    val Edit = icon("edit", "M4,20l1,-4.5l11,-11a2.1,2.1 0 0 1 3,3l-11,11zM14,6.5l3.5,3.5")
    val Info = icon("info", "M3.5,12a8.5,8.5 0 1,0 17,0a8.5,8.5 0 1,0 -17,0M12,11v5.5M12,7.8v0.01")
    val Trash = icon("trash", "M4,6.5h16M9,6.5v-2.5h6v2.5M6,6.5l1,13.5h10l1,-13.5M10,10.5v5.5M14,10.5v5.5")
    val Warning = icon("warning", "M12,4l9,16h-18zM12,10v4.5M12,17.2v0.01")
    val Play = icon("play", "M8,5.5l11,6.5l-11,6.5z", filled = true)
    val Pause = icon("pause", "M7,5.5h2.5v13h-2.5zM14.500,5.5h2.5v13h-2.5z", filled = true)
}
