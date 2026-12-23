package dev.martinvergara.pizarra.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The bar's icons: one pen stroke each, all of the same weight. */
object TintaIcons {
    private fun icon(name: String, path: String, mirror: Boolean = false, weight: Float = 1.7f): Lazy<ImageVector> = lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror)
            .addPath(addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = weight, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            .build()
    }

    val Drawings by icon("Drawings", "M4 16.5C7 9 10 7 11 9.5S8 17 11 17s4-6 6-6 .5 5 3 5")
    val Folders by icon("Folders", "M4 7.5A1.5 1.5 0 0 1 5.5 6H10l2 2.2h6.5A1.5 1.5 0 0 1 20 9.7V17a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 17Z")
    val Style by icon("Style", "M4 8h9M17 8h3M4 16h3M11 16h9M15 5.8v4.4M9 13.8v4.4")
    val Search by icon("Search", "M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13ZM15.3 15.3 20 20")
    val Plus by icon("Plus", "M12 5v14M5 12h14")
    val Back by icon("Back", "M14.5 5.5 8 12l6.5 6.5", mirror = true)
    val Undo by icon("Undo", "M8.5 5.5 4.5 9.5l4 4M5 9.5h9a5 5 0 0 1 0 10h-3")
    val Redo by icon("Redo", "M15.5 5.5 19.5 9.5l-4 4M19 9.5h-9a5 5 0 0 0 0 10h3")
    val More by icon("More", "M6 12h.01M12 12h.01M18 12h.01", weight = 2.8f)
    val Fit by icon("Fit", "M4 9V5.5A1.5 1.5 0 0 1 5.5 4H9M15 4h3.5A1.5 1.5 0 0 1 20 5.5V9M20 15v3.5a1.5 1.5 0 0 1-1.5 1.5H15M9 20H5.500A1.5 1.5 0 0 1 4 18.5V15M12 11.5v1M11.500 12h1")
    val Close by icon("Close", "M6 6l12 12M18 6 6 18")
    val Check by icon("Check", "M5 12.5l4.500 4.500L19 7.500")

    val Select by icon("Select", "M4 4h3M10 4h4M17 4h3v3M20 10v3M4 7v3M4 13v3M4 19v1h3M10 20h1M14 13l7 3-3 1.200L16.800 20.500Z")
    val Text by icon("Text", "M6 7V5.5h12V7M12 5.5v13M9.500 18.500h5")
    val Eraser by icon("Eraser", "M8.500 18.500 4.500 14.500 14 5l5.500 5.500-8 8ZM9.500 9.500l5.500 5.500M8.500 18.500H20")
    val Rectangle by icon("Rectangle", "M4 6h16v12H4Z")
    val Ellipse by icon("Ellipse", "M3.500 12a8.500 6.500 0 1 0 17 0 8.500 6.500 0 1 0-17 0Z")
    val Diamond by icon("Diamond", "M12 3.500 20.500 12 12 20.500 3.500 12Z")
    val Ruler by icon("Ruler", "M4 16.500 16.500 4 20 7.500 7.500 20ZM8 12.500l1.500 1.500M11 9.500l2 2M14 6.500l1.500 1.500")
    val Line by icon("Line", "M5 19 19 5")
    val Arrow by icon("Arrow", "M5 19 19 5M10.500 5H19v8.500")
}
