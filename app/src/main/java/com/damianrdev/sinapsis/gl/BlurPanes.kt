package com.damianrdev.sinapsis.gl

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.ViewTreeObserver
import android.view.WindowManager.LayoutParams
import com.damianrdev.sinapsis.R
import kotlin.math.roundToInt

/**
 * Desenfoque del fondo del sistema en Android 13 a 16, donde una superficie todavía no puede pedir regiones propias.
 *
 * Cada vidrio es una ventana vacía entre el fondo y la escena: el compositor desenfoca lo que tiene detrás, así que el
 * resultado es el de Android 17, sin leer la imagen ni pedir permisos.
 */
class BlurPanes(private val activity: Activity, private val onUnavailable: () -> Unit) {
    private val panes = arrayOfNulls<Pane>(Frost.SLOTS)

    fun set(list: List<Frost>) {
        if (activity.window.decorView.windowToken == null || activity.isFinishing) return
        // El que se mueve queda listo de antemano: crear una ventana al abrir el cajón costaría un cuadro largo.
        if (list.isNotEmpty() && panes[Frost.MOVING] == null) panes[Frost.MOVING] = Pane(true).also { it.show() }
        for (i in panes.indices) {
            val f = list.lastOrNull { it.slot == i }
            if (f != null && panes[i] == null) panes[i] = Pane(false).also { it.show() }
            panes[i]?.set(f)
        }
    }

    fun release() { for (i in panes.indices) { panes[i]?.dismiss(); panes[i] = null } }

    /** [full]: ventana de toda la pantalla con el vidrio moviéndose adentro. Si no, la ventana mide lo mismo que el vidrio. */
    private inner class Pane(private val full: Boolean) : Dialog(activity, R.style.Theme_Pane), ViewTreeObserver.OnPreDrawListener {
        private val win = window!!
        private var shape = clear()
        private val decor get() = win.decorView
        /** La ventana junta su vidrio y [shape] en capas; por ahí se llega al vidrio, que es el que se mueve. */
        private val glass get() = (shape.callback as? LayerDrawable)?.getDrawable(0)
        private var shown: Frost? = null
        private var known: Drawable? = null
        private var tries = 0

        init {
            setCancelable(false)
            win.setType(LayoutParams.TYPE_APPLICATION_MEDIA) // detrás de la ventana del inicio
            win.addFlags(LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            win.setDecorFitsSystemWindows(false)
            win.setBackgroundDrawable(shape)
            win.attributes = win.attributes.apply {
                gravity = Gravity.TOP or Gravity.LEFT
                layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                setFitInsetsTypes(0)
                if (full) { width = LayoutParams.MATCH_PARENT; height = LayoutParams.MATCH_PARENT } else { width = 1; height = 1 }
            }
            decor.viewTreeObserver.addOnPreDrawListener(this)
            win.setBackgroundBlurRadius(1)
        }

        fun set(f: Frost?) { if (f != shown) { shown = f; apply() } }

        private fun apply() {
            val f = shown
            if (f == null) { glass?.alpha = 0; return }
            val l = f.l.roundToInt(); val t = f.t.roundToInt(); val w = f.r.roundToInt() - l; val h = f.b.roundToInt() - t
            if (!full) win.attributes.let { if (it.x != l || it.y != t || it.width != w || it.height != h) { it.x = l; it.y = t; it.width = w; it.height = h; win.attributes = it } }
            shape.cornerRadius = f.radius
            win.setBackgroundBlurRadius(f.blur.roundToInt().coerceAtLeast(1))
            val g = glass ?: return
            g.alpha = (f.alpha.coerceIn(0f, 1f) * 255).roundToInt()
            if (full) g.setBounds(l, t, l + w, t + h)
            decor.invalidate()
        }

        /** El vidrio aparece cuando la ventana se conecta, visible y de su mismo tamaño: se lo ubica antes de mostrarlo. */
        override fun onPreDraw(): Boolean {
            if (glass == null && activity.windowManager.isCrossWindowBlurEnabled) {
                // Al armar las capas la ventana suelta el fondo que ya tenía puesto; uno nuevo queda enganchado a ellas.
                if (tries++ < 3) { shape = clear(); win.setBackgroundDrawable(shape) } else decor.post(onUnavailable)
            }
            val g = glass
            if (g !== known) { known = g; g?.alpha = 0; decor.post(::apply) }
            return true
        }

        private fun clear() = GradientDrawable().apply { setColor(Color.TRANSPARENT) }
    }
}
