package com.damianrdev.sinapsis.fx

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.damianrdev.sinapsis.data.EdgeFx
import kotlin.math.max
import kotlin.math.sqrt

/*
 * Cómo desaparecen las apps en los bordes del cajón. Nada gira: una fila que rota sobre su eje se lee como un rodillo.
 * Todo es función de la distancia entre el ícono y el borde, así que el dedo puede frenarlo o darlo vuelta donde quiera.
 *
 * [side]: −1 en el borde de arriba, +1 en el de abajo.
 */

/** Cada columna reacciona un poco antes o después que la vecina: la fila no se mueve como una pieza rígida. */
private fun stagger(col: Int) = 0.92f + 0.16f * cellHash(col, 3)
const val STAGGER_MAX = 1.08f

/** Avance 0..1 (sigue de largo pasado el borde) de un ícono que está a [dist] del borde. */
private fun EdgeFx.progress(dist: Float, zone: Float, col: Int) = if (this == EdgeFx.PIXEL) 0f else (1f - dist / (zone * stagger(col))).coerceAtLeast(0f)

/** Nodo del borde al que va a parar cada app en Sinapsis: queda entre su columna y una vecina. */
fun nodeX(x: Float, col: Int, cols: Int, cw: Float): Float {
    val h = cellHash(col, 11) - 0.5f
    val to = if (col == 0) 1f else if (col == cols - 1) -1f else if (h > 0f) 1f else -1f
    return x + to * cw * (0.28f + 0.2f * kotlin.math.abs(h))
}

/**
 * Aplica el efecto a [t] y devuelve cuánto fue absorbido (0..1). [r]: radio del ícono. [gate]: 0 mientras la lista está al
 * principio, para que la primera fila en reposo quede intacta. (x, w): posición y ancho de la pantalla.
 */
fun EdgeFx.absorb(dist: Float, r: Float, zone: Float, gate: Float, side: Float, x: Float, col: Int, w: Float, t: Xform): Float {
    val raw = progress(dist, zone, col); if (raw <= 0f) return 0f
    val k = raw.coerceAtMost(1f) * gate
    when (this) {
        EdgeFx.THRESHOLD -> { t.edge(1f, side, dist / r, smooth(0.25f, 0.75f, k)); t.glow = max(t.glow, smooth(0.40f, 1f, k) * 0.30f) }
        EdgeFx.DUST -> t.edge(2f, side, dist / r, smooth(0.02f, 1.28f, k))
        EdgeFx.LIQUID -> t.edge(3f, side, dist / r, smooth(0.12f, 0.85f, k))
        EdgeFx.FUNNEL -> {
            // Lento al principio y cada vez más rápido, como cualquier cosa que cae hacia un sumidero.
            val e = smooth(0f, 0.96f, k) * k; val s = smooth(0.22f, 1.02f, k)
            t.x += (w / 2f - x) * e; t.scale *= 1f - 0.88f * s; t.blur = max(t.blur, 0.35f * s)
            t.glow = max(t.glow, smooth(0.35f, 0.95f, k)); t.alpha *= 1f - smooth(0.86f, 1f, k)
        }
        EdgeFx.SYNAPSE -> {
            val c = smooth(0.18f, 0.66f, k)
            t.scale *= 1f - 0.88f * c; t.blur = max(t.blur, 0.45f * c); t.glow = max(t.glow, smooth(0.12f, 0.50f, k)); t.alpha *= 1f - smooth(0.50f, 0.68f, k)
        }
        EdgeFx.FOG -> { t.blur = max(t.blur, smooth(0f, 0.85f, k)); t.scale *= 1f - 0.06f * k; t.alpha *= 1f - smooth(0.30f, 0.98f, k) }
        else -> return 0f
    }
    return k
}

