package com.damianrdev.sinapsis.fx

import com.damianrdev.sinapsis.data.PageFx
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/*
 * Lenguaje de movimiento: la profundidad se cuenta con foco, luz y flujo, nunca girando planos rígidos.
 * Las rotaciones quedan por debajo de unos pocos grados; lo que se aleja se desenfoca y se disuelve en luz.
 */

fun smooth(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}
fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun gauss(x: Float, w: Float) = exp(-(x / w) * (x / w))

/** Borde orgánico del frente: la misma curva se usa en el shader de luz para que coincidan. */
fun frontWarp(v: Float) = 0.045f * sin(v * 5.1f + 0.6f) + 0.022f * sin(v * 11.3f + 2.1f)

/** Posición horizontal (0..1, algo excedida para entrar y salir de cuadro) del frente según el avance 0..1 hacia la página siguiente. */
fun frontX(progress: Float) = 1.22f - progress * 1.44f

/**
 * Coloca un elemento cuyo centro está en (px,py) respecto del centro de la página.
 * [off] = página del elemento − posición del scroll: 0 centrada, +1 a la derecha, −1 a la izquierda.
 */
fun PageFx.apply(off: Float, px: Float, py: Float, w: Float, h: Float, t: Xform) {
    if (off == 0f) return
    val a = abs(off)
    if (a >= 1f) { t.alpha = 0f; return }
    val pulse = sin(a * PI.toFloat())
    val u = px / w + 0.5f; val v = py / h + 0.5f
    when (this) {
        PageFx.PIXEL -> t.x += off * w

        PageFx.FLOW -> {
            // La página que sale tiene off<0 (avance = −off); la que entra, off>0 (avance = 1−off).
            val front = frontX(if (off < 0f) -off else 1f - off) + frontWarp(v)
            val passed = u - front                       // >0: el frente ya pasó por acá
            val k = if (off < 0f) smooth(-0.10f, 0.13f, passed) else 1f - smooth(-0.02f, 0.26f, passed)
            t.x += off * w * 0.14f + if (off < 0f) -k * w * 0.05f else k * w * 0.07f
            t.z += if (off < 0f) k * h * 0.045f else -k * h * 0.09f
            t.blur = k
            t.alpha *= 1f - smooth(0.25f, 1f, k)
            t.glow = gauss(passed - if (off < 0f) -0.02f else 0.07f, 0.13f)
        }

        PageFx.DEPTH -> if (off < 0f) {
            t.z += a * h * 0.26f; t.blur = smooth(0f, 0.7f, a); t.alpha *= 1f - smooth(0.12f, 0.72f, a)
        } else {
            t.z -= a * h * 0.42f; t.blur = smooth(0.05f, 0.9f, a); t.alpha *= 1f - smooth(0.35f, 0.95f, a)
            t.glow = gauss(a - 0.35f, 0.2f) * 0.5f
        }

        PageFx.BLOOM -> {
            // Anticipación (se contrae) y liberación (florece desde el centro, primero lo más cercano).
            val r = hypot(px, py) / h
            val k = if (off < 0f) smooth(0f, 0.62f, a) else 1f - smooth(0f, 1f, ((1f - a) - 0.36f - r * 0.35f) / 0.34f)
            val s = if (off < 0f) 1f - 0.72f * k * k else 1f - 0.80f * k
            t.x += px * (s - 1f); t.y += py * (s - 1f)
            t.z -= k * h * 0.12f; t.blur = k; t.alpha *= 1f - smooth(0.45f, 1f, k)
            t.glow = k * (1f - k) * 3.2f
        }

        PageFx.WAVE -> {
            val lag = if (off > 0) u else 1f - u
            val o = sign(off) * smooth(lag * 0.20f, 0.80f + lag * 0.20f, a) // más desfase y las columnas se pisan
            val c = sin(abs(o) * PI.toFloat())
            t.x += o * w; t.z -= c * h * 0.10f; t.y += c * h * 0.018f * sin(u * 6f)
            t.blur = c * 0.42f; t.glow = c * 0.30f
        }

        PageFx.DRIFT -> {
            val depth = 0.5f + 0.5f * sin(v * 9.7f + 1.3f)
            t.x += off * w * mix(0.62f, 1.30f, depth); t.z += (depth - 0.6f) * pulse * h * 0.10f
            t.blur = smooth(0.1f, 0.9f, a) * mix(0.75f, 0.35f, depth); t.alpha *= 1f - smooth(0.45f, 1f, a)
        }
    }
}

/** Al volver, el inicio ya está entero: sólo termina de acercarse y afinar el foco. Nunca esconde nada. */
fun arrive(p: Float, h: Float, t: Xform) {
    val k = (1f - p / 0.70f).coerceAtLeast(0f).pow(3); if (k <= 0f) return
    t.z -= k * h * 0.075f; t.blur = maxOf(t.blur, k * 0.25f)
}

/** Al abrir una app el resto de la escena pierde foco y cede espacio, sin girar. */
fun depart(p: Float, dx: Float, dy: Float, w: Float, h: Float, t: Xform) {
    if (p <= 0f) return
    val d = hypot(dx, dy)
    val near = d < w * 0.05f
    val e = 1f - (1f - p).pow(2)
    if (near) { t.scale *= 1f + 0.35f * e; t.blur = maxOf(t.blur, e * 0.6f); t.glow = maxOf(t.glow, sin(p * PI.toFloat())); t.alpha *= 1f - smooth(0.35f, 0.9f, p); return }
    val push = e * w * 0.10f * exp(-d / (w * 0.8f))
    t.x += dx / d * push; t.y += dy / d * push
    t.z -= e * h * 0.13f
    t.blur = maxOf(t.blur, e)
    t.alpha *= 1f - smooth(0.15f, 0.95f, p)
    t.glow = maxOf(t.glow, gauss(d / h - p * 0.9f, 0.10f) * (1f - p))
}
