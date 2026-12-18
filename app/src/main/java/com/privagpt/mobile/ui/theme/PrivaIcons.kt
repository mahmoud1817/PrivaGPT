package com.privagpt.mobile.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight inline Material vector icons replacing the ~30MB `material-icons-extended` artifact.
 */
object PrivaIcons {

    val Filter: ImageVector by lazy {
        icon("Filter") {
            moveTo(4f, 4f); horizontalLineTo(20f); verticalLineTo(6f); lineTo(14f, 13f)
            verticalLineTo(20f); lineTo(10f, 17f); verticalLineTo(13f); lineTo(4f, 6f); close()
        }
    }

    val AutoAwesome: ImageVector by lazy {
        icon("AutoAwesome") {
            moveTo(19f, 9f); lineTo(20.25f, 6.25f); lineTo(23f, 5f); lineTo(20.25f, 3.75f); lineTo(19f, 1f)
            lineTo(17.75f, 3.75f); lineTo(15f, 5f); lineTo(17.75f, 6.25f); close()
            moveTo(11.5f, 9.5f); lineTo(9f, 4f); lineTo(6.5f, 9.5f); lineTo(1f, 12f); lineTo(6.5f, 14.5f)
            lineTo(9f, 20f); lineTo(11.5f, 14.5f); lineTo(17f, 12f); close()
            moveTo(19f, 15f); lineTo(17.75f, 17.75f); lineTo(15f, 19f); lineTo(17.75f, 20.25f)
            lineTo(19f, 23f); lineTo(20.25f, 20.25f); lineTo(23f, 19f); lineTo(20.25f, 17.75f); close()
        }
    }

    val Chat: ImageVector by lazy {
        icon("Chat") {
            moveTo(20f, 2f); horizontalLineTo(4f); curveTo(2.9f, 2f, 2f, 2.9f, 2f, 4f); verticalLineTo(22f)
            lineTo(6f, 18f); horizontalLineTo(20f); curveTo(21.1f, 18f, 22f, 17.1f, 22f, 16f); verticalLineTo(4f)
            curveTo(22f, 2.9f, 21.1f, 2f, 20f, 2f); close()
            moveTo(6f, 9f); horizontalLineTo(18f); verticalLineTo(11f); horizontalLineTo(6f); close()
            moveTo(14f, 14f); horizontalLineTo(6f); verticalLineTo(12f); horizontalLineTo(14f); close()
            moveTo(18f, 8f); horizontalLineTo(6f); verticalLineTo(6f); horizontalLineTo(18f); close()
        }
    }

