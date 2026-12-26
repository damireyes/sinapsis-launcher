package com.damianrdev.sinapsis.gl

/** GLSL del motor de escena. Los fragment son ES 3.0; las partículas usan compute (ES 3.1). */
object Shaders {
    const val QUAD_VS = """#version 300 es
out vec2 vUv;
void main() {
    vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    vUv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}"""

    private const val HEAD = """#version 300 es
precision highp float;
in vec2 vUv;
out vec4 o;
uniform vec2 uRes;      // tamaño lógico de la escena en px
uniform float uTime;
uniform vec2 uTilt;
uniform float uPage;
uniform float uDim;
uniform float uZoom;
uniform float uLight;     // 1 = base clara
uniform vec3 uC0; uniform vec3 uC1; uniform vec3 uC2; uniform vec3 uC3;
uniform vec4 uRip[6];   // x, y, edad (s), fuerza
float hash(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}
float fbm(vec2 p) { float s = 0.0, a = 0.5; for (int i = 0; i < 4; i++) { s += a * noise(p); p = mat2(1.6, 1.2, -1.2, 1.6) * p; a *= 0.5; } return s; }
vec3 energy(float t) { t = clamp(t, 0.0, 1.0); return mix(mix(uC1, uC2, smoothstep(0.0, 0.55, t)), uC3, smoothstep(0.45, 1.0, t)); }
// Las ondas arrancan rápido y se frenan, como algo que se libera.
float reach(float t) { return uRes.y * 0.55 * (1.0 - exp(-t * 2.4)); }
vec2 ripples(vec2 p) {
    vec2 r = vec2(0.0);
    for (int i = 0; i < 6; i++) {
        if (uRip[i].w <= 0.0) continue;
        vec2 d = p - uRip[i].xy; float l = length(d) + 0.001, t = uRip[i].z;
        float x = (l - reach(t)) / (210.0 + t * 260.0);
        r -= d / l * exp(-x * x) * x * exp(-t * 2.6) * uRip[i].w * 40.0;
    }
    return r;
}
"""

    /** Fondo del sistema: la superficie es transparente y sólo aplica el oscurecimiento elegido. */
    const val CLEAR_FS = HEAD + """
void main() { o = vec4(0.0, 0.0, 0.0, uDim); }"""

