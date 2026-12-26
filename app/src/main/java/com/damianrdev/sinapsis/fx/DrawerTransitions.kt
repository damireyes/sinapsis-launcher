package com.damianrdev.sinapsis.fx

import com.damianrdev.sinapsis.data.DrawerFx
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Aperturas y cierres del cajón. Todo es función del avance p (0 cerrado, 1 abierto), así el dedo puede
 * frenarlo o darlo vuelta en cualquier punto. En p=0 y p=1 los efectos son idénticos entre sí:
 * por eso se puede abrir con uno y cerrar con otro sin que se note el cambio.
 */

/** La hoja de vidrio en coordenadas de pantalla. */
class Pane { var l = 0f; var t = 0f; var r = 0f; var b = 0f; var radius = 0f; var alpha = 1f }

/** Los que mueven la hoja entera; el resto la revela en su lugar. */
val DrawerFx.slides get() = this == DrawerFx.PIXEL || this == DrawerFx.TIDE

/** Por debajo de este avance ya no se ve nada: la hoja se corre y deja pasar los toques al inicio. */
val DrawerFx.gone get() = when (this) { DrawerFx.PIXEL, DrawerFx.TIDE -> 0.001f; DrawerFx.BLOOM -> 0.02f; else -> 0.05f }

/** Cuánto baja el contenido. Los que revelan en el lugar ceden apenas, para que el dedo sienta que tira de algo. */
fun DrawerFx.shift(p: Float, sheetH: Float) = (1f - p) * sheetH * if (slides) 1f else if (this == DrawerFx.FOCUS) 0f else 0.05f

/** Opacidad de lo que no son íconos: buscador, títulos, barra de letras. */
fun DrawerFx.content(p: Float) = if (slides) 1f else smooth(0.48f, 0.90f, p)

fun DrawerFx.pane(p: Float, ox: Float, oy: Float, w: Float, h: Float, top: Float, dp: Float, o: Pane): Pane {
    val s = shift(p, h - top)
    o.l = 0f; o.t = top + s; o.r = w; o.b = h + 80 * dp + s; o.radius = 28 * dp; o.alpha = 1f
    when (this) {
        DrawerFx.PIXEL, DrawerFx.TIDE -> Unit
        DrawerFx.BLOOM -> {
            // Nace del dedo como una gota y se estira hasta los bordes; la curva va adelante de los íconos.
            val c = p.coerceIn(0f, 1f); val e = 1f - (1f - c) * (1f - c) * (1f - c); val r0 = 30 * dp
            o.l = mix(ox - r0, 0f, e); o.r = mix(ox + r0, w, e); o.t = mix(oy - r0, o.t, e); o.b = mix(oy + r0, o.b, e)
            o.radius = mix(min(o.r - o.l, o.b - o.t) / 2f, 28 * dp, smooth(0.30f, 1f, e)); o.alpha = smooth(0.02f, 0.16f, p)
        }
        else -> o.alpha = smooth(0.05f, 0.62f, p)
    }
    return o
}

/** Celdas entre el ícono y el dedo: la distancia que recorre el impulso de Sinapsis. */
fun cells(d: Float, size: Float) = (d / size).roundToInt()
fun cellHash(c: Int, r: Int): Float { val v = sin(c * 12.9898f + r * 78.233f) * 43758.547f; return v - floor(v) }
/** Avance en el que se enciende la celda (c,r): siempre después que la vecina que la conecta con el dedo. */
fun fireAt(c: Int, r: Int) = 0.10f + min(abs(c) + abs(r), 9) * 0.054f + cellHash(c, r) * 0.035f

