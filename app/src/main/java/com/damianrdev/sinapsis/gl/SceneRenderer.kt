package com.damianrdev.sinapsis.gl

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES30
import android.opengl.GLES31
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.os.SystemClock
import android.util.Log
import com.damianrdev.sinapsis.data.Background
import com.damianrdev.sinapsis.data.Particles
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentLinkedQueue
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max
import kotlin.math.min

/** Entradas de la escena: las escribe el hilo de UI y las lee el hilo GL en el siguiente cuadro. */
class SceneInput {
    @Volatile var background = Background.SYSTEM
    @Volatile var particles = Particles.NONE
    @Volatile var density = 0.5f
    @Volatile var quality = 1f
    @Volatile var dim = 0f
    @Volatile var tiltX = 0f
    @Volatile var tiltY = 0f
    @Volatile var page = 0f
    @Volatile var pageNorm = 0f
    @Volatile var pageVel = 0f
    @Volatile var drawer = 0f
    @Volatile var zoom = 0f
    @Volatile var touchX = 0f
    @Volatile var touchY = 0f
    @Volatile var touching = false
    @Volatile var wantBackdrop = false
    // Energía: la interfaz dice dónde está cada frente y con qué fuerza; el shader pone la luz.
    @Volatile var glow = 0.6f
    @Volatile var light = false
    @Volatile var frontX = 0f; @Volatile var frontA = 0f
    @Volatile var sheetY = 0f; @Volatile var sheetA = 0f
    @Volatile var bloomX = 0f; @Volatile var bloomY = 0f; @Volatile var bloomP = 0f; @Volatile var bloomA = 0f
    @Volatile var bloomColor = 0xFFFFFFFF.toInt()
    @Volatile var bloomDir = 1f
    @Volatile var core = 0f
    val pane = FloatArray(5); @Volatile var paneA = 0f
    @Volatile var streamP = 0f; @Volatile var streamA = 0f
    val energized get() = glow > 0.01f && (frontA > 0.003f || sheetA > 0.003f || bloomA > 0.003f || core > 0.003f || paneA > 0.003f || streamA > 0.003f)
    @Volatile var palette = intArrayOf(0xFF07080D.toInt(), 0xFF3F8CFF.toInt(), 0xFF9A6BFF.toInt(), 0xFFFF7FB2.toInt())
    val ripples = ConcurrentLinkedQueue<FloatArray>()
    @Volatile var photo: Bitmap? = null
    @Volatile var photoDirty = false
}

class SceneRenderer(private val input: SceneInput, private val onBackdrop: (Bitmap) -> Unit) : GLSurfaceView.Renderer {
    private var w = 1; private var h = 1
    private val programs = HashMap<String, Program>()
    private var vao = 0; private var pvao = 0; private var ssbo = 0
    private var photoTex = 0; private var photoW = 1; private var photoH = 1
    private var compute = false
    private var maxParticles = 0; private var lastMode = Particles.NONE
    private var scene: Fbo? = null
    private val chain = arrayOfNulls<Fbo>(4)
    private var read: Fbo? = null
    private var pbo = 0; private var pending = false
    private val bitmaps = arrayOfNulls<Bitmap>(3); private var bi = 0
    private val rip = FloatArray(24); private val ripBorn = LongArray(6); private var ripN = 0
    private var last = 0L
    private var time = 0f
    private val boom = FloatArray(3)
    private var lastRead = 0L

    @Volatile var ripplesActive = false; private set
    @Volatile var computeSupported = false; private set