    /**
     * La energía: luz que cuenta lo que está pasando. Todas las formas comparten la misma regla:
     * frente nítido, cola difusa, y tono que corre a lo largo de la cola.
     */
    const val ENERGY_FS = HEAD + """
uniform float uGlow;
uniform vec2 uFront;   // x (0..1), fuerza: cambio de página
uniform float uFocus;  // altura del dedo (0..1): ahí se concentra
uniform vec2 uSheet;   // y px, fuerza: borde del cajón
uniform vec4 uBloom;   // x, y, avance, fuerza: apertura de una app
uniform vec3 uBloomC;
uniform float uBloomD; // 1: la estela queda adentro del aro (se expande); -1: afuera (se cierra)
uniform vec4 uPane;    // l, t, r, b: contorno del cajón que brota
uniform vec2 uPaneK;   // radio px, fuerza
uniform vec2 uStream;  // avance, fuerza: hilos que suben
uniform float uCore;   // núcleo de la transición Brote
float warp(float v) { return 0.045 * sin(v * 5.1 + 0.6) + 0.022 * sin(v * 11.3 + 2.1); }
float front(float d, float w, float tail) { return smoothstep(-w, w, d) * exp(-max(d, 0.0) / tail); }
void main() {
    vec2 p = vec2(vUv.x, 1.0 - vUv.y) * uRes, u = p / uRes;
    vec3 c = vec3(0.0); float a = 0.0, k;
    if (uFront.y > 0.0) {
        float d = u.x - uFront.x - warp(u.y);
        float v = (u.y - uFocus) / 0.34;
        k = (front(d, 0.020, 0.26) * 0.62 + front(d, 0.009, 0.050) * 0.95) * (0.30 + 0.70 * exp(-v * v)) * uFront.y;
        c += energy(1.0 - max(d, 0.0) * 4.2 - abs(v) * 0.42) * k; a += k;
    }
    if (uSheet.y > 0.0) {
        float d = max(uSheet.x - p.y, 0.0) / uRes.y;
        k = (exp(-d / 0.060) * 0.50 + exp(-d / 0.011) * 0.60) * uSheet.y * (0.25 + 0.75 * sin(3.14159 * u.x)) * step(p.y, uSheet.x + 90.0);
        c += energy(1.0 - d * 9.0 - abs(u.x - 0.5) * 0.8) * k; a += k;
    }
    if (uBloom.w > 0.0) {
        vec2 q = p - uBloom.xy; float l = length(q) / uRes.y, an = atan(q.y, q.x);
        float R = uBloom.z * 0.80 * (1.0 + 0.045 * sin(an * 2.0 + 1.0) + 0.030 * sin(an * 3.0 + 2.4));
        k = front((R - l) * uBloomD, 0.010 + 0.035 * uBloom.z, 0.060 + 0.070 * uBloom.z) * 1.05 * uBloom.w + exp(-l * l / 0.0035) * 0.55 * uBloom.w * (1.0 - uBloom.z);
        c += mix(uBloomC, energy(0.5 + 0.5 * sin(an + 0.7)), smoothstep(0.03, 0.26, l) * 0.80) * k; a += k;
    }
    if (uPaneK.y > 0.0) {
        vec2 q = p - 0.5 * (uPane.xy + uPane.zw), b = abs(q) - 0.5 * (uPane.zw - uPane.xy) + uPaneK.x;
        float d = (length(max(b, 0.0)) + min(max(b.x, b.y), 0.0) - uPaneK.x) / uRes.y, an = atan(q.y, q.x);
        // Más intensa hacia arriba, que es hacia donde crece.
        float lead = 0.40 + 0.60 * smoothstep(0.6, -1.0, sin(an + 0.35 * sin(uTime * 1.3)));
        k = (exp(-max(d, 0.0) / 0.050) * 0.55 + exp(-abs(d) / 0.009) * 0.75) * exp(min(d, 0.0) / 0.045) * lead * uPaneK.y;
        c += energy(0.5 + 0.5 * sin(an * 1.0 + 0.7) + d * 2.0) * k; a += k;
    }
    if (uStream.y > 0.0) {
        for (int i = 0; i < 5; i++) {
            float f = float(i);
            float x = 0.12 + 0.19 * f + 0.075 * sin(u.y * (3.2 + 0.6 * f) + f * 1.9 + uTime * 0.7) + 0.028 * sin(u.y * 8.5 - f * 2.3 - uTime);
            float d = abs(u.x - x), s = u.y - (1.08 - uStream.x * 1.75 + 0.16 * fract(f * 0.618));
            k = (exp(-d / 0.006) * 0.95 + exp(-d / 0.050) * 0.42) * front(s, 0.012, 0.42) * uStream.y;
            c += energy(0.95 - max(s, 0.0) * 1.3 - 0.12 * f) * k; a += k;
        }
    }
    if (uCore > 0.0) {
        vec2 q = (p - uRes * 0.5) / uRes.x; float l = length(q), an = atan(q.y, q.x);
        float s = l - (0.15 + 0.10 * uCore + 0.018 * sin(an * 3.0 + uTime * 2.0) + 0.012 * sin(an * 5.0 - uTime * 1.6));
        float lead = 0.5 + 0.5 * cos(an - uTime * 1.4) * smoothstep(0.0, 0.14, l), w = mix(0.11, 0.016, lead);
        k = (smoothstep(w, -w, s) * exp(min(s, 0.0) * 7.0) * (0.35 + 0.65 * lead) + exp(-max(s, 0.0) * 6.5) * 0.34) * uCore;
        c += energy(lead) * k; a += k;
    }
    for (int i = 0; i < 6; i++) {
        if (uRip[i].w <= 0.0) continue;
        vec2 q = p - uRip[i].xy; float l = length(q), t = uRip[i].z, an = atan(q.y, q.x);
        float d = (reach(t) - l) / uRes.y;
        k = (front(d, 0.014 + 0.05 * t, 0.045 + 0.10 * t) * 0.34 * exp(-t * 3.1) + exp(-l * l / 16000.0) * 0.55 * exp(-t * 8.0)) * uRip[i].w;
        c += energy(0.5 + 0.5 * sin(an + 0.6 + t)) * k; a += k;
    }
    // Suma con hombro: nunca se quema, y donde es más densa vira al blanco.
    // Las colas tenues corren hacia el azul: un rosa apagado sobre negro se lee como marrón, no como luz.
    float g = a * uGlow * 1.7, m = 1.0 - exp(-g);
    vec3 e = a > 0.0001 ? c / a : vec3(0.0);
    e = mix(mix(uC1, uC2, 0.25), e, smoothstep(0.05, 0.55, m));
    c = mix(e, vec3(1.0), 0.55 * m * m * m) * m;
    float n = (hash(p + fract(uTime)) - 0.5) / 255.0 * smoothstep(0.0, 0.02, m);
    o = vec4(max(c + n, 0.0), clamp(m * 0.66 + n, 0.0, 1.0));
}"""