    val ContentCopy: ImageVector by lazy {
        icon("ContentCopy") {
            moveTo(16f, 1f); horizontalLineTo(4f); curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f); verticalLineTo(17f)
            horizontalLineTo(4f); verticalLineTo(3f); horizontalLineTo(16f); close()
            moveTo(19f, 5f); horizontalLineTo(8f); curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f); verticalLineTo(21f)
            curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f); horizontalLineTo(19f); curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f)
            verticalLineTo(7f); curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f); close()
            moveTo(19f, 21f); horizontalLineTo(8f); verticalLineTo(7f); horizontalLineTo(19f); close()
        }
    }

    val ContentPasteGo: ImageVector by lazy {
        icon("ContentPasteGo") {
            moveTo(5f, 5f); horizontalLineTo(7f); verticalLineTo(8f); horizontalLineTo(17f); verticalLineTo(5f)
            horizontalLineTo(19f); verticalLineTo(11f); horizontalLineTo(21f); verticalLineTo(5f)
            curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f); horizontalLineTo(14.82f)
            curveTo(14.4f, 1.84f, 13.3f, 1f, 12f, 1f); curveTo(10.7f, 1f, 9.6f, 1.84f, 9.18f, 3f)
            horizontalLineTo(5f); curveTo(3.9f, 3f, 3f, 3.9f, 3f, 5f); verticalLineTo(19f)
            curveTo(3f, 20.1f, 3.9f, 21f, 5f, 21f); horizontalLineTo(10f); verticalLineTo(19f); horizontalLineTo(5f); close()
            moveTo(12f, 3f); curveTo(12.55f, 3f, 13f, 3.45f, 13f, 4f); curveTo(13f, 4.55f, 12.55f, 5f, 12f, 5f)
            curveTo(11.45f, 5f, 11f, 4.55f, 11f, 4f); curveTo(11f, 3.45f, 11.45f, 3f, 12f, 3f); close()
            moveTo(18.01f, 13f); lineTo(16.59f, 14.41f); lineTo(18.17f, 16f); horizontalLineTo(12f)
            verticalLineTo(18f); horizontalLineTo(18.17f); lineTo(16.59f, 19.58f); lineTo(18.01f, 21f)
            lineTo(22f, 17f); close()
        }
    }

    val Dashboard: ImageVector by lazy {
        icon("Dashboard") {
            moveTo(3f, 13f); horizontalLineTo(11f); verticalLineTo(3f); horizontalLineTo(3f); close()
            moveTo(3f, 21f); horizontalLineTo(11f); verticalLineTo(15f); horizontalLineTo(3f); close()
            moveTo(13f, 21f); horizontalLineTo(21f); verticalLineTo(11f); horizontalLineTo(13f); close()
            moveTo(13f, 3f); verticalLineTo(9f); horizontalLineTo(21f); verticalLineTo(3f); close()
        }
    }

    val Memory: ImageVector by lazy {
        icon("Memory") {
            moveTo(15f, 9f); horizontalLineTo(9f); verticalLineTo(15f); horizontalLineTo(15f); close()
            moveTo(13f, 13f); horizontalLineTo(11f); verticalLineTo(11f); horizontalLineTo(13f); close()
            moveTo(21f, 11f); verticalLineTo(9f); horizontalLineTo(19f); verticalLineTo(7f)
            curveTo(19f, 5.9f, 18.1f, 5f, 17f, 5f); horizontalLineTo(15f); verticalLineTo(3f)
            horizontalLineTo(13f); verticalLineTo(5f); horizontalLineTo(11f); verticalLineTo(3f)
            horizontalLineTo(9f); verticalLineTo(5f); horizontalLineTo(7f); curveTo(5.9f, 5f, 5f, 5.9f, 5f, 7f)
            verticalLineTo(9f); horizontalLineTo(3f); verticalLineTo(11f); horizontalLineTo(5f); verticalLineTo(13f)
            horizontalLineTo(3f); verticalLineTo(15f); horizontalLineTo(5f); verticalLineTo(17f)
            curveTo(5f, 18.1f, 5.9f, 19f, 7f, 19f); horizontalLineTo(9f); verticalLineTo(21f)
            horizontalLineTo(11f); verticalLineTo(19f); horizontalLineTo(13f); verticalLineTo(21f)
            horizontalLineTo(15f); verticalLineTo(19f); horizontalLineTo(17f); curveTo(18.1f, 19f, 19f, 18.1f, 19f, 17f)
            verticalLineTo(15f); horizontalLineTo(21f); verticalLineTo(13f); horizontalLineTo(19f); verticalLineTo(11f); close()
            moveTo(17f, 17f); horizontalLineTo(7f); verticalLineTo(7f); horizontalLineTo(17f); close()
        }
    }

    val Psychology: ImageVector by lazy {
        icon("Psychology") {
            moveTo(13f, 2f); curveTo(8.58f, 2f, 5f, 5.58f, 5f, 10f); curveTo(5f, 12.66f, 6.3f, 15.02f, 8.3f, 16.47f)
            verticalLineTo(20f); curveTo(8.3f, 21.1f, 9.2f, 22f, 10.3f, 22f); horizontalLineTo(15.7f)
            curveTo(16.8f, 22f, 17.7f, 21.1f, 17.7f, 20f); verticalLineTo(16.47f)
            curveTo(19.7f, 15.02f, 21f, 12.66f, 21f, 10f); curveTo(21f, 5.58f, 17.42f, 2f, 13f, 2f); close()
        }
    }

    val Mic: ImageVector by lazy {
        icon("Mic") {
            moveTo(12f, 14f); curveTo(13.66f, 14f, 14.99f, 12.66f, 14.99f, 11f); lineTo(15f, 5f)
            curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f); curveTo(10.34f, 2f, 9f, 3.34f, 9f, 5f); verticalLineTo(11f)
            curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f); close()
            moveTo(17.3f, 11f); curveTo(17.3f, 14f, 14.76f, 16.1f, 12f, 16.1f); curveTo(9.24f, 16.1f, 6.7f, 14f, 6.7f, 11f)
            horizontalLineTo(5f); curveTo(5f, 14.41f, 7.72f, 17.23f, 11f, 17.72f); verticalLineTo(21f)
            horizontalLineTo(13f); verticalLineTo(17.72f); curveTo(16.28f, 17.23f, 19f, 14.41f, 19f, 11f); close()
        }
    }

    val Headphones: ImageVector by lazy {
        icon("Headphones") {
            moveTo(12f, 3f); curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f); verticalLineTo(19f)
            curveTo(3f, 20.1f, 3.9f, 21f, 5f, 21f); horizontalLineTo(8f); verticalLineTo(14f); horizontalLineTo(5f)
            verticalLineTo(12f); curveTo(5f, 8.13f, 8.13f, 5f, 12f, 5f); curveTo(15.87f, 5f, 19f, 8.13f, 19f, 12f)
            verticalLineTo(14f); horizontalLineTo(16f); verticalLineTo(21f); horizontalLineTo(19f)
            curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineTo(12f); curveTo(21f, 7.03f, 16.97f, 3f, 12f, 3f); close()
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            moveTo(6f, 19f); horizontalLineTo(10f); verticalLineTo(5f); horizontalLineTo(6f); close()
            moveTo(14f, 5f); verticalLineTo(19f); horizontalLineTo(18f); verticalLineTo(5f); close()
        }
    }

    val Stop: ImageVector by lazy {
        icon("Stop") {
            moveTo(6f, 6f); horizontalLineTo(18f); verticalLineTo(18f); horizontalLineTo(6f); close()
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            moveTo(5f, 20f); horizontalLineTo(19f); verticalLineTo(18f); horizontalLineTo(5f); close()
            moveTo(19f, 9f); horizontalLineTo(15f); verticalLineTo(3f); horizontalLineTo(9f); verticalLineTo(9f)
            horizontalLineTo(5f); lineTo(12f, 16f); close()
        }
    }

    val RecordVoiceOver: ImageVector by lazy {
        icon("RecordVoiceOver") {
            moveTo(9f, 13f); curveTo(11.21f, 13f, 13f, 11.21f, 13f, 9f); curveTo(13f, 6.79f, 11.21f, 5f, 9f, 5f)
            curveTo(6.79f, 5f, 5f, 6.79f, 5f, 9f); curveTo(5f, 11.21f, 6.79f, 13f, 9f, 13f); close()
            moveTo(9f, 15f); curveTo(6.33f, 15f, 1f, 16.34f, 1f, 19f); verticalLineTo(21f); horizontalLineTo(17f)
            verticalLineTo(19f); curveTo(17f, 16.34f, 11.67f, 15f, 9f, 15f); close()
            moveTo(16.76f, 5.36f); lineTo(15.08f, 7.05f); curveTo(15.92f, 8.21f, 15.92f, 9.79f, 15.08f, 10.95f)
            lineTo(16.76f, 12.64f); curveTo(18.78f, 10.57f, 18.78f, 7.43f, 16.76f, 5.36f); close()
            moveTo(20.07f, 2f); lineTo(18.44f, 3.63f); curveTo(21.15f, 6.6f, 21.15f, 11.4f, 18.44f, 14.37f)
            lineTo(20.07f, 16f); curveTo(23.98f, 12.06f, 23.98f, 5.94f, 20.07f, 2f); close()
        }
    }

    val Subtitles: ImageVector by lazy {
        icon("Subtitles") {
            moveTo(20f, 4f); horizontalLineTo(4f); curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f); verticalLineTo(18f)
            curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f); horizontalLineTo(20f); curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f)
            verticalLineTo(6f); curveTo(22f, 4.9f, 21.1f, 4f, 20f, 4f); close()
            moveTo(4f, 12f); horizontalLineTo(8f); verticalLineTo(14f); horizontalLineTo(4f); close()
            moveTo(14f, 18f); horizontalLineTo(4f); verticalLineTo(16f); horizontalLineTo(14f); close()
            moveTo(20f, 18f); horizontalLineTo(16f); verticalLineTo(16f); horizontalLineTo(20f); close()
            moveTo(20f, 14f); horizontalLineTo(10f); verticalLineTo(12f); horizontalLineTo(20f); close()
        }
    }

    val Layers: ImageVector by lazy {
        icon("Layers") {
            moveTo(11.99f, 18.54f); lineTo(4.62f, 12.81f); lineTo(3f, 14.07f); lineTo(12f, 21.07f)
            lineTo(21f, 14.07f); lineTo(19.37f, 12.8f); close()
            moveTo(12f, 16f); lineTo(19.36f, 10.27f); lineTo(21f, 9f); lineTo(12f, 2f)
            lineTo(3f, 9f); lineTo(4.63f, 10.27f); close()
        }
    }

    val Speed: ImageVector by lazy {
        icon("Speed") {
            moveTo(20.38f, 8.57f); lineTo(19.16f, 10.18f); curveTo(19.69f, 11.34f, 19.95f, 12.64f, 19.89f, 13.99f)
            curveTo(19.8f, 15.86f, 19.04f, 17.6f, 17.8f, 18.92f); horizontalLineTo(6.2f)
            curveTo(4.84f, 17.46f, 4.02f, 15.51f, 4.02f, 13.4f); curveTo(4.02f, 8.98f, 7.6f, 5.4f, 12.02f, 5.4f)
            curveTo(14.12f, 5.4f, 16.05f, 6.22f, 17.49f, 7.56f); lineTo(18.89f, 6.16f)
            curveTo(17.1f, 4.46f, 14.68f, 3.4f, 12.02f, 3.4f); curveTo(6.5f, 3.4f, 2.02f, 7.88f, 2.02f, 13.4f)
            curveTo(2.02f, 16.12f, 3.12f, 18.6f, 4.92f, 20.42f); lineTo(5.5f, 21f); horizontalLineTo(18.5f)
            lineTo(19.08f, 20.42f); curveTo(20.85f, 18.62f, 21.97f, 16.16f, 21.97f, 13.43f)
            curveTo(21.97f, 11.67f, 21.41f, 9.99f, 20.38f, 8.57f); close()
            moveTo(10.59f, 15.41f); curveTo(11.37f, 16.19f, 12.64f, 16.19f, 13.42f, 15.41f)
            lineTo(17.66f, 8.34f); lineTo(10.59f, 12.59f); curveTo(9.8f, 13.37f, 9.8f, 14.63f, 10.59f, 15.41f); close()
        }
    }

    val SmartToy: ImageVector by lazy {
        icon("SmartToy") {
            moveTo(20f, 9f); verticalLineTo(7f); curveTo(20f, 5.9f, 19.1f, 5f, 18f, 5f); horizontalLineTo(15f)
            curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f); curveTo(10.34f, 2f, 9f, 3.34f, 9f, 5f); horizontalLineTo(6f)
            curveTo(4.9f, 5f, 4f, 5.9f, 4f, 7f); verticalLineTo(9f); curveTo(2.9f, 9f, 2f, 9.9f, 2f, 11f)
            verticalLineTo(15f); curveTo(2f, 16.1f, 2.9f, 17f, 4f, 17f); verticalLineTo(19f)
            curveTo(4f, 20.1f, 4.9f, 21f, 6f, 21f); horizontalLineTo(18f); curveTo(19.1f, 21f, 20f, 20.1f, 20f, 19f)
            verticalLineTo(17f); curveTo(21.1f, 17f, 22f, 16.1f, 22f, 15f); verticalLineTo(11f)
            curveTo(22f, 9.9f, 21.1f, 9f, 20f, 9f); close()
            moveTo(9f, 13f); curveTo(8.17f, 13f, 7.5f, 12.33f, 7.5f, 11.5f); curveTo(7.5f, 10.67f, 8.17f, 10f, 9f, 10f)
            curveTo(9.83f, 10f, 10.5f, 10.67f, 10.5f, 11.5f); curveTo(10.5f, 12.33f, 9.83f, 13f, 9f, 13f); close()
            moveTo(15f, 13f); curveTo(14.17f, 13f, 13.5f, 12.33f, 13.5f, 11.5f); curveTo(13.5f, 10.67f, 14.17f, 10f, 15f, 10f)
            curveTo(15.83f, 10f, 16.5f, 10.67f, 16.5f, 11.5f); curveTo(16.5f, 12.33f, 15.83f, 13f, 15f, 13f); close()
            moveTo(15f, 17f); horizontalLineTo(9f); verticalLineTo(15f); horizontalLineTo(15f); close()
        }
    }

    val CenterFocusStrong: ImageVector by lazy {
        icon("CenterFocusStrong") {
            moveTo(12f, 8f); curveTo(9.79f, 8f, 8f, 9.79f, 8f, 12f); curveTo(8f, 14.21f, 9.79f, 16f, 12f, 16f)
            curveTo(14.21f, 16f, 16f, 14.21f, 16f, 12f); curveTo(16f, 9.79f, 14.21f, 8f, 12f, 8f); close()
            moveTo(5f, 15f); horizontalLineTo(3f); verticalLineTo(19f); curveTo(3f, 20.1f, 3.9f, 21f, 5f, 21f)
            horizontalLineTo(9f); verticalLineTo(19f); horizontalLineTo(5f); close()
            moveTo(5f, 5f); horizontalLineTo(9f); verticalLineTo(3f); horizontalLineTo(5f)
            curveTo(3.9f, 3f, 3f, 3.9f, 3f, 5f); verticalLineTo(9f); horizontalLineTo(5f); close()
            moveTo(19f, 3f); horizontalLineTo(15f); verticalLineTo(5f); horizontalLineTo(19f); verticalLineTo(9f)
            horizontalLineTo(21f); verticalLineTo(5f); curveTo(21f, 3.9f, 20.1f, 3f, 19f, 3f); close()
            moveTo(19f, 19f); horizontalLineTo(15f); verticalLineTo(21f); horizontalLineTo(19f)
            curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineTo(15f); horizontalLineTo(19f); close()
        }
    }

    val Visibility: ImageVector by lazy {
        icon("Visibility") {
            moveTo(12f, 4.5f); curveTo(7f, 4.5f, 2.73f, 7.61f, 1f, 12f); curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f)
            curveTo(17f, 19.5f, 21.27f, 16.39f, 23f, 12f); curveTo(21.27f, 7.61f, 17f, 4.5f, 12f, 4.5f); close()
            moveTo(12f, 17f); curveTo(9.24f, 17f, 7f, 14.76f, 7f, 12f); curveTo(7f, 9.24f, 9.24f, 7f, 12f, 7f)
            curveTo(14.76f, 7f, 17f, 9.24f, 17f, 12f); curveTo(17f, 14.76f, 14.76f, 17f, 12f, 17f); close()
            moveTo(12f, 9f); curveTo(10.34f, 9f, 9f, 10.34f, 9f, 12f); curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f)
            curveTo(13.66f, 15f, 15f, 13.66f, 15f, 12f); curveTo(15f, 10.34f, 13.66f, 9f, 12f, 9f); close()
        }
    }

    val VisibilityOff: ImageVector by lazy {
        icon("VisibilityOff") {
            moveTo(12f, 7f); curveTo(14.76f, 7f, 17f, 9.24f, 17f, 12f); curveTo(17f, 12.65f, 16.87f, 13.26f, 16.64f, 13.83f)
            lineTo(19.56f, 16.75f); curveTo(21.07f, 15.49f, 22.26f, 13.86f, 23f, 12f)
            curveTo(21.27f, 7.61f, 17f, 4.5f, 12f, 4.5f); curveTo(10.6f, 4.5f, 9.26f, 4.75f, 8.02f, 5.2f)
            lineTo(10.17f, 7.36f); curveTo(10.74f, 7.13f, 11.35f, 7f, 12f, 7f); close()
            moveTo(2f, 4.27f); lineTo(4.28f, 6.55f); lineTo(4.74f, 7.01f)
            curveTo(3.08f, 8.3f, 1.78f, 10.02f, 1f, 12f); curveTo(2.73f, 16.39f, 7f, 19.5f, 12f, 19.5f)
            curveTo(13.55f, 19.5f, 15.03f, 19.2f, 16.38f, 18.66f); lineTo(16.8f, 19.08f)
            lineTo(19.73f, 22f); lineTo(21f, 20.73f); lineTo(3.27f, 3f); close()
        }
    }

    val EditNote: ImageVector by lazy {
        icon("EditNote") {
            moveTo(3f, 10f); horizontalLineTo(14f); verticalLineTo(12f); horizontalLineTo(3f); close()
            moveTo(3f, 6f); horizontalLineTo(14f); verticalLineTo(8f); horizontalLineTo(3f); close()
            moveTo(3f, 14f); horizontalLineTo(10f); verticalLineTo(16f); horizontalLineTo(3f); close()
            moveTo(18.01f, 12.87f); lineTo(18.72f, 12.16f); curveTo(19.11f, 11.77f, 19.74f, 11.77f, 20.13f, 12.16f)
            lineTo(20.84f, 12.87f); curveTo(21.23f, 13.26f, 21.23f, 13.89f, 20.84f, 14.28f)
            lineTo(20.13f, 14.99f); close()
            moveTo(17.3f, 13.58f); lineTo(19.42f, 15.7f); lineTo(14.12f, 21f); horizontalLineTo(12f); verticalLineTo(18.88f); close()
        }
    }

    val History: ImageVector by lazy {
        icon("History") {
            moveTo(13f, 3f); curveTo(8.03f, 3f, 4f, 7.03f, 4f, 12f); horizontalLineTo(1f); lineTo(4.89f, 15.89f)
            lineTo(4.96f, 16.03f); lineTo(9f, 12f); horizontalLineTo(6f); curveTo(6f, 8.13f, 9.13f, 5f, 13f, 5f)
            curveTo(16.87f, 5f, 20f, 8.13f, 20f, 12f); curveTo(20f, 15.87f, 16.87f, 19f, 13f, 19f)
            curveTo(11.07f, 19f, 9.32f, 18.21f, 8.06f, 16.94f); lineTo(6.64f, 18.36f)
            curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f); curveTo(17.97f, 21f, 22f, 16.97f, 22f, 12f)
            curveTo(22f, 7.03f, 17.97f, 3f, 13f, 3f); close()
            moveTo(12f, 8f); verticalLineTo(13f); lineTo(16.28f, 15.54f); lineTo(17f, 14.33f)
            lineTo(13.5f, 12.25f); verticalLineTo(8f); close()
        }
    }

    val Bolt: ImageVector by lazy {
        icon("Bolt") {
            moveTo(11f, 21f); horizontalLineTo(10f); lineTo(11f, 14f); horizontalLineTo(7.5f)
            curveTo(6.62f, 14f, 6.23f, 12.92f, 6.86f, 12.3f); lineTo(13f, 3f); horizontalLineTo(14f)
            lineTo(13f, 10f); horizontalLineTo(16.5f); curveTo(17.38f, 10f, 17.77f, 11.08f, 17.14f, 11.7f)
            close()
        }
    }

    private fun icon(
        name: String,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.NonZero,
            pathBuilder = block
        )
    }.build()
}