private const val LIGHT_AGSL = """
uniform float uW;
uniform float uLine;
uniform float uSide;
uniform float uMode;
uniform float uForce;
uniform float uDp;
uniform float uN;
uniform float uReach;
uniform float uX[8];
uniform float uR[8];
uniform float uLoad[8];
layout(color) uniform half4 uE1;
layout(color) uniform half4 uE2;
layout(color) uniform half4 uE3;
half3 energy(float t) { return mix(mix(uE1.rgb, uE2.rgb, smoothstep(0.0, 0.55, t)), uE3.rgb, smoothstep(0.45, 1.0, t)); }

half4 main(float2 xy) {
    float v = (uLine - xy.y) * uSide / uDp;           // dp hacia adentro de la lista
    float out1 = v < 0.0 ? exp(v / 3.5) : 1.0;        // del otro lado del borde la luz muere enseguida
    float ends = smoothstep(0.0, 0.16, xy.x / uW) * smoothstep(0.0, 0.16, 1.0 - xy.x / uW);
    float a = abs(v), sum = 0.0, wide = 0.0, film = 0.0;
    for (int i = 0; i < 8; i++) {
        if (float(i) >= uN) break;
        float q = (xy.x - uX[i]) / uR[i], n = exp(-q * q * 0.5), l = uLoad[i];
        wide += n * l; sum += n * n * l; film += n * n * n * l;
    }
    sum = min(sum, 1.3); wide = min(wide, 1.3);
    half3 c = energy(clamp(xy.x / uW, 0.0, 1.0));
    float hair = exp(-a / 0.75), glow = exp(-a / 9.0), far = exp(-a / 24.0) * smoothstep(uReach, uReach * 0.45, a);
    float l;
    if (uMode < 1.5) l = hair * (0.22 * ends + sum) + glow * sum * 0.55 + far * wide * 0.20;                    // Umbral
    else if (uMode < 2.5) l = hair * (0.10 * ends + sum * 0.45) + glow * wide * 0.32 + far * wide * 0.14;      // Polvo
    else if (uMode < 3.5) {                                                                                       // Gota
        float top = 1.6 + min(film, 1.2) * 9.0;
        float body = smoothstep(top + 0.9, top - 0.9, v);
        float rim = exp(-abs(v - top) / 0.9);
        l = body * mix(0.42 * ends + 0.10, 0.80, min(film, 1.0)) + rim * (0.12 * ends + film * 0.45) + far * wide * 0.16;
    } else if (uMode < 4.5) {                                                                                     // Embudo
        float2 p = float2((xy.x - uX[0]) / uDp, v); float d = length(p * float2(0.62, 1.0));
        l = uLoad[0] * (exp(-d / 5.0) * 1.1 + exp(-d / 26.0) * 0.55) + hair * exp(-abs(p.x) / 70.0) * (0.18 + uLoad[0] * 0.7);
    } else l = hair * (0.16 * ends + sum * 0.8) + glow * sum * 0.9 + far * wide * 0.18;                         // Sinapsis
    l = clamp(l * uForce * out1, 0.0, 1.0);
    c = mix(c, half3(1.0), smoothstep(0.70, 1.0, l) * 0.55);
    return half4(c * l, l);
}
"""

/** La luz del borde: se enciende donde está entrando una app y se apaga cuando no pasa nada. */
class EdgeLight(private val energy: EnergyColors) {
    private val shader = RuntimeShader(LIGHT_AGSL)
    private val paint = Paint().also { it.shader = shader }
    private val x = FloatArray(SLOTS); private val r = FloatArray(SLOTS) { 1f }; private val load = FloatArray(SLOTS)

    fun clear() { load.fill(0f); r.fill(1f) }

    /** Suma lo que aporta un ícono a [dist] del borde. Si hay dos filas en la zona manda la que más pesa. */
    fun add(fx: EdgeFx, dist: Float, rad: Float, zone: Float, gate: Float, cx: Float, col: Int, cols: Int, cw: Float, w: Float) {
        val raw = fx.progress(dist, zone, col); if (raw <= 0f) return
        val k = raw.coerceAtMost(1f) * gate; val past = -dist / rad
        val i = if (fx == EdgeFx.FUNNEL) 0 else col % SLOTS
        val l: Float; var wide = rad; var at = cx
        when (fx) {
            EdgeFx.THRESHOLD -> { val c = dist / rad; if (c <= -1f || c >= 1f) return; l = 1f; wide = rad * max(sqrt(1f - c * c), 0.12f) }
            EdgeFx.DUST -> l = smooth(0.35f, 0.85f, k) * (1f - smooth(0f, 1.2f, past))
            EdgeFx.LIQUID -> { l = smooth(0.30f, 0.80f, k) * (1f - smooth(0.2f, 1.1f, past)); wide = rad * 0.85f }
            EdgeFx.FUNNEL -> { l = smooth(0.45f, 0.95f, k) * (1f - smooth(0f, 1.3f, past)); at = w / 2f }
            EdgeFx.SYNAPSE -> { l = smooth(0.80f, 0.97f, k) * (1f - smooth(0f, 1.0f, past)); at = nodeX(cx, col, cols, cw); wide = rad * 0.45f }
            else -> return
        }
        if (l > load[i]) { load[i] = l; x[i] = at; r[i] = wide }
    }

