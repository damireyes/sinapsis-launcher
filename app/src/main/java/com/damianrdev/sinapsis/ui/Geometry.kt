package com.damianrdev.sinapsis.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import com.damianrdev.sinapsis.data.DOCK
import kotlin.math.max
import kotlin.math.min

/** Medidas de la pantalla de inicio. Los valores base se tomaron de la jerarquía real de Pixel Launcher en 1344×2992 @480dpi. */
@Immutable
data class Geometry(
    val w: Float = 1f, val h: Float = 1f, val dp: Float = 1f, val statusTop: Float = 0f, val navBottom: Float = 0f,
    val cols: Int = 4, val rows: Int = 6, val dock: Int = 4, val search: Boolean = true, val iconScale: Float = 1f, val labels: Boolean = true
) {
    val side = 21 * dp
    val gapX = 16.3f * dp
    val gapY = 12 * dp
    val top = max(statusTop, 24 * dp) + 12 * dp

    val searchH = 52 * dp
    val searchBottom = h - max(navBottom, 16 * dp) - 23.7f * dp
    val searchRect = Rect(35.7f * dp, searchBottom - searchH, w - 35.7f * dp, searchBottom)

    val dockY = if (search) searchRect.top - 52.5f * dp else h - max(navBottom, 16 * dp) - 66 * dp
    val indicatorY = dockY - 48.8f * dp
    val bottom = dockY - 76.5f * dp

    val cellW = (w - 2 * side - gapX * (cols - 1)) / cols
    val cellH = (bottom - top - gapY * (rows - 1)) / rows
    val iconR = min(29.5f * dp * iconScale, min(cellW * 0.46f, (cellH - if (labels) 26 * dp else 4 * dp) * 0.48f))
    val dockR = min(29.5f * dp * iconScale, (w - 2 * side) / dock * 0.44f)
    val sheetTop = max(statusTop, 24 * dp)

    fun rect(page: Int, x: Int, y: Int, sw: Int = 1, sh: Int = 1): Rect {
        if (page == DOCK) {
            val dw = (w - 2 * side - gapX * (dock - 1)) / dock
            val l = side + x * (dw + gapX)
            return Rect(l, dockY - 44 * dp, l + dw, dockY + 44 * dp)
        }
        val l = side + x * (cellW + gapX)
        val t = top + y * (cellH + gapY)
        return Rect(l, t, l + sw * cellW + (sw - 1) * gapX, t + sh * cellH + (sh - 1) * gapY)
    }

    /** Centro del ícono dentro de su celda. */
    fun iconCy(r: Rect, page: Int) = if (page == DOCK) dockY else r.center.y - if (labels) 12 * dp else 0f
}
