package com.damianrdev.sinapsis.system

import android.app.WallpaperManager
import android.content.Context
import android.os.IBinder
import kotlin.math.abs
import kotlin.math.floor

/**
 * Le da profundidad al fondo real de Android, moviéndolo con las páginas y la inclinación.
 *
 * El launcher no dibuja nunca una copia encima: Android no dice qué recorte de la foto está mostrando, así que
 * cualquier copia puede no calzar, y el reemplazo de una por otro se ve como un salto al salir de una app.
 */
class WallpaperMotion(ctx: Context) {
    private val wm = WallpaperManager.getInstance(ctx)
    private var lean = 0f
    private var sent = Float.NaN
    private var pages = 0

    /** Ventana nueva: Android olvidó la posición. */
    fun reset() { sent = Float.NaN; pages = 0 }

    /** [page] en páginas; [tilt] en −1..1, o null para dejar el fondo donde está mientras se vuelve de una app. */
    fun move(token: IBinder?, page: Float, count: Int, tilt: Float?, deep: Boolean) {
        token ?: return
        if (deep && tilt != null) lean += (tilt.coerceIn(-1f, 1f) - lean) * 0.12f
        // Sin profundidad queda en 0, el encuadre que se eligió en el selector de fondos.
        val x = if (deep) EDGE + (1f - 2 * EDGE) * along(page, count) + EDGE * lean else 0f
        if (count != pages) { pages = count; wm.setWallpaperOffsetSteps(if (count > 1) 1f / (count - 1) else 1f, 1f) }
        if (abs(x - sent) < 0.002f) return
        sent = x; wm.setWallpaperOffsets(token, x, 0.5f)
    }

    /** 0 en la primera página y 1 en la última. Con páginas en círculo, de la última a la primera vuelve sin cortes. */
    private fun along(page: Float, count: Int): Float {
        if (count < 2) return 0f
        val last = count - 1f
        if (page in 0f..last) return page / last
        val p = page - floor(page / count) * count
        return if (p <= last) p / last else 1f - (p - last)
    }

    private companion object { /** Margen a cada lado del recorrido, para la inclinación. */ const val EDGE = 0.10f }
}
