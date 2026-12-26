package com.damianrdev.sinapsis.fx

import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import com.damianrdev.sinapsis.data.IconArt
import com.damianrdev.sinapsis.data.IconMaterial
import com.damianrdev.sinapsis.data.IconShape
import com.damianrdev.sinapsis.data.Prefs

/**
 * Shader de ícono. Todo ocurre en una pasada: silueta por SDF, capas con paralaje, luz interior,
 * desenfoque de profundidad y resplandor. Sin biseles ni cantos: el volumen lo da la luz.
 */
private const val ICON_AGSL = """
uniform shader uBg;
uniform shader uFg;
uniform shader uSoft;
uniform float uSoftLayer;
uniform shader uBack;
uniform float2 uCenter;
uniform float uR;
uniform float uLayer;
uniform float uBgLayer;
uniform float uShape;
uniform float2 uTilt;
uniform float uDepth;
uniform float uGloss;
uniform float uMat;
uniform float uThemed;
uniform float uRaw;
uniform float uShadow;
uniform float uAlpha;
uniform float uBlur;
uniform float uGlow;
uniform float uPress;
uniform float uHasBack;
uniform float4 uBackM;
uniform float2 uOrigin;
uniform float4 uEdge;     // absorción: modo, lado, distancia al borde en radios, fuerza
uniform float uHeat;
layout(color) uniform half4 uTintFg;
layout(color) uniform half4 uTintBg;
layout(color) uniform half4 uAccent;
layout(color) uniform half4 uE1;
layout(color) uniform half4 uE2;
layout(color) uniform half4 uE3;

float rr(float2 p, float r) {
    float2 q = abs(p) - (1.0 - r);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}
float sd(float2 p) {
    if (uShape < 0.5) return length(p) - 1.0;
    if (uShape < 1.5) return rr(p, 0.40);
    if (uShape < 2.5) { float2 a = p * p; a *= a; return pow(a.x + a.y, 0.25) - 1.0; }
    float a = atan(p.y, p.x);
    float l = length(p);
    if (uShape < 3.5) return (l - (0.95 + 0.05 * cos(9.0 * a))) * 0.93;
    if (uShape < 4.5) return (l - (0.90 - 0.13 * cos(4.0 * a))) * 0.88;
    if (uShape < 5.5) {
        float2 q = abs(p);
        return max(max(q.y * 0.8660254 + q.x * 0.5, q.x) - 0.92, l - 1.0);
    }
    if (uShape < 6.5) return (p.x > 0.0 && p.y > 0.0) ? rr(p, 0.28) : rr(p, 1.0);
    if (uShape < 7.5) return p.y < 0.0 ? rr(p, 1.0) : rr(p, 0.30);
    return (l - (0.93 + 0.07 * cos(8.0 * a))) * 0.90;
}
half lum(half3 c) { return dot(c, half3(0.299, 0.587, 0.114)); }
half4 fgAt(float2 p) { return uFg.eval(uLayer * (0.5 + p / 3.0)); }
half4 fgSoft(float2 p, float b) {
    if (b < 0.004) return fgAt(p);
    half4 far = uSoft.eval(uSoftLayer * (0.5 + p / 3.0));
    float k = smoothstep(0.05, 0.19, b);
    if (k >= 1.0) return far;
    float r = min(b, 0.085), q = r * 0.72;
    half4 c = fgAt(p) * 0.20;
    c += (fgAt(p + float2(r, 0.0)) + fgAt(p - float2(r, 0.0)) + fgAt(p + float2(0.0, r)) + fgAt(p - float2(0.0, r))) * 0.12;
    c += (fgAt(p + float2(q, q)) + fgAt(p - float2(q, q)) + fgAt(p + float2(q, -q)) + fgAt(p - float2(q, -q))) * 0.08;
    return mix(c, far, k);
}
half3 energy(float t) { return mix(mix(uE1.rgb, uE2.rgb, smoothstep(0.0, 0.55, t)), uE3.rgb, smoothstep(0.45, 1.0, t)); }

half4 body(float2 xy, float2 d) {
    float2 par = uTilt * uDepth;
    float soft = uBlur * 0.42;
    float reach = 0.42 + 0.35 * max(uBlur, uGlow);

    if (uRaw > 0.5) {
        half4 f = fgSoft(d + par * 0.06, uBlur * 0.30);
        half sh = fgSoft(d - float2(-par.x * 0.10, 0.06 - par.y * 0.08), 0.12).a * 0.30 * uShadow;
        half3 c = f.rgb + energy(d.x * 0.5 + 0.5) * uGlow * 0.5 * f.a;
        return half4(min(c, half3(1.0)), f.a + sh * (1.0 - f.a)) * uAlpha;
    }

    float s = sd(d);
    if (s > reach) return half4(0.0);

    // Luz que el ícono derrama a su alrededor, más una oclusión mínima para despegarlo de fotos claras.
    half3 own = uThemed > 0.5 ? uTintBg.rgb : uAccent.rgb;
    float spillD = max(sd(d - float2(0.0, 0.05) + par * 0.05), 0.0);
    float et = clamp(0.5 + 0.5 * dot(d, float2(0.7, 0.7)) + uTilt.x * 0.4, 0.0, 1.0);
    half3 en = energy(et);
    float fade = 1.0 - smoothstep(reach * 0.55, reach, s);
    float spill = exp(-spillD * 6.5) * fade;
    float occ = uShadow * 0.42 * exp(-spillD * 9.0) * fade;
    half3 lightC = own * spill * 0.10 * uGloss + en * spill * uGlow * 0.85;
    half4 outc = half4(lightC, clamp(occ + spill * uGlow * 0.40, 0.0, 1.0));
    outc *= 1.0 - uBlur * 0.6;

    float cover = soft > 0.004 ? 1.0 - smoothstep(-soft, soft * 0.9, s) : clamp(0.5 - s * uR, 0.0, 1.0);
    if (cover <= 0.0) return outc * uAlpha;

    float e = 1.5 / uR;
    float2 g = float2(sd(d + float2(e, 0.0)) - sd(d - float2(e, 0.0)), sd(d + float2(0.0, e)) - sd(d - float2(0.0, e)));
    g = g / max(length(g), 1e-4);

    half4 bg = uBg.eval(uBgLayer * (0.5 + (d - par * 0.05) / 3.0));
    half4 fg = fgSoft(d + par * 0.10, uBlur * 0.30);
    half3 base = bg.rgb + (1.0 - bg.a) * half3(1.0);
    if (uThemed > 0.5) { base = uTintBg.rgb; fg = half4(uTintFg.rgb * fg.a, fg.a); }

    // Foco de luz interior: se desplaza con la inclinación, como una fuente detrás de la superficie.
    float2 lc = float2(-0.38, -0.55) + uTilt * 1.5;
    float2 dl = d - lc;
    float inner = exp(-dot(dl, dl) * 0.85);
    float2 L = normalize(float2(-0.45 + uTilt.x * 1.6, -0.80 + uTilt.y * 1.6));
    float px = s * uR;
    float rim = exp(-(px + 1.6) * (px + 1.6) / 2.4) * (1.0 - uBlur);
    // La normal sólo tiene sentido cerca del contorno; hacia adentro se apaga para no marcar facetas.
    float skin = smoothstep(-0.42, 0.0, s);
    float facing = max(dot(g, L), 0.0) * skin * skin;

    half3 col; half a = 1.0;
    if (uMat < 0.5) {                               // Pixel
        col = fg.rgb + base * (1.0 - fg.a);
    } else if (uMat < 1.5) {                        // Neural
        half fs = fgSoft(d + par * 0.10 - float2(-par.x * 0.06, 0.045 - par.y * 0.05), 0.07).a;
        half dark = 1.0 - lum(base);
        half3 lit = mix(base, half3(1.0), 0.55) + en * 0.10;
        base = mix(base, lit, inner * (0.16 + 0.26 * dark) * uGloss);
        base = mix(base, base * (0.80 + 0.20 * own), (1.0 - inner) * 0.32 * uGloss);
        base *= 1.0 - fs * 0.13 * uDepth;
        col = fg.rgb * (1.0 + inner * 0.10 * uGloss) + base * (1.0 - fg.a);
        col += rim * (0.06 + 0.34 * facing) * uGloss;
    } else if (uMat < 2.5) {                        // Vidrio
        float k = 1.0 - clamp(-s / 0.34, 0.0, 1.0);
        half3 glass;
        if (uHasBack > 0.5) {
            float2 sp = uOrigin + xy - g * k * k * uR * 0.55;
            glass = uBack.eval(sp * uBackM.xy + uBackM.zw).rgb;
            glass = mix(glass, base, uThemed > 0.5 ? 0.16 : 0.26) + 0.05;
        } else { glass = mix(half3(1.0), base, 0.45); a = 0.34; }
        glass = mix(glass, half3(1.0), inner * 0.20 * uGloss);
        a = max(a, fg.a);
        col = fg.rgb + glass * (1.0 - fg.a);
        col += rim * (0.10 + 0.50 * facing) * uGloss + k * k * 0.07 * uGloss;
        a = max(a, half(rim * (0.2 + 0.6 * facing)));
    } else {                                        // Energía
        float an = atan(d.y, d.x) / 6.28318 + 0.5 + uTilt.x * 0.55 - uTilt.y * 0.35;
        float saw = fract(an + 0.12);
        float head = pow(saw, 2.6) * (1.0 - smoothstep(0.965, 1.0, saw));
        float ring = exp(-abs(s + 0.02) * mix(5.0, 17.0, saw));
        half3 ink = base * (uThemed > 0.5 ? 0.30 : 0.42) + own * 0.04;
        half3 ec = energy(saw);
        col = fg.rgb + ink * (1.0 - fg.a) + ec * ring * (0.16 + 1.15 * head) * (0.5 + uGloss);
        outc.rgb += ec * exp(-max(s, 0.0) * 11.0) * head * 0.55 * fade;
        outc.a = clamp(outc.a + exp(-max(s, 0.0) * 11.0) * head * 0.25 * fade, 0.0, 1.0);
    }

    // Encendido: el frente de energía lo atraviesa y lo ilumina desde adentro.
    half3 hot = mix(en, half3(1.0), 0.30 + 0.45 * inner);
    col = mix(col, hot * a, uGlow * (0.74 - 0.34 * fg.a));
    col += en * uGlow * 0.40 * facing;

    col = clamp(col, 0.0, 1.0) * (1.0 - uPress * 0.08);
    half4 face = half4(col * a, a) * cover;
    return (face + outc * (1.0 - face.a)) * uAlpha;
}
float hash(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.547); }

half4 main(float2 xy) {
    float2 d = (xy - uCenter) / uR;
    if (uEdge.x < 0.5) return body(xy, d);
    float side = uEdge.y, k = uEdge.w;
    float p = uEdge.z - d.y * side;                 // cuánto le falta a este punto para llegar al borde
    if (p < -0.02) return half4(0.0);
    float2 q = d;
    float mask = smoothstep(-0.02, 0.03, p), heat = 0.0, core = 0.0;
    if (uEdge.x < 1.5) {                            // Umbral: lo que toca el hilo se vuelve luz
        heat = exp(-p * 3.6) * k; core = exp(-p * 15.0) * k;
    } else if (uEdge.x < 2.5) {                     // Polvo: cada grano se suelta en su momento y sale hacia el borde
        const float N = 10.0;
        float2 g = d * N; g.x += sin(d.y * 4.0 + uEdge.z * 2.5) * k * 0.8;
        float ci = floor(g.x), fx = fract(g.x) - 0.5;
        float off = hash(float2(ci, 91.0)); g.y += off;   // columnas desfasadas: que no se lea una cuadrícula
        float best = 0.0, src = g.y, life = 0.0;
        for (int i = 0; i < 16; i++) {
            float j = floor(g.y) - side * (float(i) - 1.0);
            float h = hash(float2(ci, j));
            // Primero se suelta el lado que mira al borde.
            float when = clamp(0.30 * h + 0.13 * (1.0 - side * j / N), 0.0, 0.55);
            float go = smoothstep(when, when + 0.45, k), mv = go * go * N * (0.45 + 0.85 * h);
            float rad = mix(0.95, 0.40, smoothstep(0.0, 0.45, go)) * (1.0 - smoothstep(0.70, 1.0, go));
            float m = 1.0 - smoothstep(rad - 0.16, rad, length(float2(fx, g.y - (j + 0.5 + side * mv))));
            if (m > best) { best = m; src = g.y - side * mv; life = go; }
        }
        if (best <= 0.0) return half4(0.0);
        q = float2(g.x, src - off) / N; mask *= best; heat = life * 0.60;
    } else {                                        // Gota: la cara que mira al borde se estira hasta tocarlo y se funde
        float pull = exp(-p * 0.90) * k;
        q.y -= side * pull;
        q.x *= (1.0 + pull * 1.5) * mix(1.0, 0.50, exp(-p * 9.0) * k);
        heat = exp(-p * 2.4) * k * 0.9;
    }
    half4 c = body(uCenter + q * uR, q) * mask;
    half3 en = energy(clamp(0.5 + 0.5 * d.x, 0.0, 1.0));
    c.rgb = mix(c.rgb, mix(en, half3(1.0), 0.20 + 0.75 * core) * c.a, clamp(heat + core * 0.5, 0.0, 1.0) * uHeat);
    return c;
}
"""