    /** Foto con paralaje por profundidad estimada (contraste local + posición) y refracción de las ondas. */
    const val PHOTO_FS = HEAD + """
uniform sampler2D uTex;
uniform vec2 uCover;    // escala uv para cubrir la pantalla
uniform float uDepth;
vec2 map(vec2 p, vec2 par) {
    vec2 uv = (p / uRes - 0.5) / (1.10 + uZoom) + par;
    uv.x += (uPage - 0.5) * 0.045;
    return uv * uCover + 0.5;
}
float depthAt(vec2 uv) {
    // Sin red neuronal: lo nítido y lo bajo en el cuadro suele estar más cerca.
    vec3 a = textureLod(uTex, uv, 3.0).rgb, b = textureLod(uTex, uv, 6.5).rgb;
    float c = length(a - b);
    return clamp(uv.y * 0.75 + c * 1.1, 0.0, 1.0);
}
void main() {
    vec2 p = vec2(vUv.x, 1.0 - vUv.y) * uRes;
    vec2 r = ripples(p);
    p += r;
    vec2 t = vec2(uTilt.x, uTilt.y) * 0.030 * uDepth;
    float z = depthAt(map(p, vec2(0.0)));
    vec2 uv = map(p, t * (z - 0.35));
    vec2 ca = r / uRes * 0.08;
    vec3 c = vec3(texture(uTex, uv + ca).r, texture(uTex, uv).g, texture(uTex, uv - ca).b);
    o = vec4(c * (1.0 - uDim), 1.0);
}"""

    /** Formas orgánicas que parten del círculo: un lado del contorno es casi opaco y el resto se disuelve. */
    const val AURA_FS = HEAD + """
void main() {
    vec2 p = vec2(vUv.x, 1.0 - vUv.y) * uRes; p += ripples(p) * 1.6;
    vec2 u = (p - uRes * 0.5) / uRes.x;
    float t = uTime * 0.11, dens = 0.0; vec3 sum = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        float f = float(i), z = 0.4 + f * 0.35;
        vec2 c = vec2(sin(t * (0.61 + 0.13 * f) + f * 2.4) * 0.40, cos(t * (0.47 + 0.09 * f) + f * 1.9) * 0.78);
        vec2 d = u - c + uTilt * 0.055 * z + vec2((uPage - 0.5) * 0.24 * z, 0.0);
        float l = length(d) + 1e-4, an = atan(d.y, d.x);
        float R = 0.36 + 0.09 * sin(f * 3.1 + 0.5) + 0.050 * sin(an * 2.0 + t * 3.1 + f) + 0.026 * sin(an * 3.0 - t * 2.3 + f * 2.0);
        float s = l - R, h = t * 1.5 + f * 1.9;
        float lead = 0.5 + 0.5 * dot(d / l, vec2(cos(h), sin(h))) * smoothstep(0.0, 0.20, l); lead *= lead;
        float w = mix(0.30, 0.020, lead);
        float k = smoothstep(w, -w, s) * exp(min(s, 0.0) * mix(1.4, 4.6, lead)) * mix(0.16, 1.0, lead) + exp(-max(s, 0.0) * 6.0) * 0.20 * lead;
        sum += energy(0.12 + lead * 0.75 + 0.22 * sin(an + f * 1.3) * smoothstep(0.0, 0.25, l)) * k; dens += k;
    }
    float m = 1.0 - exp(-dens * 1.25);
    vec3 e = sum / max(dens, 1e-3);
    vec3 dark = uC0 + e * m * 0.92 + vec3(m * m * m * 0.10);
    vec3 lite = mix(uC0, mix(e, vec3(1.0), 0.30), m * 0.86);
    vec3 col = mix(dark, lite, uLight) + (hash(p + fract(uTime)) - 0.5) / 130.0;
    o = vec4(clamp(col, 0.0, 1.0) * (1.0 - uDim), 1.0);
}"""

