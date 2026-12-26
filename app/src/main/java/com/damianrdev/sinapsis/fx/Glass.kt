package com.damianrdev.sinapsis.fx

import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.core.graphics.createBitmap

/** Panel de vidrio: borde que refracta el fondo con dispersión cromática, luz de contorno según inclinación y grano anti-banding. */
private const val GLASS_AGSL = """
uniform shader uBack;
uniform float uHasBack;
uniform float2 uBackS;
uniform float2 uOrigin;
uniform float2 uSize;
uniform float uRadius;
uniform float2 uTilt;
uniform float uGloss;
uniform float uAlpha;
uniform float uEnergy;
uniform float uPhase;
layout(color) uniform half4 uTint;
layout(color) uniform half4 uE1;
layout(color) uniform half4 uE2;
layout(color) uniform half4 uE3;

float box(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}
float hash(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }

half4 main(float2 xy) {
    float2 b = uSize * 0.5;
    float2 p = xy - b;
    float r = min(uRadius, min(b.x, b.y));
    float s = box(p, b, r);
    float cover = clamp(0.5 - s, 0.0, 1.0);
    if (cover <= 0.0) return half4(0.0);
    float2 g = float2(box(p + float2(1.0, 0.0), b, r) - box(p - float2(1.0, 0.0), b, r),
                      box(p + float2(0.0, 1.0), b, r) - box(p - float2(0.0, 1.0), b, r));
    g /= max(length(g), 1e-4);
    float w = min(46.0, min(b.x, b.y) * 0.7);
    float k = 1.0 - clamp(-s / w, 0.0, 1.0);
    float k2 = k * k;
    half3 col; half a;
    if (uHasBack > 0.5) {
        float2 sp = uOrigin + xy;
        float2 rf = -g * k2 * w * 1.1;
        col.r = uBack.eval((sp + rf * 1.15) * uBackS).r;
        col.g = uBack.eval((sp + rf) * uBackS).g;
        col.b = uBack.eval((sp + rf * 0.85) * uBackS).b;
        col = mix(col, uTint.rgb, uTint.a);
        a = 1.0;
    } else {
        a = uTint.a;
        col = uTint.rgb;
    }
    float2 L = normalize(float2(-0.5 + uTilt.x * 1.6, -0.86 + uTilt.y * 1.6));
    // Contorno apenas insinuado: una luz fina del lado de la fuente, sin filete duro.
    float line = exp(-(s + 1.4) * (s + 1.4) / 2.2);
    float lit = max(dot(g, L), 0.0);
    float hi = (line * (0.06 + 0.34 * lit) + k2 * k2 * (0.07 * lit + 0.03)) * uGloss;
    half4 c = half4(col * a, a);
    c = c * (1.0 - hi) + half4(hi);
    if (uEnergy > 0.003) {
        // Gradiente que recorre el contorno: frente nítido, cola difusa.
        float an = atan(p.y / b.y, p.x / b.x) / 6.28318 + 0.5;
        float saw = fract(an - uPhase);
        float head = pow(saw, 2.2) * (1.0 - smoothstep(0.975, 1.0, saw));
        float ring = exp(s / mix(26.0, 7.0, saw)) + line * 0.7;
        half3 ec = mix(mix(uE1.rgb, uE2.rgb, smoothstep(0.1, 0.6, saw)), uE3.rgb, smoothstep(0.6, 1.0, saw));
        half en = clamp(ring * (0.12 + head) * uEnergy, 0.0, 1.0);
        c = half4(c.rgb * (1.0 - en * 0.6) + ec * en, max(c.a, en));
    }
    c.rgb += (hash(xy) - 0.5) / 255.0 * 1.5;
    return c * cover * uAlpha;
}
"""

class GlassPainter(private val energy: EnergyColors = EnergyColors()) {
    private val shader = RuntimeShader(GLASS_AGSL)
    private val paint = Paint()
    private val empty = BitmapShader(createBitmap(1, 1), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)

    fun draw(c: Canvas, w: Float, h: Float, radius: Float, tint: Int, tiltX: Float, tiltY: Float, gloss: Float, alpha: Float, backdrop: Backdrop?, originX: Float, originY: Float,
             glow: Float = 0f, phase: Float = 0f) {
        if (w <= 1f || h <= 1f || alpha <= 0f) return
        val s = shader
        val b = backdrop?.shader
        s.setInputShader("uBack", b ?: empty)
        s.setFloatUniform("uHasBack", if (b != null) 1f else 0f)
        s.setFloatUniform("uBackS", backdrop?.sx ?: 1f, backdrop?.sy ?: 1f)
        s.setFloatUniform("uOrigin", originX, originY)
        s.setFloatUniform("uSize", w, h)
        s.setFloatUniform("uRadius", radius)
        s.setFloatUniform("uTilt", tiltX, tiltY)
        s.setFloatUniform("uGloss", gloss)
        s.setFloatUniform("uAlpha", alpha)
        s.setColorUniform("uTint", tint)
        s.setFloatUniform("uEnergy", glow); s.setFloatUniform("uPhase", phase)
        s.setColorUniform("uE1", energy.a); s.setColorUniform("uE2", energy.b); s.setColorUniform("uE3", energy.c)
        paint.shader = s
        c.drawRect(0f, 0f, w, h, paint)
    }
}

/** Lente suave aplicada como RenderEffect a toda la capa de íconos: el aire se ondula mientras la energía se expande. */
private const val SHOCK_AGSL = """
uniform shader content;
uniform float2 uC;
uniform float uP;
uniform float uMax;
half4 main(float2 xy) {
    float2 d = xy - uC;
    float l = length(d) + 0.001;
    float R = uP * uMax;
    float w = 230.0 + 190.0 * uP;
    float x = (l - R) / w;
    float e = exp(-x * x) * (1.0 - uP) * smoothstep(0.0, 0.06, uP);
    float2 o = d / l * x * e * 38.0;
    half4 c = content.eval(xy - o);
    c.r = content.eval(xy - o * 1.10).r;
    c.b = content.eval(xy - o * 0.90).b;
    return c;
}
"""

class Shockwave {
    private val shader = RuntimeShader(SHOCK_AGSL)
    fun effect(x: Float, y: Float, p: Float, max: Float): RenderEffect {
        shader.setFloatUniform("uC", x, y)
        shader.setFloatUniform("uP", p)
        shader.setFloatUniform("uMax", max)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }
}
