package com.shroud.crossprofile.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight bundled Material-style 24dp vector icons replacing the huge
 * `material-icons-extended` artifact for fast builds and a lean APK.
 */
object CrossProfileIcons {

    private fun icon(name: String, autoMirror: Boolean = false, block: androidx.compose.ui.graphics.vector.ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = autoMirror
        ).apply(block).build()

    val AutoAwesome: ImageVector by lazy {
        icon("AutoAwesome") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 9f); lineTo(20.25f, 6.25f); lineTo(23f, 5f); lineTo(20.25f, 3.75f); lineTo(19f, 1f)
                lineTo(17.75f, 3.75f); lineTo(15f, 5f); lineTo(17.75f, 6.25f); close()
                moveTo(11.5f, 9.5f); lineTo(9f, 4f); lineTo(6.5f, 9.5f); lineTo(1f, 12f); lineTo(6.5f, 14.5f)
                lineTo(9f, 20f); lineTo(11.5f, 14.5f); lineTo(17f, 12f); close()
                moveTo(19f, 15f); lineTo(17.75f, 17.75f); lineTo(15f, 19f); lineTo(17.75f, 20.25f)
                lineTo(19f, 23f); lineTo(20.25f, 20.25f); lineTo(23f, 19f); lineTo(20.25f, 17.75f); close()
            }
        }
    }

    val BubbleChart: ImageVector by lazy {
        icon("BubbleChart") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(7.2f, 11.2f); curveTo(5.43f, 11.2f, 4f, 12.63f, 4f, 14.4f)
                curveTo(4f, 16.17f, 5.43f, 17.6f, 7.2f, 17.6f)
                curveTo(8.97f, 17.6f, 10.4f, 16.17f, 10.4f, 14.4f)
                curveTo(10.4f, 12.63f, 8.97f, 11.2f, 7.2f, 11.2f); close()
                moveTo(14.8f, 16f); curveTo(13.69f, 16f, 12.8f, 16.89f, 12.8f, 18f)
                curveTo(12.8f, 19.11f, 13.69f, 20f, 14.8f, 20f)
                curveTo(15.91f, 20f, 16.8f, 19.11f, 16.8f, 18f)
                curveTo(16.8f, 16.89f, 15.91f, 16f, 14.8f, 16f); close()
                moveTo(15.2f, 4f); curveTo(12.55f, 4f, 10.4f, 6.15f, 10.4f, 8.8f)
                curveTo(10.4f, 11.45f, 12.55f, 13.6f, 15.2f, 13.6f)
                curveTo(17.85f, 13.6f, 20f, 11.45f, 20f, 8.8f)
                curveTo(20f, 6.15f, 17.85f, 4f, 15.2f, 4f); close()
            }
        }
    }

    val Cancel: ImageVector by lazy {
        icon("Cancel") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2f); curveTo(6.47f, 2f, 2f, 6.47f, 2f, 12f)
                curveTo(2f, 17.53f, 6.47f, 22f, 12f, 22f)
                curveTo(17.53f, 22f, 22f, 17.53f, 22f, 12f)
                curveTo(22f, 6.47f, 17.53f, 2f, 12f, 2f); close()
                moveTo(16.3f, 16.3f); lineTo(12f, 13.41f); lineTo(7.7f, 16.3f)
                lineTo(6.29f, 14.89f); lineTo(10.59f, 12f); lineTo(6.29f, 9.11f)
                lineTo(7.7f, 7.7f); lineTo(12f, 10.59f); lineTo(16.3f, 7.7f)
                lineTo(17.71f, 9.11f); lineTo(13.41f, 12f); lineTo(17.71f, 14.89f); close()
            }
        }
    }

    val DashboardCustomize: ImageVector by lazy {
        icon("DashboardCustomize") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 3f); horizontalLineTo(11f); verticalLineTo(11f); horizontalLineTo(3f); close()
                moveTo(13f, 3f); horizontalLineTo(21f); verticalLineTo(11f); horizontalLineTo(13f); close()
                moveTo(3f, 13f); horizontalLineTo(11f); verticalLineTo(21f); horizontalLineTo(3f); close()
                moveTo(18f, 13f); horizontalLineTo(16f); verticalLineTo(16f); horizontalLineTo(13f)
                verticalLineTo(18f); horizontalLineTo(16f); verticalLineTo(21f); horizontalLineTo(18f)
                verticalLineTo(18f); horizontalLineTo(21f); verticalLineTo(16f); horizontalLineTo(18f); close()
            }
        }
    }

    val DeleteForever: ImageVector by lazy {
        icon("DeleteForever") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 19f); curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f); horizontalLineTo(16f)
                curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f); verticalLineTo(7f); horizontalLineTo(6f); close()
                moveTo(8.46f, 11.88f); lineTo(9.87f, 10.47f); lineTo(12f, 12.59f); lineTo(14.12f, 10.47f)
                lineTo(15.53f, 11.88f); lineTo(13.41f, 14f); lineTo(15.53f, 16.12f); lineTo(14.12f, 17.53f)
                lineTo(12f, 15.41f); lineTo(9.88f, 17.53f); lineTo(8.47f, 16.12f); lineTo(10.59f, 14f); close()
                moveTo(15.5f, 4f); lineTo(14.5f, 3f); horizontalLineTo(9.5f); lineTo(8.5f, 4f)
                horizontalLineTo(5f); verticalLineTo(6f); horizontalLineTo(19f); verticalLineTo(4f); close()
            }
        }
    }

    val DeleteSweep: ImageVector by lazy {
        icon("DeleteSweep") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(15f, 16f); horizontalLineTo(19f); verticalLineTo(18f); horizontalLineTo(15f); close()
                moveTo(15f, 8f); horizontalLineTo(22f); verticalLineTo(10f); horizontalLineTo(15f); close()
                moveTo(15f, 12f); horizontalLineTo(21f); verticalLineTo(14f); horizontalLineTo(15f); close()
                moveTo(3f, 18f); curveTo(3f, 19.1f, 3.9f, 20f, 5f, 20f); horizontalLineTo(11f)
                curveTo(12.1f, 20f, 13f, 19.1f, 13f, 18f); verticalLineTo(8f); horizontalLineTo(3f); close()
                moveTo(14f, 5f); horizontalLineTo(11f); lineTo(10f, 4f); horizontalLineTo(6f)
                lineTo(5f, 5f); horizontalLineTo(2f); verticalLineTo(7f); horizontalLineTo(14f); close()
            }
        }
    }

    val ErrorOutline: ImageVector by lazy {
        icon("ErrorOutline") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(11f, 15f); horizontalLineTo(13f); verticalLineTo(17f); horizontalLineTo(11f); close()
                moveTo(11f, 7f); horizontalLineTo(13f); verticalLineTo(13f); horizontalLineTo(11f); close()
                moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.47f, 22f, 11.99f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 11.99f, 2f); close()
                moveTo(12f, 20f); curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f)
                curveTo(4f, 7.58f, 7.58f, 4f, 12f, 4f)
                curveTo(16.42f, 4f, 20f, 7.58f, 20f, 12f)
                curveTo(20f, 16.42f, 16.42f, 20f, 12f, 20f); close()
            }
        }
    }

    val History: ImageVector by lazy {
        icon("History") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(13f, 3f); curveTo(8.03f, 3f, 4f, 7.03f, 4f, 12f); horizontalLineTo(1f)
                lineTo(4.89f, 15.89f); lineTo(4.96f, 16.03f); lineTo(9f, 12f); horizontalLineTo(6f)
                curveTo(6f, 8.13f, 9.13f, 5f, 13f, 5f); curveTo(16.87f, 5f, 20f, 8.13f, 20f, 12f)
                curveTo(20f, 15.87f, 16.87f, 19f, 13f, 19f); curveTo(11.07f, 19f, 9.32f, 18.21f, 8.06f, 16.94f)
                lineTo(6.64f, 18.36f); curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f)
                curveTo(17.97f, 21f, 22f, 16.97f, 22f, 12f); curveTo(22f, 7.03f, 17.97f, 3f, 13f, 3f); close()
                moveTo(12f, 8f); verticalLineTo(13f); lineTo(16.28f, 15.54f); lineTo(17f, 14.33f)
                lineTo(13.5f, 12.25f); verticalLineTo(8f); close()
            }
        }
    }

    val ImageSearch: ImageVector by lazy {
        icon("ImageSearch") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18f, 13f); verticalLineTo(19f); horizontalLineTo(4f); verticalLineTo(5f)
                horizontalLineTo(10f); verticalLineTo(3f); horizontalLineTo(4f)
                curveTo(2.9f, 3f, 2f, 3.9f, 2f, 5f); verticalLineTo(19f)
                curveTo(2f, 20.1f, 2.9f, 21f, 4f, 21f); horizontalLineTo(18f)
                curveTo(19.1f, 21f, 20f, 20.1f, 20f, 19f); verticalLineTo(13f); close()
                moveTo(15.5f, 11f); curveTo(16.65f, 11f, 17.71f, 10.58f, 18.53f, 9.88f)
                lineTo(21.15f, 12.5f); lineTo(22.56f, 11.09f); lineTo(19.94f, 8.47f)
                curveTo(20.6f, 7.66f, 21f, 6.63f, 21f, 5.5f)
                curveTo(21f, 2.46f, 18.54f, 0f, 15.5f, 0f)
                curveTo(12.46f, 0f, 10f, 2.46f, 10f, 5.5f)
                curveTo(10f, 8.54f, 12.46f, 11f, 15.5f, 11f); close()
                moveTo(15.5f, 2f); curveTo(17.43f, 2f, 19f, 3.57f, 19f, 5.5f)
                curveTo(19f, 7.43f, 17.43f, 9f, 15.5f, 9f)
                curveTo(13.57f, 9f, 12f, 7.43f, 12f, 5.5f)
                curveTo(12f, 3.57f, 13.57f, 2f, 15.5f, 2f); close()
                moveTo(5f, 17f); horizontalLineTo(17f); lineTo(13f, 12f); lineTo(10f, 16f); lineTo(8f, 13.5f); close()
            }
        }
    }

    val Key: ImageVector by lazy {
        icon("Key") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12.65f, 10f); curveTo(11.83f, 7.67f, 9.61f, 6f, 7f, 6f)
                curveTo(3.69f, 6f, 1f, 8.69f, 1f, 12f); curveTo(1f, 15.31f, 3.69f, 18f, 7f, 18f)
                curveTo(9.61f, 18f, 11.83f, 16.33f, 12.65f, 14f); horizontalLineTo(17f)
                verticalLineTo(18f); horizontalLineTo(21f); verticalLineTo(14f); horizontalLineTo(23f)
                verticalLineTo(10f); close()
                moveTo(7f, 14f); curveTo(5.9f, 14f, 5f, 13.1f, 5f, 12f)
                curveTo(5f, 10.9f, 5.9f, 10f, 7f, 10f)
                curveTo(8.1f, 10f, 9f, 10.9f, 9f, 12f)
                curveTo(9f, 13.1f, 8.1f, 14f, 7f, 14f); close()
            }
        }
    }

    val Layers: ImageVector by lazy {
        icon("Layers") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(11.99f, 18.54f); lineTo(4.62f, 12.81f); lineTo(3f, 14.07f)
                lineTo(12f, 21.07f); lineTo(21f, 14.07f); lineTo(19.37f, 12.8f); close()
                moveTo(12f, 16f); lineTo(19.36f, 10.27f); lineTo(21f, 9f)
                lineTo(12f, 2f); lineTo(3f, 9f); lineTo(4.63f, 10.27f); close()
            }
        }
    }

    val OpenInNew: ImageVector by lazy {
        icon("OpenInNew", autoMirror = true) {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 19f); horizontalLineTo(5f); verticalLineTo(5f); horizontalLineTo(12f)
                verticalLineTo(3f); horizontalLineTo(5f); curveTo(3.89f, 3f, 3f, 3.9f, 3f, 5f)
                verticalLineTo(19f); curveTo(3f, 20.1f, 3.89f, 21f, 5f, 21f); horizontalLineTo(19f)
                curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineTo(12f); horizontalLineTo(19f); close()
                moveTo(14f, 3f); verticalLineTo(5f); horizontalLineTo(17.59f)
                lineTo(7.76f, 14.83f); lineTo(9.17f, 16.24f); lineTo(19f, 6.41f)
                verticalLineTo(10f); horizontalLineTo(21f); verticalLineTo(3f); close()
            }
        }
    }

    val Palette: ImageVector by lazy {
        icon("Palette") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 3f); curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f)
                curveTo(3f, 16.97f, 7.03f, 21f, 12f, 21f)
                curveTo(12.83f, 21f, 13.5f, 20.33f, 13.5f, 19.5f)
                curveTo(13.5f, 19.11f, 13.35f, 18.76f, 13.11f, 18.49f)
                curveTo(12.88f, 18.23f, 12.73f, 17.88f, 12.73f, 17.5f)
                curveTo(12.73f, 16.67f, 13.4f, 16f, 14.23f, 16f); horizontalLineTo(16f)
                curveTo(18.76f, 16f, 21f, 13.76f, 21f, 11f)
                curveTo(21f, 6.58f, 16.97f, 3f, 12f, 3f); close()
                moveTo(6.5f, 12f); curveTo(5.67f, 12f, 5f, 11.33f, 5f, 10.5f)
                curveTo(5f, 9.67f, 5.67f, 9f, 6.5f, 9f); curveTo(7.33f, 9f, 8f, 9.67f, 8f, 10.5f)
                curveTo(8f, 11.33f, 7.33f, 12f, 6.5f, 12f); close()
                moveTo(9.5f, 8f); curveTo(8.67f, 8f, 8f, 7.33f, 8f, 6.5f)
                curveTo(8f, 5.67f, 8.67f, 5f, 9.5f, 5f); curveTo(10.33f, 5f, 11f, 5.67f, 11f, 6.5f)
                curveTo(11f, 7.33f, 10.33f, 8f, 9.5f, 8f); close()
                moveTo(14.5f, 8f); curveTo(13.67f, 8f, 13f, 7.33f, 13f, 6.5f)
                curveTo(13f, 5.67f, 13.67f, 5f, 14.5f, 5f); curveTo(15.33f, 5f, 16f, 5.67f, 16f, 6.5f)
                curveTo(16f, 7.33f, 15.33f, 8f, 14.5f, 8f); close()
                moveTo(17.5f, 12f); curveTo(16.67f, 12f, 16f, 11.33f, 16f, 10.5f)
                curveTo(16f, 9.67f, 16.67f, 9f, 17.5f, 9f); curveTo(18.33f, 9f, 19f, 9.67f, 19f, 10.5f)
                curveTo(19f, 11.33f, 18.33f, 12f, 17.5f, 12f); close()
            }
        }
    }

    val Radar: ImageVector by lazy {
        icon("Radar") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 20f); curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f)
                curveTo(4f, 7.58f, 7.58f, 4f, 12f, 4f)
                curveTo(16.42f, 4f, 20f, 7.58f, 20f, 12f)
                curveTo(20f, 16.42f, 16.42f, 20f, 12f, 20f); close()
                moveTo(12f, 6f); curveTo(8.69f, 6f, 6f, 8.69f, 6f, 12f)
                curveTo(6f, 15.31f, 8.69f, 18f, 12f, 18f)
                curveTo(15.31f, 18f, 18f, 15.31f, 18f, 12f)
                curveTo(18f, 8.69f, 15.31f, 6f, 12f, 6f); close()
                moveTo(12f, 16f); curveTo(9.79f, 16f, 8f, 14.21f, 8f, 12f)
                curveTo(8f, 9.79f, 9.79f, 8f, 12f, 8f)
                curveTo(14.21f, 8f, 16f, 9.79f, 16f, 12f)
                curveTo(16f, 14.21f, 14.21f, 16f, 12f, 16f); close()
                moveTo(12f, 10f); curveTo(10.9f, 10f, 10f, 10.9f, 10f, 12f)
                curveTo(10f, 13.1f, 10.9f, 14f, 12f, 14f)
                curveTo(13.1f, 14f, 14f, 13.1f, 14f, 12f)
                curveTo(14f, 10.9f, 13.1f, 10f, 12f, 10f); close()
            }
        }
    }

    val RestartAlt: ImageVector by lazy {
        icon("RestartAlt") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 5f); verticalLineTo(1f); lineTo(7f, 6f); lineTo(12f, 11f); verticalLineTo(7f)
                curveTo(15.31f, 7f, 18f, 9.69f, 18f, 13f)
                curveTo(18f, 16.31f, 15.31f, 19f, 12f, 19f)
                curveTo(8.69f, 19f, 6f, 16.31f, 6f, 13f); horizontalLineTo(4f)
                curveTo(4f, 17.42f, 7.58f, 21f, 12f, 21f)
                curveTo(16.42f, 21f, 20f, 17.42f, 20f, 13f)
                curveTo(20f, 8.58f, 16.42f, 5f, 12f, 5f); close()
            }
        }
    }

    val Schedule: ImageVector by lazy {
        icon("Schedule") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.47f, 22f, 11.99f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 11.99f, 2f); close()
                moveTo(12f, 20f); curveTo(7.58f, 20f, 4f, 16.42f, 4f, 12f)
                curveTo(4f, 7.58f, 7.58f, 4f, 12f, 4f)
                curveTo(16.42f, 4f, 20f, 7.58f, 20f, 12f)
                curveTo(20f, 16.42f, 16.42f, 20f, 12f, 20f); close()
                moveTo(12.5f, 7f); horizontalLineTo(11f); verticalLineTo(13f)
                lineTo(16.25f, 16.15f); lineTo(17f, 14.92f); lineTo(12.5f, 12.25f); close()
            }
        }
    }

    val Security: ImageVector by lazy {
        icon("Security") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 1f); lineTo(3f, 5f); verticalLineTo(11f)
                curveTo(3f, 16.55f, 6.84f, 21.74f, 12f, 23f)
                curveTo(17.16f, 21.74f, 21f, 16.55f, 21f, 11f)
                verticalLineTo(5f); close()
                moveTo(12f, 11.99f); horizontalLineTo(19f)
                curveTo(18.47f, 16.11f, 15.72f, 19.78f, 12f, 20.93f)
                verticalLineTo(12f); horizontalLineTo(5f); verticalLineTo(6.3f)
                lineTo(12f, 3.19f); close()
            }
        }
    }

    val SwapHoriz: ImageVector by lazy {
        icon("SwapHoriz") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6.99f, 11f); lineTo(3f, 15f); lineTo(6.99f, 19f); verticalLineTo(16f)
                horizontalLineTo(14f); verticalLineTo(14f); horizontalLineTo(6.99f); close()
                moveTo(21f, 9f); lineTo(17.01f, 5f); verticalLineTo(8f); horizontalLineTo(10f)
                verticalLineTo(10f); horizontalLineTo(17.01f); verticalLineTo(13f); close()
            }
        }
    }

    val TravelExplore: ImageVector by lazy {
        icon("TravelExplore") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19.3f, 16.9f); curveTo(19.7f, 16.2f, 20f, 15.4f, 20f, 14.5f)
                curveTo(20f, 12f, 18f, 10f, 15.5f, 10f)
                curveTo(13f, 10f, 11f, 12f, 11f, 14.5f)
                curveTo(11f, 17f, 13f, 19f, 15.5f, 19f)
                curveTo(16.4f, 19f, 17.2f, 18.7f, 17.9f, 18.3f)
                lineTo(21.1f, 21.5f); lineTo(22.5f, 20.1f); close()
                moveTo(15.5f, 17f); curveTo(14.12f, 17f, 13f, 15.88f, 13f, 14.5f)
                curveTo(13f, 13.12f, 14.12f, 12f, 15.5f, 12f)
                curveTo(16.88f, 12f, 18f, 13.12f, 18f, 14.5f)
                curveTo(18f, 15.88f, 16.88f, 17f, 15.5f, 17f); close()
                moveTo(12f, 20f); curveTo(7.59f, 20f, 4f, 16.41f, 4f, 12f)
                curveTo(4f, 7.59f, 7.59f, 4f, 12f, 4f)
                curveTo(15.58f, 4f, 18.61f, 6.35f, 19.63f, 9.6f)
                lineTo(21.55f, 9.05f); curveTo(20.26f, 4.97f, 16.48f, 2f, 12f, 2f)
                curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f); close()
            }
        }
    }

    val Visibility: ImageVector by lazy {
        icon("Visibility") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 4.5f); curveTo(7f, 4.5f, 2.73f, 7.61f, 1f, 12f)
                curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f)
                curveTo(17f, 19.5f, 21.27f, 16.39f, 23f, 12f)
                curveTo(21.27f, 7.61f, 17f, 4.5f, 12f, 4.5f); close()
                moveTo(12f, 17f); curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f)
                curveTo(7f, 9.24f, 9.24f, 7f, 12f, 7f)
                curveTo(14.76f, 7f, 17f, 9.24f, 17f, 12f)
                curveTo(17f, 14.76f, 14.76f, 17f, 12f, 17f); close()
                moveTo(12f, 9f); curveTo(10.34f, 9f, 9f, 10.34f, 9f, 12f)
                curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f)
                curveTo(13.66f, 15f, 15f, 13.66f, 15f, 12f)
                curveTo(15f, 10.34f, 13.66f, 9f, 12f, 9f); close()
            }
        }
    }

    val VisibilityOff: ImageVector by lazy {
        icon("VisibilityOff") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 7f); curveTo(14.76f, 7f, 17f, 9.24f, 17f, 12f)
                curveTo(17f, 12.65f, 16.87f, 13.26f, 16.64f, 13.83f); lineTo(19.56f, 16.75f)
                curveTo(21.07f, 15.49f, 22.26f, 13.86f, 22.99f, 12f)
                curveTo(21.26f, 7.61f, 16.99f, 4.5f, 11.99f, 4.5f)
                curveTo(10.59f, 4.5f, 9.25f, 4.75f, 8.01f, 5.2f); lineTo(10.17f, 7.36f)
                curveTo(10.74f, 7.13f, 11.35f, 7f, 12f, 7f); close()
                moveTo(2f, 4.27f); lineTo(4.28f, 6.55f); lineTo(4.74f, 7.01f)
                curveTo(3.08f, 8.3f, 1.78f, 10.02f, 1f, 12f)
                curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f)
                curveTo(13.55f, 19.5f, 15.03f, 19.2f, 16.38f, 18.66f); lineTo(16.8f, 19.08f)
                lineTo(19.73f, 22f); lineTo(21f, 20.73f); lineTo(3.27f, 3f); close()
                moveTo(7.53f, 9.8f); lineTo(9.08f, 11.35f)
                curveTo(9.03f, 11.56f, 9f, 11.78f, 9f, 12f)
                curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f)
                curveTo(12.22f, 15f, 12.44f, 14.97f, 12.65f, 14.92f); lineTo(14.2f, 16.47f)
                curveTo(13.53f, 16.8f, 12.79f, 17f, 12f, 17f)
                curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f)
                curveTo(7f, 11.21f, 7.2f, 10.47f, 7.53f, 9.8f); close()
            }
        }
    }

    val WarningAmber: ImageVector by lazy {
        icon("WarningAmber") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 5.99f); lineTo(19.53f, 19f); horizontalLineTo(4.47f); close()
                moveTo(12f, 2f); lineTo(1f, 21f); horizontalLineTo(23f); close()
                moveTo(13f, 16f); horizontalLineTo(11f); verticalLineTo(18f); horizontalLineTo(13f); close()
                moveTo(13f, 10f); horizontalLineTo(11f); verticalLineTo(14f); horizontalLineTo(13f); close()
            }
        }
    }
}