    private class Program(val id: Int) {
        private val loc = HashMap<String, Int>()
        fun u(n: String) = loc.getOrPut(n) { GLES30.glGetUniformLocation(id, n) }
    }
    private class Fbo(val w: Int, val h: Int) {
        val tex: Int; val id: Int
        init {
            val a = IntArray(1)
            GLES30.glGenTextures(1, a, 0); tex = a[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, w, h)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glGenFramebuffers(1, a, 0); id = a[0]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, id)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)
        }
        fun bind() { GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, id); GLES30.glViewport(0, 0, w, h) }
        fun release() { GLES30.glDeleteTextures(1, intArrayOf(tex), 0); GLES30.glDeleteFramebuffers(1, intArrayOf(id), 0) }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Contexto nuevo: todo lo anterior dejó de existir.
        programs.clear(); photoTex = 0; ssbo = 0; pbo = 0; pending = false; scene = null; read = null; chain.fill(null)
        maxParticles = 0; lastMode = Particles.NONE; last = 0L
        val v = IntArray(2)
        GLES30.glGetIntegerv(GLES30.GL_MAJOR_VERSION, v, 0); GLES30.glGetIntegerv(GLES30.GL_MINOR_VERSION, v, 1)
        compute = v[0] > 3 || v[1] >= 1
        computeSupported = compute
        Log.i(TAG, "GLES ${v[0]}.${v[1]} · ${GLES30.glGetString(GLES30.GL_RENDERER)} · compute=$compute")
        val a = IntArray(2)
        GLES30.glGenVertexArrays(2, a, 0); vao = a[0]; pvao = a[1]
        GLES30.glDisable(GLES30.GL_DEPTH_TEST); GLES30.glDisable(GLES30.GL_DITHER)
        input.photoDirty = input.photo != null
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        w = width; h = height
        scene?.release(); scene = null; read?.release(); read = null
        for (i in chain.indices) { chain[i]?.release(); chain[i] = null }
        pending = false
    }

    private fun program(name: String, vs: String, fs: String) = programs.getOrPut(name) {
        fun sh(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type); GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
            val ok = IntArray(1); GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) Log.e(TAG, "$name: ${GLES30.glGetShaderInfoLog(s)}")
            return s
        }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, sh(GLES30.GL_VERTEX_SHADER, vs)); GLES30.glAttachShader(p, sh(GLES30.GL_FRAGMENT_SHADER, fs))
        link(name, p)
    }

    private fun link(name: String, p: Int): Program {
        GLES30.glLinkProgram(p)
        val ok = IntArray(1); GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) Log.e(TAG, "link $name: ${GLES30.glGetProgramInfoLog(p)}")
        return Program(p)
    }

    private fun computeProgram() = programs.getOrPut("cs") {
        val s = GLES31.glCreateShader(GLES31.GL_COMPUTE_SHADER); GLES31.glShaderSource(s, Shaders.PARTICLE_CS); GLES31.glCompileShader(s)
        val ok = IntArray(1); GLES31.glGetShaderiv(s, GLES31.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) Log.e(TAG, "compute: ${GLES31.glGetShaderInfoLog(s)}")
        val p = GLES31.glCreateProgram(); GLES31.glAttachShader(p, s); link("cs", p)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 0.016f else ((now - last) / 1000f).coerceIn(0.001f, 0.05f)
        last = now; time += dt
        updateRipples(now)
        if (input.photoDirty) uploadPhoto()

        val bg = input.background
        val own = !bg.real && !(bg.usesPhoto && photoTex == 0)
        GLES30.glDisable(GLES30.GL_BLEND)
        if (!own) {
            screen(); GLES30.glClearColor(0f, 0f, 0f, 0f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            if (input.dim > 0f) background(program("clear", Shaders.QUAD_VS, Shaders.CLEAR_FS))
            collectReadback()
        } else {
            val blur = input.drawer
            val due = input.wantBackdrop && now - lastRead > 28
            if (blur > 0.001f || due) {
                blurChain(bg)
                if (due) { requestReadback(); lastRead = now }
            }
            if (blur < 0.995f) {
                if (bg.usesPhoto) { screen(); background(backgroundProgram(bg)) }
                else {
                    // Los procedurales se calculan a resolución reducida: son de baja frecuencia y no se nota.
                    val s = (0.35f + 0.3f * input.quality)
                    val f = scene?.takeIf { it.w == (w * s).toInt() } ?: run { scene?.release(); Fbo((w * s).toInt(), (h * s).toInt()).also { scene = it } }
                    f.bind(); background(backgroundProgram(bg))
                    screen(); copy(f.tex, 1f, false)
                }
            }
            if (blur > 0.001f) {
                screen(); GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                copy(chain[0]!!.tex, smooth(blur), false)
                GLES30.glDisable(GLES30.GL_BLEND)
            }
        }
        if (ripplesActive || input.energized) energy()
        particles(dt)
    }

    private fun energy() {
        screen(); GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        val p = program("energy", Shaders.QUAD_VS, Shaders.ENERGY_FS); val i = input; val c = i.bloomColor
        GLES30.glUseProgram(p.id)
        GLES30.glUniform1f(p.u("uGlow"), i.glow)
        GLES30.glUniform2f(p.u("uFront"), i.frontX, i.frontA); GLES30.glUniform1f(p.u("uFocus"), i.touchY / h)
        GLES30.glUniform2f(p.u("uSheet"), i.sheetY, i.sheetA)
        GLES30.glUniform4f(p.u("uBloom"), i.bloomX, i.bloomY, i.bloomP, i.bloomA)
        GLES30.glUniform3f(p.u("uBloomC"), Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f)
        GLES30.glUniform1f(p.u("uCore"), i.core); GLES30.glUniform1f(p.u("uBloomD"), i.bloomDir)
        i.pane.let { GLES30.glUniform4f(p.u("uPane"), it[0], it[1], it[2], it[3]); GLES30.glUniform2f(p.u("uPaneK"), it[4], i.paneA) }
        GLES30.glUniform2f(p.u("uStream"), i.streamP, i.streamA)
        background(p)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun smooth(x: Float) = (x * 2.2f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    private val Background.usesPhoto get() = this == Background.PHOTO
    private fun screen() { GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0); GLES30.glViewport(0, 0, w, h) }

    private fun backgroundProgram(bg: Background) = when (bg) {
        Background.AURA -> program("aura", Shaders.QUAD_VS, Shaders.AURA_FS)
        Background.RIBBONS -> program("ribbons", Shaders.QUAD_VS, Shaders.RIBBONS_FS)
        else -> program("photo", Shaders.QUAD_VS, Shaders.PHOTO_FS)
    }

    private fun tri() { GLES30.glBindVertexArray(vao); GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3) }

    private fun background(p: Program) {
        GLES30.glUseProgram(p.id)
        GLES30.glUniform2f(p.u("uRes"), w.toFloat(), h.toFloat())
        GLES30.glUniform1f(p.u("uTime"), time)
        GLES30.glUniform2f(p.u("uTilt"), input.tiltX, input.tiltY)
        GLES30.glUniform1f(p.u("uPage"), input.pageNorm)
        GLES30.glUniform1f(p.u("uDim"), input.dim)
        GLES30.glUniform1f(p.u("uZoom"), input.zoom)
        GLES30.glUniform1f(p.u("uLight"), if (input.light) 1f else 0f)
        val c = input.palette
        for (i in 0..3) GLES30.glUniform3f(p.u("uC$i"), Color.red(c[i]) / 255f, Color.green(c[i]) / 255f, Color.blue(c[i]) / 255f)
        GLES30.glUniform4fv(p.u("uRip[0]"), 6, rip, 0)
        if (photoTex != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, photoTex)
            GLES30.glUniform1i(p.u("uTex"), 0)
            val sa = w.toFloat() / h; val pa = photoW.toFloat() / photoH
            if (pa > sa) GLES30.glUniform2f(p.u("uCover"), sa / pa, 1f) else GLES30.glUniform2f(p.u("uCover"), 1f, pa / sa)
            GLES30.glUniform1f(p.u("uDepth"), 1f)
        }
        tri()
    }

    private fun copy(tex: Int, alpha: Float, flip: Boolean) {
        val p = program("copy", Shaders.QUAD_VS, Shaders.COPY_FS)
        GLES30.glUseProgram(p.id)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glUniform1i(p.u("uTex"), 0); GLES30.glUniform1f(p.u("uAlpha"), alpha); GLES30.glUniform1f(p.u("uFlip"), if (flip) 1f else 0f)
        tri()
    }

    private fun blurChain(bg: Background) {
        if (chain[0] == null) for (i in chain.indices) chain[i] = Fbo(max(2, w shr (2 + i)), max(2, h shr (2 + i)))
        chain[0]!!.bind(); background(backgroundProgram(bg))
        val down = program("down", Shaders.QUAD_VS, Shaders.DOWN_FS)
        for (i in 1 until chain.size) pass(down, chain[i - 1]!!, chain[i]!!)
        val up = program("up", Shaders.QUAD_VS, Shaders.UP_FS)
        for (i in chain.size - 1 downTo 1) pass(up, chain[i]!!, chain[i - 1]!!)
    }

    private fun pass(p: Program, src: Fbo, dst: Fbo) {
        dst.bind(); GLES30.glUseProgram(p.id)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src.tex)
        GLES30.glUniform1i(p.u("uTex"), 0); GLES30.glUniform2f(p.u("uHalf"), 0.5f / src.w, 0.5f / src.h)
        tri()
    }

    /** Lectura asíncrona del fondo desenfocado (PBO): se pide en un cuadro y se recoge en el siguiente, sin frenar la GPU. */
    private fun requestReadback() {
        collectReadback()
        val rw = w / 8; val rh = h / 8
        val f = read ?: Fbo(rw, rh).also { read = it }
        f.bind(); copy(chain[0]!!.tex, 1f, true)
        if (pbo == 0) {
            val a = IntArray(1); GLES30.glGenBuffers(1, a, 0); pbo = a[0]
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbo)
            GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, rw * rh * 4, null, GLES30.GL_STREAM_READ)
        }
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbo)
        GLES30.glReadPixels(0, 0, rw, rh, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, 0)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        pending = true
    }

    val readbackPending get() = pending

    private fun collectReadback() {
        if (!pending) return
        pending = false
        val f = read ?: return
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbo)
        val buf = GLES30.glMapBufferRange(GLES30.GL_PIXEL_PACK_BUFFER, 0, f.w * f.h * 4, GLES30.GL_MAP_READ_BIT) as? ByteBuffer
        if (buf != null) {
            bi = (bi + 1) % bitmaps.size
            val b = bitmaps[bi]?.takeIf { it.width == f.w && it.height == f.h } ?: Bitmap.createBitmap(f.w, f.h, Bitmap.Config.ARGB_8888).also { bitmaps[bi] = it }
            b.copyPixelsFromBuffer(buf)
            GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER)
            onBackdrop(b)
        }
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
    }

    private fun updateRipples(now: Long) {
        boom[2] = 0f
        while (true) {
            val r = input.ripples.poll() ?: break
            val i = ripN++ % 6
            rip[i * 4] = r[0]; rip[i * 4 + 1] = r[1]; rip[i * 4 + 3] = r[2]; ripBorn[i] = now
            boom[0] = r[0]; boom[1] = r[1]; boom[2] = r[2]
        }
        var any = false
        for (i in 0 until 6) {
            val age = (now - ripBorn[i]) / 1000f
            if (rip[i * 4 + 3] > 0f) { if (age > 1.8f) rip[i * 4 + 3] = 0f else { rip[i * 4 + 2] = age; any = true } }
        }
        ripplesActive = any
    }

    private fun uploadPhoto() {
        input.photoDirty = false
        if (photoTex != 0) { GLES30.glDeleteTextures(1, intArrayOf(photoTex), 0); photoTex = 0 }
        val b = input.photo ?: return
        val a = IntArray(1); GLES30.glGenTextures(1, a, 0); photoTex = a[0]; photoW = b.width; photoH = b.height
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, photoTex)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_MIRRORED_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_MIRRORED_REPEAT)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, b, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
    }

    private fun particles(dt: Float) {
        val mode = input.particles
        if (mode == Particles.NONE || !compute) return
        val n = min(MAX, (mode.base * (0.25f + input.density * 1.5f) * input.quality).toInt()).coerceAtLeast(16)
        if (ssbo == 0) {
            val a = IntArray(1); GLES31.glGenBuffers(1, a, 0); ssbo = a[0]
        }
        if (mode != lastMode || n > maxParticles) {
            // En cero: el compute las distribuye en su primer paso.
            maxParticles = max(n, maxParticles)
            GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, ssbo)
            GLES31.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, maxParticles * 32, ByteBuffer.allocateDirect(maxParticles * 32), GLES31.GL_DYNAMIC_COPY)
            lastMode = mode
        }
        val cs = computeProgram()
        GLES31.glUseProgram(cs.id)
        GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, ssbo)
        GLES31.glUniform1i(cs.u("uCount"), n); GLES31.glUniform1i(cs.u("uMode"), mode.ordinal)
        GLES31.glUniform1f(cs.u("uDt"), dt); GLES31.glUniform1f(cs.u("uTime"), time)
        GLES31.glUniform2f(cs.u("uRes"), w.toFloat(), h.toFloat())
        GLES31.glUniform3f(cs.u("uTouch"), input.touchX, input.touchY, if (input.touching) 1f else 0f)
        GLES31.glUniform2f(cs.u("uWind"), -input.pageVel * 900f, 0f)
        GLES31.glUniform3f(cs.u("uBoom"), boom[0], boom[1], boom[2])
        GLES31.glDispatchCompute((n + 127) / 128, 1, 1)
        GLES31.glMemoryBarrier(GLES31.GL_VERTEX_ATTRIB_ARRAY_BARRIER_BIT)

        screen()
        GLES30.glEnable(GLES30.GL_BLEND); GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        val p = program("pts", Shaders.PARTICLE_VS, Shaders.PARTICLE_FS)
        GLES30.glUseProgram(p.id)
        GLES30.glUniform2f(p.u("uRes"), w.toFloat(), h.toFloat()); GLES30.glUniform2f(p.u("uTilt"), input.tiltX, input.tiltY)
        GLES30.glUniform1f(p.u("uPage"), input.page); GLES30.glUniform1i(p.u("uMode"), mode.ordinal)
        GLES30.glUniform1f(p.u("uTime"), time); GLES30.glUniform1f(p.u("uDrawer"), input.drawer)
        GLES30.glUniform1f(p.u("uLight"), 1f - 0.75f * input.drawer);
        val c = input.palette
        for (i in 1..3) GLES30.glUniform3f(p.u("uC$i"), Color.red(c[i]) / 255f, Color.green(c[i]) / 255f, Color.blue(c[i]) / 255f)
        GLES30.glBindVertexArray(pvao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ssbo)
        GLES30.glEnableVertexAttribArray(0); GLES30.glVertexAttribPointer(0, 4, GLES30.GL_FLOAT, false, 32, 0)
        GLES30.glEnableVertexAttribArray(1); GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, 32, 16)
        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, n)
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private companion object { const val TAG = "Scene3D"; const val MAX = 200_000 }
}
