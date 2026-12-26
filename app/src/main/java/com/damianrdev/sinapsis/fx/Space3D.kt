package com.damianrdev.sinapsis.fx

import android.graphics.Matrix
import kotlin.math.cos
import kotlin.math.sin

/** Transformación de un elemento en el espacio de la escena. Píxeles; z positivo viene hacia el usuario; ángulos en radianes. */
class Xform {
    var x = 0f; var y = 0f; var z = 0f
    var rx = 0f; var ry = 0f; var rz = 0f
    var scale = 1f; var alpha = 1f
    /** Desenfoque de profundidad 0..1: 0 en foco, 1 completamente difuso. */
    var blur = 0f
    /** Encendido 0..1: cuánto lo está atravesando un frente de energía. */
    var glow = 0f

    /** Absorción en un borde (ver EdgeAbsorb): modo del shader, lado, distancia al borde en radios y fuerza. */
    var edgeMode = 0f; var edgeSide = 0f; var edgeAt = 0f; var edgeK = 0f
    fun edge(mode: Float, side: Float, at: Float, k: Float) { edgeMode = mode; edgeSide = side; edgeAt = at; edgeK = k }

    fun reset(): Xform { edgeMode = 0f; x = 0f; y = 0f; z = 0f; rx = 0f; ry = 0f; rz = 0f; scale = 1f; alpha = 1f; blur = 0f; glow = 0f; return this }
    val isFlat get() = rx == 0f && ry == 0f && rz == 0f && z == 0f && x == 0f && y == 0f && scale == 1f
}

/**
 * Una sola cámara para toda la escena: así todos los elementos comparten punto de fuga,
 * a diferencia de rotationX/rotationY por vista, donde cada una tiene su propia perspectiva.
 */
class Camera3D {
    var cx = 0f; var cy = 0f; var dist = 1f
    private val v = FloatArray(9)

    fun set(w: Float, h: Float, focal: Float = 1.15f) { cx = w / 2f; cy = h / 2f; dist = h * focal }

    /**
     * Homografía que lleva las coordenadas locales del elemento (origen arriba-izquierda, tamaño w×h, ubicado en left/top)
     * a su proyección, expresada también en coordenadas locales para concatenarla directo al canvas.
     * [depth] desplaza el plano a lo largo de su normal (se usa para el canto de los íconos).
     * Devuelve false si el elemento queda detrás de la cámara o de espaldas.
     */
    fun project(t: Xform, left: Float, top: Float, w: Float, h: Float, pivotX: Float, pivotY: Float, depth: Float, out: Matrix, cull: Boolean = true): Boolean {
        val sx = sin(t.rx); val cx1 = cos(t.rx)
        val sy = sin(t.ry); val cy1 = cos(t.ry)
        val sz = sin(t.rz); val cz = cos(t.rz)
        val s = t.scale
        // Ry * Rx * Rz aplicado a los ejes.
        val ax0 = cz; val ay0 = sz * cx1; val az0 = sz * sx
        val bx0 = -sz; val by0 = cz * cx1; val bz0 = cz * sx
        val nx0 = 0f; val ny0 = -sx; val nz0 = cx1
        val ax = (ax0 * cy1 + az0 * sy) * s; val ay = ay0 * s; val az = (-ax0 * sy + az0 * cy1) * s
        val bx = (bx0 * cy1 + bz0 * sy) * s; val by = by0 * s; val bz = (-bx0 * sy + bz0 * cy1) * s
        val nx = (nx0 * cy1 + nz0 * sy) * s; val ny = ny0 * s; val nz = (-nx0 * sy + nz0 * cy1) * s
        val px = left + pivotX + t.x + nx * depth
        val py = top + pivotY + t.y + ny * depth
        val pz = t.z + nz * depth
        val wz = dist - pz
        if (wz < dist * 0.08f) return false
        if (cull) {
            // Vector de la cámara al elemento contra su normal: si apuntan igual, se ve el dorso.
            val f = (px - cx) * nx + (py - cy) * ny - wz * nz
            if (f >= 0f) return false
        }
        val h02 = dist * (px - cx) + cx * wz
        val h12 = dist * (py - cy) + cy * wz
        val h00 = dist * ax - cx * az; val h01 = dist * bx - cx * bz
        val h10 = dist * ay - cy * az; val h11 = dist * by - cy * bz
        // T(-left,-top) * H * T(-pivot)
        val m00 = h00 + left * az; val m01 = h01 + left * bz; val m02 = h02 - left * wz
        val m10 = h10 + top * az; val m11 = h11 + top * bz; val m12 = h12 - top * wz
        v[0] = m00; v[1] = m01; v[2] = m02 - m00 * pivotX - m01 * pivotY
        v[3] = m10; v[4] = m11; v[5] = m12 - m10 * pivotX - m11 * pivotY
        v[6] = -az; v[7] = -bz; v[8] = wz + az * pivotX + bz * pivotY
        val k = 1f / v[8]
        if (k.isFinite() && k > 0f) for (i in 0..8) v[i] *= k
        out.setValues(v)
        return true
    }
}