    /** Un campo suave plegado sobre sí mismo; cada pliegue es un gradiente con frente nítido y cola difusa. */
    const val RIBBONS_FS = HEAD + """
void main() {
    vec2 p = vec2(vUv.x, 1.0 - vUv.y) * uRes; p += ripples(p) * 1.6;
    vec2 u = (p - uRes * 0.5) / uRes.x + uTilt * 0.05 + vec2((uPage - 0.5) * 0.28, 0.0);
    float t = uTime * 0.09;
    vec2 q = u * 1.05;
    q += 0.34 * sin(q.yx * 2.1 + t + vec2(0.0, 1.7));
    q += 0.20 * sin(q.yx * 3.4 - t * 1.4 + vec2(2.1, 0.4));
    float h = (q.x * 0.80 + q.y * 0.62) * 0.95 - t * 0.55;
    float saw = fract(h), aa = max(fwidth(h), 0.004) * 1.5;
    float k = pow(saw, 2.1) * (1.0 - smoothstep(1.0 - aa - 0.012, 1.0, saw));
    float veil = 0.5 + 0.5 * sin(q.x * 1.9 - q.y * 1.3 + t * 2.0);
    k = k * (0.30 + 0.70 * veil) + 0.06 * veil;
    vec3 e = energy(saw * 0.72 + 0.38 * (veil - 0.35));
    float m = 1.0 - exp(-k * 1.9);
    vec3 dark = uC0 + e * m * 0.98 + vec3(m * m * m * 0.12);
    vec3 lite = mix(uC0, mix(e, vec3(1.0), 0.28), m * 0.92);
    vec3 col = mix(dark, lite, uLight) + (hash(p + fract(uTime)) - 0.5) / 130.0;
    o = vec4(clamp(col, 0.0, 1.0) * (1.0 - uDim), 1.0);
}"""

    const val COPY_FS = """#version 300 es
precision highp float;
in vec2 vUv; out vec4 o;
uniform sampler2D uTex; uniform float uAlpha; uniform float uFlip;
void main() { o = texture(uTex, vec2(vUv.x, mix(vUv.y, 1.0 - vUv.y, uFlip))) * uAlpha; }"""

    // Dual Kawase: bajar y subir resolución da un desenfoque amplio con muy pocas lecturas por píxel.
    const val DOWN_FS = """#version 300 es
precision highp float;
in vec2 vUv; out vec4 o; uniform sampler2D uTex; uniform vec2 uHalf;
void main() {
    vec4 s = texture(uTex, vUv) * 4.0;
    s += texture(uTex, vUv - uHalf) + texture(uTex, vUv + uHalf);
    s += texture(uTex, vUv + vec2(uHalf.x, -uHalf.y)) + texture(uTex, vUv - vec2(uHalf.x, -uHalf.y));
    o = s / 8.0;
}"""
    const val UP_FS = """#version 300 es
precision highp float;
in vec2 vUv; out vec4 o; uniform sampler2D uTex; uniform vec2 uHalf;
void main() {
    vec4 s = texture(uTex, vUv + vec2(-uHalf.x * 2.0, 0.0)) + texture(uTex, vUv + vec2(uHalf.x * 2.0, 0.0));
    s += texture(uTex, vUv + vec2(0.0, uHalf.y * 2.0)) + texture(uTex, vUv + vec2(0.0, -uHalf.y * 2.0));
    s += (texture(uTex, vUv + vec2(-uHalf.x, uHalf.y)) + texture(uTex, vUv + uHalf)) * 2.0;
    s += (texture(uTex, vUv + vec2(uHalf.x, -uHalf.y)) + texture(uTex, vUv - uHalf)) * 2.0;
    o = s / 12.0;
}"""

