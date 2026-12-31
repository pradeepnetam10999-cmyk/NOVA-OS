package com.novaos.settings.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight built-in vector icon pack (~10 KB compiled) avoiding multi-MB icon libraries.
 */
object NovaIcons {
    val Back: ImageVector by lazy { strokeIcon("Back") { moveTo(15f, 18f); lineTo(9f, 12f); lineTo(15f, 6f) } }
    val ChevronRight: ImageVector by lazy { strokeIcon("ChevronRight") { moveTo(9f, 18f); lineTo(15f, 12f); lineTo(9f, 6f) } }
    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            moveTo(11f, 4f); arcToRelative(7f, 7f, 0f, true, true, -0.01f, 0f)
            moveTo(20f, 20f); lineTo(16f, 16f)
        }
    }
    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            moveTo(12f, 8.5f); arcToRelative(3.5f, 3.5f, 0f, true, true, -0.01f, 0f)
            moveTo(12f, 2.5f); lineTo(12f, 5f); moveTo(12f, 19f); lineTo(12f, 21.5f)
            moveTo(2.5f, 12f); lineTo(5f, 12f); moveTo(19f, 12f); lineTo(21.5f, 12f)
            moveTo(5.3f, 5.3f); lineTo(7.1f, 7.1f); moveTo(16.9f, 16.9f); lineTo(18.7f, 18.7f)
            moveTo(18.7f, 5.3f); lineTo(16.9f, 7.1f); moveTo(7.1f, 16.9f); lineTo(5.3f, 18.7f)
        }
    }
    val Palette: ImageVector by lazy {
        strokeIcon("Palette") {
            moveTo(12f, 3f); arcToRelative(9f, 9f, 0f, true, true, -0.01f, 18f)
            lineTo(12f, 16f); arcToRelative(2f, 2f, 0f, false, true, 2f, -2f); lineTo(20.5f, 14f)
            moveTo(8f, 10f); lineTo(8.1f, 10f)
            moveTo(12f, 7f); lineTo(12.1f, 7f)
            moveTo(16f, 9f); lineTo(16.1f, 9f)
        }
    }
    val Home: ImageVector by lazy {
        strokeIcon("Home") {
            moveTo(3f, 11f); lineTo(12f, 3.5f); lineTo(21f, 11f)
            moveTo(5.5f, 9.5f); lineTo(5.5f, 20f); lineTo(18.5f, 20f); lineTo(18.5f, 9.5f)
            moveTo(9.5f, 20f); lineTo(9.5f, 14f); lineTo(14.5f, 14f); lineTo(14.5f, 20f)
        }
    }
    val Grid: ImageVector by lazy {
        strokeIcon("Grid") {
            moveTo(4f, 4f); lineTo(10f, 4f); lineTo(10f, 10f); lineTo(4f, 10f); close()
            moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f); lineTo(14f, 10f); close()
            moveTo(4f, 14f); lineTo(10f, 14f); lineTo(10f, 20f); lineTo(4f, 20f); close()
            moveTo(14f, 14f); lineTo(20f, 14f); lineTo(20f, 20f); lineTo(14f, 20f); close()
        }
    }
    val Memory: ImageVector by lazy {
        strokeIcon("Memory") {
            moveTo(5f, 7f); lineTo(19f, 7f); lineTo(19f, 17f); lineTo(5f, 17f); close()
            moveTo(8f, 10f); lineTo(10f, 10f); lineTo(10f, 14f); lineTo(8f, 14f); close()
            moveTo(14f, 10f); lineTo(16f, 10f); lineTo(16f, 14f); lineTo(14f, 14f); close()
            moveTo(8f, 4f); lineTo(8f, 7f); moveTo(12f, 4f); lineTo(12f, 7f); moveTo(16f, 4f); lineTo(16f, 7f)
            moveTo(8f, 17f); lineTo(8f, 20f); moveTo(12f, 17f); lineTo(12f, 20f); moveTo(16f, 17f); lineTo(16f, 20f)
        }
    }
    val Gpu: ImageVector by lazy {
        strokeIcon("Gpu") {
            moveTo(3f, 8f); lineTo(21f, 8f); lineTo(21f, 16f); lineTo(3f, 16f); close()
            moveTo(9f, 10f); arcToRelative(2f, 2f, 0f, true, true, -0.01f, 0f)
            moveTo(15f, 10f); arcToRelative(2f, 2f, 0f, true, true, -0.01f, 0f)
            moveTo(6f, 16f); lineTo(6f, 19f); moveTo(18f, 16f); lineTo(18f, 19f)
        }
    }
    val Storage: ImageVector by lazy {
        strokeIcon("Storage") {
            moveTo(4f, 6f); lineTo(20f, 6f); lineTo(20f, 10.5f); lineTo(4f, 10.5f); close()
            moveTo(4f, 13.5f); lineTo(20f, 13.5f); lineTo(20f, 18f); lineTo(4f, 18f); close()
            moveTo(7.5f, 8.2f); lineTo(7.6f, 8.2f); moveTo(7.5f, 15.7f); lineTo(7.6f, 15.7f)
        }
    }
    val Speed: ImageVector by lazy {
        strokeIcon("Speed") {
            moveTo(4.5f, 16.5f); arcToRelative(8f, 8f, 0f, true, true, 15f, 0f)
            moveTo(12f, 14f); lineTo(16.5f, 9.5f)
            moveTo(12f, 14f); arcToRelative(1f, 1f, 0f, true, true, -0.01f, 0f)
        }
    }
    val Apps: ImageVector by lazy {
        strokeIcon("Apps") {
            moveTo(12f, 3f); lineTo(20f, 7.5f); lineTo(20f, 16.5f); lineTo(12f, 21f); lineTo(4f, 16.5f); lineTo(4f, 7.5f); close()
            moveTo(4f, 7.5f); lineTo(12f, 12f); lineTo(20f, 7.5f)
            moveTo(12f, 12f); lineTo(12f, 21f)
        }
    }
    val Info: ImageVector by lazy {
        strokeIcon("Info") {
            moveTo(12f, 3f); arcToRelative(9f, 9f, 0f, true, true, -0.01f, 0f)
            moveTo(12f, 11f); lineTo(12f, 16.5f)
            moveTo(12f, 7.6f); lineTo(12.1f, 7.6f)
        }
    }
    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f)
        }
    }
    val Refresh: ImageVector by lazy {
        strokeIcon("Refresh") {
            moveTo(20f, 12f); arcToRelative(8f, 8f, 0f, true, true, -2.3f, -5.6f)
            moveTo(20f, 4f); lineTo(20f, 9f); lineTo(15f, 9f)
        }
    }
    val Upload: ImageVector by lazy {
        strokeIcon("Upload") {
            moveTo(12f, 16f); lineTo(12f, 4f)
            moveTo(7f, 9f); lineTo(12f, 4f); lineTo(17f, 9f)
            moveTo(4f, 17f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 17f)
        }
    }
    val Bolt: ImageVector by lazy {
        strokeIcon("Bolt") {
            moveTo(13f, 2.5f); lineTo(5f, 13.5f); lineTo(11.5f, 13.5f); lineTo(10.5f, 21.5f); lineTo(19f, 10.5f); lineTo(12.5f, 10.5f); close()
        }
    }
    val Bell: ImageVector by lazy {
        strokeIcon("Bell") {
            moveTo(6f, 16f); lineTo(18f, 16f); lineTo(16.5f, 13.5f); lineTo(16.5f, 9.5f)
            arcToRelative(4.5f, 4.5f, 0f, false, false, -9f, 0f); lineTo(7.5f, 13.5f); close()
            moveTo(10f, 18.5f); arcToRelative(2f, 2f, 0f, false, false, 4f, 0f)
        }
    }
    val Trash: ImageVector by lazy {
        strokeIcon("Trash") {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(9f, 7f); lineTo(9f, 4.5f); lineTo(15f, 4.5f); lineTo(15f, 7f)
            moveTo(6.5f, 7f); lineTo(7.5f, 20f); lineTo(16.5f, 20f); lineTo(17.5f, 7f)
        }
    }
    val EyeOff: ImageVector by lazy {
        strokeIcon("EyeOff") {
            moveTo(3f, 3f); lineTo(21f, 21f)
            moveTo(10.5f, 6.2f); arcToRelative(9.5f, 9.5f, 0f, false, true, 10.5f, 5.8f)
            moveTo(3f, 12f); arcToRelative(9.5f, 9.5f, 0f, false, false, 11.2f, 5.8f)
        }
    }

    private fun strokeIcon(
        name: String,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block
        ).build()
    }
}