    fun draw(c: Canvas, fx: EdgeFx, line: Float, side: Float, w: Float, dp: Float, force: Float, cols: Int) {
        val mode = when (fx) { EdgeFx.THRESHOLD -> 1f; EdgeFx.DUST -> 2f; EdgeFx.LIQUID -> 3f; EdgeFx.FUNNEL -> 4f; EdgeFx.SYNAPSE -> 5f; else -> return }
        if (force <= 0.01f) return
        val s = shader
        s.setFloatUniform("uW", w); s.setFloatUniform("uLine", line); s.setFloatUniform("uSide", side); s.setFloatUniform("uMode", mode)
        s.setFloatUniform("uForce", force.coerceAtMost(1f)); s.setFloatUniform("uDp", dp)
        s.setFloatUniform("uX", x); s.setFloatUniform("uR", r); s.setFloatUniform("uLoad", load)
        s.setColorUniform("uE1", energy.a); s.setColorUniform("uE2", energy.b); s.setColorUniform("uE3", energy.c)
        // Sin apps entrando sólo queda el hilo: una franja finita en vez de todo el resplandor.
        val reach = if (load.max() > 0.004f) 68f else 7f
        s.setFloatUniform("uN", if (fx == EdgeFx.FUNNEL) 1f else cols.toFloat()); s.setFloatUniform("uReach", reach)
        val a = line - side * reach * dp; val b = line + side * minOf(reach, 12f) * dp
        c.drawRect(0f, minOf(a, b), w, max(a, b), paint)
    }

    /** Sinapsis: el nodo tiende un hilo hasta la app, la app se vuelve un impulso y el impulso baja por el hilo. */
    fun impulse(d: DrawScope, dist: Float, zone: Float, gate: Float, side: Float, cx: Float, line: Float, col: Int, cols: Int, cw: Float, dp: Float, force: Float) = with(d) {
        val raw = EdgeFx.SYNAPSE.progress(dist, zone, col); if (raw <= 0f || raw > 1f) return@with
        val k = raw * gate
        val hue = Color(when (col % 3) { 0 -> energy.a; 1 -> energy.b; else -> energy.c })
        val nx = nodeX(cx, col, cols, cw); val y = line - side * dist
        val mx = cx + (nx - cx) * 0.12f; val my = line - side * dist * 0.30f
        fun at(u: Float) = Offset((1 - u) * (1 - u) * cx + 2 * u * (1 - u) * mx + u * u * nx, (1 - u) * (1 - u) * y + 2 * u * (1 - u) * my + u * u * line)
        val run = smooth(0.50f, 1f, k); val from = max(1f - smooth(0.04f, 0.42f, k), run); val n = 10
        var a = at(from)
        for (j in 1..n) {
            val f = from + (1f - from) * j / n; val b = at(f); val e = (0.25f + 0.75f * j / n) * force
            drawLine(hue.copy(alpha = e * 0.20f), a, b, 6 * dp); drawLine(hue.copy(alpha = e * 0.9f), a, b, 1.5f * dp); a = b
        }
        val on = smooth(0.46f, 0.62f, k) * force
        if (on > 0.01f) at(run).let { p ->
            // Un núcleo casi blanco que se pierde en su color, sin contornos.
            val halo = 17 * dp
            drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = on), 0.14f to Color.White.copy(alpha = on * 0.92f), 0.27f to hue.copy(alpha = on * 0.85f), 0.50f to hue.copy(alpha = on * 0.28f), 1f to hue.copy(alpha = 0f), center = p, radius = halo), halo, p)
        }
    }

    private companion object { const val SLOTS = 8 }
}