/** Coloca un ícono cuyo centro en reposo es (x,y). (ox,oy): dónde empezó el gesto. (cw,ch): tamaño de la celda. */
fun DrawerFx.apply(p: Float, x: Float, y: Float, ox: Float, oy: Float, w: Float, h: Float, cw: Float, ch: Float, dp: Float, t: Xform) {
    if (p >= 1f) return
    when (this) {
        DrawerFx.PIXEL -> t.alpha *= smooth(0.20f, 0.70f, p)

        DrawerFx.BLOOM -> {
            // Brotan del dedo hacia afuera, primero los más cercanos.
            val r = (hypot(x - ox, y - oy) / h).coerceAtMost(1f)
            val q = smooth(0f, 1f, (p - 0.14f - r * 0.40f) / 0.42f); if (q >= 1f) return
            val k = 1f - q
            t.x += (ox - x) * k * 0.46f; t.y += (oy - y) * k * 0.46f; t.scale *= 1f - 0.55f * k
            t.z -= k * h * 0.06f; t.blur = k; t.alpha *= smooth(0f, 0.65f, q); t.glow = q * k * 3.2f
        }

        DrawerFx.FOCUS -> {
            // Un aro de luz se cierra sobre el centro; lo que atraviesa pasa de estar encima del ojo, difuso, a nítido en su lugar.
            val r = (hypot(x - w / 2f, y - h / 2f) / h).coerceAtMost(0.62f)
            val pass = focusRing(r)
            val q = smooth(0f, 1f, (p - pass + 0.14f) / 0.40f); if (q >= 1f) return
            val k = 1f - q
            t.z += k * h * NEAR
            // Las filas de arriba no se abren hacia el buscador: se agrandan en su lugar.
            if (y < h / 2f) t.y += (h / 2f - y) * k * NEAR / 1.15f
             t.blur = k; t.alpha *= smooth(0.10f, 0.85f, q)
            t.glow = gaussian(p - pass - 0.05f, 0.11f) * 0.9f
        }

        DrawerFx.SYNAPSE -> {
            val at = fireAt(cells(x - ox, cw), cells(y - oy, ch))
            val q = ((p - at) / 0.27f).coerceIn(0f, 1f); if (q >= 1f) return
            // Destello corto y después se asienta: enciende, no aparece.
            val k = 1f - smooth(0f, 0.75f, q)
            t.scale *= 1f - 0.45f * k; t.z -= k * h * 0.03f; t.blur = k; t.alpha *= smooth(0f, 0.35f, q)
            t.glow = smooth(0f, 0.22f, q) * (1f - smooth(0.30f, 1f, q)) * 1.1f
        }

        DrawerFx.STREAM -> {
            // Suben llevados por una corriente: cada uno serpentea en su propia fase y llega frenando.
            val col = x / w
            val a = ((p - 0.06f - (y / h) * 0.24f - cellHash((x / cw).toInt(), 7) * 0.09f) / 0.54f).coerceIn(0f, 1f); if (a >= 1f) return
            val k = (1f - a) * (1f - a) * (1f - a)
            t.y += k * h * 0.46f; t.x += sin(k * 4.4f + col * 2.4f) * sin(k * PI.toFloat() * 0.5f) * cw * 0.62f
            t.rz += sin(k * 4.4f + col * 2.4f + 1.2f) * k * 0.16f; t.z -= k * h * 0.10f
            t.blur = smooth(0f, 0.75f, k); t.alpha *= 1f - smooth(0.28f, 0.80f, k); t.glow = k * (1f - k) * 2.6f
        }

        else -> {
            // Marea: cada fila se condensa un poco después que la anterior, con un pulso de luz.
            val q = smooth(0f, 1f, (p - 0.22f - (y / h) * 0.36f) / 0.40f); if (q >= 1f) return
            val k = 1f - q
            t.blur = k; t.z -= k * h * 0.12f; t.y += k * 26 * dp; t.alpha *= smooth(0f, 0.7f, q)
            t.glow = smooth(0.05f, 0.45f, q) * (1f - smooth(0.45f, 1f, q)) * 0.75f
        }
    }
}

/** Avance en el que el aro de Foco termina de cerrarse, y qué tan cerca del ojo arrancan los íconos (en altos de pantalla). */
private const val RING = 0.54f
private const val NEAR = 0.30f
private fun gaussian(x: Float, w: Float) = exp(-(x / w) * (x / w))
/** Avance en el que el aro de Foco pasa por el radio r (en altos de pantalla). Inversa de [focusReach]. */
private fun focusRing(r: Float) = (1f - r / 0.80f) * RING
/** Tamaño del aro (0..1 de 0,8 altos de pantalla) para el avance p. */
fun focusReach(p: Float) = (1f - p / RING).coerceIn(0f, 1f)
