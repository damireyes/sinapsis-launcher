package com.damianrdev.sinapsis.gl

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.RectF
import android.opengl.GLSurfaceView
import android.os.Build
import android.view.BlurRegion
import android.view.Choreographer
import android.view.RoundedRectBlurRegion
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import com.damianrdev.sinapsis.data.Background
import com.damianrdev.sinapsis.data.Particles

/** Región de vidrio esmerilado en px de pantalla. */
data class Frost(val slot: Int, val l: Float, val t: Float, val r: Float, val b: Float, val radius: Float, val alpha: Float, val blur: Float) {
    /** Los fijos van de a uno; cajón, hojas y carpetas se turnan en el que se mueve. */
    companion object { const val SEARCH = 0; const val DOCK = 1; const val MOVING = 2; const val SLOTS = 3 }
}

/**
 * Superficie GL entre el fondo del sistema y la interfaz. Dibuja a demanda: a la tasa máxima mientras
 * hay interacción, a la tasa ambiente elegida si hay algo animado, y nada en absoluto si la escena está quieta.
 */
class SceneView(ctx: Context, onBackdrop: (Bitmap) -> Unit) : GLSurfaceView(ctx), Choreographer.FrameCallback {
    val input = SceneInput()
    private val renderer = SceneRenderer(input) { b -> post { onBackdrop(b) } }
    private var running = false
    private var busyUntil = 0L
    private var lastFrame = 0L
    private var frosts: List<Frost> = emptyList()
    private var panes: BlurPanes? = null
    var onBlurLost: () -> Unit = {}
    var ambientFps = 60

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
        isClickable = false; isFocusable = false
        if (!BLUR_REGIONS) setZOrderMediaOverlay(true) // la luz queda por encima de los vidrios
    }

    private val animated get() = input.particles != Particles.NONE ||
        input.background == Background.AURA || input.background == Background.RIBBONS

    /** Pide cuadros a la tasa de la pantalla durante [ms]. */
    fun wake(ms: Long = 120) {
        busyUntil = maxOf(busyUntil, System.nanoTime() + ms * 1_000_000)
        schedule()
    }

    private var scheduled = false
    private fun schedule() { if (running && !scheduled) { scheduled = true; Choreographer.getInstance().postFrameCallback(this) } }

    override fun doFrame(now: Long) {
        scheduled = false
        if (!running) return
        val busy = now < busyUntil || renderer.ripplesActive || input.ripples.isNotEmpty()
        val interval = 1_000_000_000L / ambientFps.coerceIn(15, 120)
        if (busy || (animated && now - lastFrame >= interval - 2_000_000)) { lastFrame = now; requestRender() }
        if (busy || animated) schedule()
    }

    fun resume() { onResume(); running = true; wake(400) }
    fun pause() { running = false; Choreographer.getInstance().removeFrameCallback(this); scheduled = false; onPause() }

    fun ripple(x: Float, y: Float, strength: Float) { input.ripples.add(floatArrayOf(x, y, strength)); wake(200) }

    fun setPhoto(b: Bitmap?) { input.photo = b; input.photoDirty = true; wake(300) }

    /** Desenfoque del fondo del sistema hecho por el compositor: no requiere leer la imagen ni permisos. */
    fun setFrosts(list: List<Frost>) {
        if (list == frosts) return
        frosts = list
        if (BLUR_REGIONS) regions(list) else (panes ?: BlurPanes(context as Activity) { release(); onBlurLost() }.also { panes = it }).set(list)
    }

    @RequiresApi(37)
    private fun regions(list: List<Frost>) = setBlurRegions(list.map<Frost, BlurRegion> {
        RoundedRectBlurRegion().apply {
            setBounds(RectF(it.l, it.t, it.r, it.b)); setCornerRadii(it.radius); setAlpha(it.alpha); setBlurRadius(it.blur)
        }
    })

    fun release() { panes?.release(); panes = null }

    companion object {
        /** Android 17 desenfoca regiones de una superficie; antes hacen falta ventanas ([BlurPanes]). */
        @get:ChecksSdkIntAtLeast(api = 37) val BLUR_REGIONS = Build.VERSION.SDK_INT >= 37
    }
}