    /** Simulación: cada partícula son dos vec4 (posición+vida, velocidad+semilla). x,y en px; z 0 lejos … 1 cerca. */
    const val PARTICLE_CS = """#version 310 es
layout(local_size_x = 128) in;
struct P { vec4 a; vec4 b; };
layout(std430, binding = 0) buffer Buf { P p[]; };
uniform int uCount; uniform int uMode; uniform float uDt; uniform float uTime;
uniform vec2 uRes; uniform vec3 uTouch; uniform vec2 uWind; uniform vec3 uBoom;
const vec2 M = vec2(60.0); // margen fuera de pantalla: el dominio se repite ahí
uvec4 pcg(uvec4 v) {
    v = v * 1664525u + 1013904223u;
    v.x += v.y * v.w; v.y += v.z * v.x; v.z += v.x * v.y; v.w += v.y * v.z;
    v ^= v >> 16u;
    v.x += v.y * v.w; v.y += v.z * v.x; v.z += v.x * v.y; v.w += v.y * v.z;
    return v;
}
vec4 rnd(uint i, float s, uint k) { return vec4(pcg(uvec4(i, floatBitsToUint(s), k, 77u)) >> 8u) / 16777216.0; }
// Función de corriente: la velocidad es su rotor, así que no hay sumideros, y como cada onda
// entra entera en el dominio, tampoco los hay en los bordes. La densidad se mantiene pareja.
void wave(vec2 k, float ph, vec2 q, float asp, inout vec3 s) {
    vec2 g = 6.2831853 * vec2(k.x, k.y / asp); float am = 1.0 / length(g), x = 6.2831853 * dot(k, q) + ph;
    s += vec3(am * sin(x), am * cos(x) * g);
}
vec3 stream(vec2 q, float asp, float t, float o) {
    vec3 s = vec3(0.0);
    wave(vec2(1.0, 1.0), t + o, q, asp, s); wave(vec2(-1.0, 2.0), 1.7 - t * 0.8 + o * 2.0, q, asp, s);
    wave(vec2(1.0, -3.0), 4.1 + t * 1.2 - o, q, asp, s); wave(vec2(2.0, 1.0), 2.6 - t * 1.1 + o * 3.0, q, asp, s);
    wave(vec2(-2.0, 4.0), 0.4 + t * 1.5, q, asp, s);
    return vec3(s.x, s.z, -s.y) * vec3(1.0, 0.63, 0.63);
}
// b.z es el brillo: nace en cero y sube, para que ninguna partícula aparezca de golpe.
void spawn(inout P q, uint i, float s) {
    vec4 r = rnd(i, s, 1u), e = rnd(i, s, 2u);
    q.a = vec4(r.xy * (uRes + 2.0 * M) - M, r.z, 1.0 + r.w * 4.0);
    q.b = vec4(0.0, 0.0, 0.0, max(e.x, 0.001));
}
void main() {
    uint i = gl_GlobalInvocationID.x;
    if (i >= uint(uCount)) return;
    P q = p[i];
    if (q.b.w == 0.0) { spawn(q, i, 1.0); q.a.w *= rnd(i, 1.0, 3u).x; }
    float sd = q.b.w, z = q.a.z;
    vec2 dom = uRes + 2.0 * M, u = (q.a.xy + M) / dom; float asp = dom.y / dom.x;
    vec2 v = q.b.xy, want; float drag = 2.0, lit = 1.0, decay = 0.07;
    if (uMode == 1) want = stream(u, asp, uTime * 0.10, sd * 6.28).yz * 30.0 * (0.4 + z);
    else {
        vec3 f = stream(u, asp, uTime * 0.11, 0.0); float sp = length(f.yz);
        // Hilos: corre a lo largo de las líneas de corriente y se acerca de costado a la más próxima.
        // Es atracción hacia una línea, no hacia un punto: el largo del hilo sigue parejo.
        float ph = f.x * 37.7, on = smoothstep(0.12, 0.5, sp);
        want = f.yz * 190.0 * (0.5 + 0.7 * sd) + vec2(f.z, -f.y) / (sp + 0.001) * sin(ph) * (30.0 + 40.0 * z) * on; drag = 5.0; decay = 0.55;
        lit = 0.04 + 0.96 * pow(0.5 + 0.5 * cos(ph), 6.0) * on;
    }
    v += (want - v) * min(1.0, drag * uDt);
    v += uWind * (0.35 + z) * uDt;
    if (uTouch.z != 0.0) {
        vec2 d = q.a.xy - uTouch.xy; float l2 = dot(d, d) + 1600.0;
        v += d / sqrt(l2) * (uTouch.z * 3.2e8 / (l2 + 6.0e4)) * uDt * (0.4 + z);
    }
    if (uBoom.z > 0.0) {
        vec2 d = q.a.xy - uBoom.xy; float l = length(d) + 1.0;
        v += d / l * uBoom.z * 2100.0 * exp(-l / 620.0) * (0.4 + z);
    }
    q.a.xy += v * uDt; q.b.xy = v;
    q.b.z += (lit - q.b.z) * min(1.0, 2.5 * uDt);
    q.a.w -= uDt * decay;
    if (q.a.w <= 0.0) spawn(q, i, uTime + sd);
    q.a.xy = mod(q.a.xy + M, dom) - M;
    p[i] = q;
}"""