/** Fondo desenfocado de la escena disponible para refractar. Coordenadas de pantalla → bitmap con escala y offset. */
class Backdrop {
    var shader: BitmapShader? = null
    var sx = 1f; var sy = 1f
}

class IconPainter(private val energy: EnergyColors = EnergyColors()) {
    private val shader = RuntimeShader(ICON_AGSL)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val m = Matrix()
    private val empty = BitmapShader(createBitmap(1, 1), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)

    /**
     * Dibuja el ícono centrado en (cx, cy) con radio [r], en coordenadas locales del elemento.
     * [t] aporta foco, encendido y opacidad; con [cam] también la proyección en perspectiva.
     */
    fun draw(
        c: Canvas, art: IconArt, cx: Float, cy: Float, r: Float, shape: IconShape, themed: Boolean, material: IconMaterial,
        tiltX: Float, tiltY: Float, fgTint: Int, bgTint: Int, accent: Int, backdrop: Backdrop?, originX: Float, originY: Float,
        t: Xform, press: Float = 0f, cam: Camera3D? = null, left: Float = 0f, top: Float = 0f, w: Float = 0f, h: Float = 0f,
        shadow: Float = Prefs.iconShadow
    ) {
        c.save()
        if (cam != null) {
            if (!cam.project(t, left, top, w, h, cx, cy, 0f, m)) { c.restore(); return }
            c.concat(m)
        }
        val s = shader
        s.setInputShader("uBg", art.bgShader)
        s.setInputShader("uFg", if (themed && !art.raw) art.monoShader else art.fgShader)
        s.setInputShader("uSoft", if (themed && !art.raw) art.monoSoftShader else art.fgSoftShader)
        s.setFloatUniform("uSoftLayer", art.softSize)
        val back = backdrop?.shader
        s.setInputShader("uBack", back ?: empty)
        s.setFloatUniform("uHasBack", if (back != null) 1f else 0f)
        s.setFloatUniform("uBackM", backdrop?.sx ?: 1f, backdrop?.sy ?: 1f, 0f, 0f)
        s.setFloatUniform("uCenter", cx, cy)
        s.setFloatUniform("uR", r)
        s.setFloatUniform("uLayer", art.size)
        s.setFloatUniform("uBgLayer", art.bgSize)
        s.setFloatUniform("uShape", shape.ordinal.toFloat())
        s.setFloatUniform("uTilt", tiltX, tiltY)
        s.setFloatUniform("uDepth", if (material == IconMaterial.FLAT) 0f else Prefs.iconDepth)
        s.setFloatUniform("uGloss", Prefs.iconGloss)
        s.setFloatUniform("uMat", material.ordinal.toFloat())
        s.setFloatUniform("uThemed", if (themed) 1f else 0f)
        s.setFloatUniform("uRaw", if (art.raw) 1f else 0f)
        s.setFloatUniform("uShadow", shadow)
        s.setFloatUniform("uAlpha", t.alpha.coerceIn(0f, 1f))
        s.setFloatUniform("uBlur", t.blur.coerceIn(0f, 1f))
        s.setFloatUniform("uGlow", (t.glow * Prefs.glow * 1.5f).coerceIn(0f, 1f))
        s.setFloatUniform("uPress", press)
        s.setFloatUniform("uOrigin", originX, originY)
        s.setFloatUniform("uEdge", t.edgeMode, t.edgeSide, t.edgeAt, t.edgeK); s.setFloatUniform("uHeat", (Prefs.glow * 1.6f).coerceAtMost(1f))
        s.setColorUniform("uTintFg", fgTint)
        s.setColorUniform("uTintBg", bgTint)
        s.setColorUniform("uAccent", accent)
        s.setColorUniform("uE1", energy.a); s.setColorUniform("uE2", energy.b); s.setColorUniform("uE3", energy.c)
        paint.shader = s
        val m2 = r * (1.45f + 0.35f * maxOf(t.blur, t.glow).coerceIn(0f, 1f))
        // Lo que el borde estira o suelta sale del cuadro del ícono, siempre hacia ese lado.
        val far = if (t.edgeMode > 1.5f) r * 1.3f else 0f
        c.drawRect(cx - m2, cy - m2 - (if (t.edgeSide < 0f) far else 0f), cx + m2, cy + m2 + (if (t.edgeSide > 0f) far else 0f), paint)
        c.restore()
    }
}
