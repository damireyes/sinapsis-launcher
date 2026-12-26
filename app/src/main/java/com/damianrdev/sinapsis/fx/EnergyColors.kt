package com.damianrdev.sinapsis.fx

import android.content.Context
import androidx.core.graphics.ColorUtils
import com.damianrdev.sinapsis.data.Energy

/** Los tres tonos por los que corre la energía. Los comparten íconos, vidrio y escena GL. */
class EnergyColors {
    var a = 0xFF3F8CFF.toInt(); var b = 0xFF9A6BFF.toInt(); var c = 0xFFFF7FB2.toInt()

    fun resolve(ctx: Context, mode: Energy): EnergyColors {
        if (mode == Energy.GEMINI) { a = 0xFF3F8CFF.toInt(); b = 0xFF9A6BFF.toInt(); c = 0xFFFF7FB2.toInt(); return this }
        // Del fondo de pantalla: el acento, un vecino de tono y el terciario, con saturación mínima para que emitan luz.
        a = tone(ctx.getColor(android.R.color.system_accent1_400), 0f, 0.85f, 0.60f)
        b = tone(ctx.getColor(android.R.color.system_accent1_400), 38f, 0.85f, 0.68f)
        c = tone(ctx.getColor(android.R.color.system_accent3_300), 12f, 0.90f, 0.74f)
        return this
    }

    companion object {
        fun tone(color: Int, hue: Float, sat: Float, light: Float): Int {
            val h = FloatArray(3); ColorUtils.colorToHSL(color, h)
            h[0] = (h[0] + hue + 360f) % 360f; h[1] = h[1].coerceAtLeast(sat); h[2] = light
            return ColorUtils.HSLToColor(h)
        }
    }
}