    const val PARTICLE_VS = """#version 310 es
layout(location = 0) in vec4 aA; layout(location = 1) in vec4 aB;
uniform vec2 uRes; uniform vec2 uTilt; uniform float uPage; uniform int uMode; uniform float uTime; uniform float uDrawer;
uniform vec3 uC1; uniform vec3 uC2; uniform vec3 uC3; uniform float uLight;
out vec4 vCol;
void main() {
    float z = aA.z, sd = aB.w;
    vec2 p = aA.xy + uTilt * (z - 0.3) * 150.0 - vec2(uPage * (0.15 + z * 0.55) * 260.0, 0.0);
    float wrap = uRes.x + 120.0; p.x = mod(p.x + 60.0, wrap) - 60.0;
    p = (p - uRes * 0.5) * (1.0 + uDrawer * z * 0.9) + uRes * 0.5;
    gl_Position = vec4(p.x / uRes.x * 2.0 - 1.0, 1.0 - p.y / uRes.y * 2.0, 0.0, 1.0);
    float size, a; vec3 c = mix(uC1, uC2, sd);
    float focus = abs(z - 0.55) * 1.9;
    if (uMode == 1) { size = 3.0 + 13.0 * z * z + focus * 7.0; a = (0.30 + 0.45 * sin(uTime * (0.7 + sd) + sd * 60.0)) / (1.0 + focus * 2.2) * aB.z * smoothstep(0.0, 0.2, aA.w); c = mix(c, vec3(1.0), 0.45); }
    else { size = 2.6 + 3.0 * z * z; float sp = clamp(length(aB.xy) / 420.0, 0.0, 1.0); a = 0.62 * aB.z * smoothstep(0.0, 0.6, aA.w); c = mix(c, uC3, sp); }
    gl_PointSize = size; vCol = vec4(c, clamp(a, 0.0, 1.0) * uLight);
}"""

    const val PARTICLE_FS = """#version 310 es
precision mediump float;
in vec4 vCol; out vec4 o; uniform highp int uMode;
void main() {
    vec2 d = gl_PointCoord * 2.0 - 1.0; float r = dot(d, d);
    if (r > 1.0) discard;
    float a = exp(-r * 2.6) * (1.0 - r) * vCol.a;
    o = vec4(vCol.rgb * a, a * (uMode == 2 ? 0.7 : 0.15)); // los hilos tiñen: así se ven también sobre fondos claros
}"""
}
