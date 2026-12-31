package com.zex.ztdm.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object ZtdmIcons {
    private fun vec(name: String, block: ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
    }

    private fun ImageVector.Builder.strokePath(d: String, width: Float = 2f) {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathFillType = PathFillType.NonZero
        ) {
            parsePathString(d)
        }
    }

    private fun PathBuilder.parsePathString(d: String) {
        val tokens = Regex("[a-zA-Z]|-?\\d*\\.?\\d+").findAll(d).map { it.value }.toList()
        var i = 0
        var cmd = ' '
        while (i < tokens.size) {
            val t = tokens[i]
            if (t.length == 1 && t[0].isLetter()) {
                cmd = t[0]
                i++
            }
            when (cmd) {
                'M' -> { moveTo(tokens[i].toFloat(), tokens[i + 1].toFloat()); i += 2 }
                'L' -> { lineTo(tokens[i].toFloat(), tokens[i + 1].toFloat()); i += 2 }
                'H' -> { horizontalLineTo(tokens[i].toFloat()); i += 1 }
                'V' -> { verticalLineTo(tokens[i].toFloat()); i += 1 }
                'C' -> {
                    curveTo(
                        tokens[i].toFloat(), tokens[i + 1].toFloat(),
                        tokens[i + 2].toFloat(), tokens[i + 3].toFloat(),
                        tokens[i + 4].toFloat(), tokens[i + 5].toFloat()
                    ); i += 6
                }
                'Z', 'z' -> close()
            }
        }
    }

    val Plus: ImageVector by lazy { vec("Plus") { strokePath("M12 5 V19 M5 12 H19") } }
    val Download: ImageVector by lazy { vec("Download") { strokePath("M12 4 V15 M7.5 10.5 L12 15 L16.5 10.5 M5 19 H19") } }
    val Pause: ImageVector by lazy { vec("Pause") { strokePath("M8.5 5 V19 M15.5 5 V19", width = 2.6f) } }
    val Play: ImageVector by lazy {
        vec("Play") {
            path(fill = SolidColor(Color.Black)) { parsePathString("M7 5 L19 12 L7 19 Z") }
        }
    }
    val Close: ImageVector by lazy { vec("Close") { strokePath("M18 6 L6 18 M6 6 L18 18") } }
    val Retry: ImageVector by lazy {
        vec("Retry") {
            strokePath("M20 12 C20 16.4 16.4 20 12 20 C7.6 20 4 16.4 4 12 C4 7.6 7.6 4 12 4 C14.9 4 17.5 5.6 18.9 8 M19 4 V8.2 H14.8")
        }
    }
    val Settings: ImageVector by lazy {
        vec("Settings") {
            strokePath("M12 8.5 C13.9 8.5 15.5 10.1 15.5 12 C15.5 13.9 13.9 15.5 12 15.5 C10.1 15.5 8.5 13.9 8.5 12 C8.5 10.1 10.1 8.5 12 8.5 Z M12 3 V5.5 M12 18.5 V21 M3 12 H5.5 M18.5 12 H21 M5.6 5.6 L7.4 7.4 M16.6 16.6 L18.4 18.4 M18.4 5.6 L16.6 7.4 M7.4 16.6 L5.6 18.4")
        }
    }
    val ArrowBack: ImageVector by lazy { vec("ArrowBack") { strokePath("M19 12 H5 M12 19 L5 12 L12 5") } }
    val Search: ImageVector by lazy {
        vec("Search") {
            strokePath("M11 4 C14.9 4 18 7.1 18 11 C18 14.9 14.9 18 11 18 C7.1 18 4 14.9 4 11 C4 7.1 7.1 4 11 4 Z M20 20 L16 16")
        }
    }
    val MoreVert: ImageVector by lazy {
        vec("MoreVert") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 5f); arcTo(1.7f, 1.7f, 0f, true, true, 11.99f, 5f); close()
                moveTo(12f, 12f); arcTo(1.7f, 1.7f, 0f, true, true, 11.99f, 12f); close()
                moveTo(12f, 19f); arcTo(1.7f, 1.7f, 0f, true, true, 11.99f, 19f); close()
            }
        }
    }
    val Share: ImageVector by lazy { vec("Share") { strokePath("M12 4 V14 M8 8 L12 4 L16 8 M5 13 V19 H19 V13") } }
    val OpenFile: ImageVector by lazy { vec("OpenFile") { strokePath("M14 4 H20 V10 M20 4 L11 13 M10 6 H5 V19 H18 V14") } }
    val Trash: ImageVector by lazy { vec("Trash") { strokePath("M4 7 H20 M9 7 V4 H15 V7 M6 7 L7 20 H17 L18 7 M10 11 V16 M14 11 V16") } }
    val Check: ImageVector by lazy { vec("Check") { strokePath("M5 12.5 L10 17.5 L19 7") } }
    val Warning: ImageVector by lazy { vec("Warning") { strokePath("M12 4 L21 19 H3 Z M12 10 V14 M12 16.8 V17") } }
    val Folder: ImageVector by lazy { vec("Folder") { strokePath("M3 6 H9 L11 8 H21 V19 H3 Z") } }
}
