package com.damianrdev.sinapsis.data

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Ícono descompuesto en capas para que el shader las separe en profundidad.
 * Las capas cubren los 108dp del ícono adaptativo; la zona visible son los 72dp centrales.
 */
class IconArt(bg: Bitmap, fg: Bitmap, mono: Bitmap, fgSoft: Bitmap, monoSoft: Bitmap, val raw: Boolean, val dominant: Int) {
    val bgSize = bg.width.toFloat()
    val size = fg.width.toFloat()
    val bgShader = shader(bg)
    val fgShader = shader(fg)
    val monoShader = shader(mono)
    /** Versiones ya difusas y chicas: el shader funde hacia ellas al salir de foco, sin patrones de muestreo. */
    val softSize = fgSoft.width.toFloat()
    val fgSoftShader = shader(fgSoft)
    val monoSoftShader = shader(monoSoft)

    private fun shader(b: Bitmap) = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        filterMode = BitmapShader.FILTER_MODE_LINEAR
    }
}

object IconFactory {
    private const val LAYER = 300
    private const val VISIBLE = LAYER * 2 / 3

    fun load(ctx: Context, info: LauncherActivityInfo, pack: IconPack?): IconArt {
        pack?.drawableFor(info.componentName.flattenToString())?.let { return build(it, fromPack = true) }
        val d = dynamic(ctx, info) ?: info.getIcon(640) ?: ctx.packageManager.defaultActivityIcon
        return build(d, fromPack = false)
    }

    fun build(d: Drawable, fromPack: Boolean = false): IconArt {
        val bg: Bitmap
        val fg = createBitmap(LAYER, LAYER)
        var monoLayer: Drawable? = null
        var raw = false
        if (d is AdaptiveIconDrawable) {
            val b = d.background
            bg = if (b is ColorDrawable) solid(b.color) else render(b)
            d.foreground?.let { drawInto(it, fg, 0, LAYER) }
            monoLayer = d.monochrome
        } else if (fromPack) {
            // Los packs clásicos ya traen su propia silueta: se respeta tal cual.
            raw = true
            bg = solid(Color.TRANSPARENT)
            drawInto(d, fg, (LAYER - VISIBLE) / 2, VISIBLE)
        } else {
            bg = solid(Color.WHITE)
            val s = (VISIBLE * 0.72f).toInt()
            drawInto(d, fg, (LAYER - s) / 2, s)
        }
        val full = composite(bg, fg)
        val mono = monoLayer?.let { m ->
            createBitmap(LAYER, LAYER).also { m.mutate().setTint(Color.BLACK); drawInto(m, it, 0, LAYER) }
        } ?: synthesizeMono(full)
        return IconArt(hw(bg), hw(fg), hw(mono), hw(soften(fg)), hw(soften(mono)), raw, dominant(full))
    }

    /** Tres cajas ≈ gaussiana, sobre bytes premultiplicados. */
    private fun soften(b: Bitmap): Bitmap {
        val n = LAYER / 4; val r = 3
        val s = createBitmap(n, n); Canvas(s).drawBitmap(b, null, android.graphics.Rect(0, 0, n, n), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        val buf = java.nio.ByteBuffer.allocate(n * n * 4); s.copyPixelsToBuffer(buf)
        var src = buf.array(); var dst = ByteArray(src.size)
        repeat(6) { pass ->
            val step = if (pass % 2 == 0) 4 else n * 4; val line = if (pass % 2 == 0) n * 4 else 4
            for (l in 0 until n) for (ch in 0 until 4) {
                val o = l * line + ch
                var sum = 0
                for (k in -r..r) sum += src[o + k.coerceIn(0, n - 1) * step].toInt() and 255
                for (i in 0 until n) {
                    dst[o + i * step] = (sum / (2 * r + 1)).toByte()
                    sum += (src[o + (i + r + 1).coerceAtMost(n - 1) * step].toInt() and 255) - (src[o + (i - r).coerceAtLeast(0) * step].toInt() and 255)
                }
            }
            val t = src; src = dst; dst = t
        }
        s.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(src))
        return s
    }

    private fun hw(b: Bitmap): Bitmap = b.copy(Bitmap.Config.HARDWARE, false) ?: b
    private fun solid(c: Int) = createBitmap(4, 4).apply { eraseColor(c) }
    private fun render(d: Drawable?) = createBitmap(LAYER, LAYER).also { b -> d?.let { drawInto(it, b, 0, LAYER) } }
    private fun drawInto(d: Drawable, b: Bitmap, off: Int, s: Int) {
        val old = d.copyBounds()
        d.setBounds(off, off, off + s, off + s)
        d.draw(Canvas(b))
        d.bounds = old
    }

    private fun composite(bg: Bitmap, fg: Bitmap): IntArray {
        val out = createBitmap(LAYER, LAYER)
        val c = Canvas(out)
        c.drawBitmap(bg, null, android.graphics.Rect(0, 0, LAYER, LAYER), null)
        c.drawBitmap(fg, 0f, 0f, null)
        return IntArray(LAYER * LAYER).also { out.getPixels(it, 0, LAYER, 0, 0, LAYER, LAYER) }
    }

    /**
     * Para apps sin capa monocroma: mide cuánto se aparta cada píxel del color del borde
     * visible y usa esa distancia como opacidad. Sirve tanto para logos sueltos como a sangre.
     */
    private fun synthesizeMono(px: IntArray): Bitmap {
        val c = LAYER / 2
        val r = VISIBLE / 2 * 0.93f
        var rr = 0L; var gg = 0L; var bb = 0L; var n = 0
        for (i in 0 until 96) {
            val a = i / 96f * 2f * Math.PI.toFloat()
            val p = px[(c + r * kotlin.math.sin(a)).toInt() * LAYER + (c + r * kotlin.math.cos(a)).toInt()]
            rr += Color.red(p); gg += Color.green(p); bb += Color.blue(p); n++
        }
        val br = (rr / n).toInt(); val bgc = (gg / n).toInt(); val bbl = (bb / n).toInt()
        val dist = FloatArray(px.size)
        var peak = 0f
        val lo = (LAYER - VISIBLE) / 2; val hi = LAYER - lo
        for (y in 0 until LAYER) for (x in 0 until LAYER) {
            val i = y * LAYER + x
            val p = px[i]
            val dr = (Color.red(p) - br) / 255f; val dg = (Color.green(p) - bgc) / 255f; val db = (Color.blue(p) - bbl) / 255f
            val v = sqrt(dr * dr * .3f + dg * dg * .59f + db * db * .11f) * (Color.alpha(p) / 255f)
            dist[i] = v
            if (x in lo until hi && y in lo until hi) peak = max(peak, v)
        }
        val k = 1f / max(peak * 0.62f, 0.08f)
        val out = IntArray(px.size)
        for (i in dist.indices) {
            val t = min(1f, max(0f, dist[i] * k - 0.10f) * 1.12f)
            out[i] = Color.argb((t * 255).toInt(), 0, 0, 0)
        }
        // Se deja afuera el sangrado para que no aparezcan bordes al desplazar la capa.
        val b = createBitmap(LAYER, LAYER)
        b.setPixels(out, 0, LAYER, 0, 0, LAYER, LAYER)
        return b
    }

    private fun dominant(px: IntArray): Int {
        val hsl = FloatArray(3)
        val bins = FloatArray(24); val sumR = FloatArray(24); val sumG = FloatArray(24); val sumB = FloatArray(24)
        var ar = 0f; var ag = 0f; var ab = 0f; var an = 0
        val lo = (LAYER - VISIBLE) / 2
        for (y in lo until LAYER - lo step 4) for (x in lo until LAYER - lo step 4) {
            val p = px[y * LAYER + x]
            if (Color.alpha(p) < 128) continue
            ColorUtils.colorToHSL(p, hsl)
            ar += Color.red(p); ag += Color.green(p); ab += Color.blue(p); an++
            val w = hsl[1] * (1f - abs(hsl[2] - .5f) * 1.6f)
            if (w <= 0.08f) continue
            val b = (hsl[0] / 15f).toInt().coerceIn(0, 23)
            bins[b] += w; sumR[b] += Color.red(p) * w; sumG[b] += Color.green(p) * w; sumB[b] += Color.blue(p) * w
        }
        if (an == 0) return Color.GRAY
        val best = bins.indices.maxBy { bins[it] }
        if (bins[best] < an * 0.02f) return Color.rgb((ar / an).toInt(), (ag / an).toInt(), (ab / an).toInt())
        val w = bins[best]
        return Color.rgb((sumR[best] / w).toInt(), (sumG[best] / w).toInt(), (sumB[best] / w).toInt())
    }

    fun isDynamic(info: LauncherActivityInfo, ctx: Context): Boolean = meta(ctx, info)?.let {
        it.containsKey(info.applicationInfo.packageName + ".dynamic_icons") || it.containsKey(CLOCK)
    } ?: false

    private const val CLOCK = "com.android.launcher3.LEVEL_PER_TICK_ICON_ROUND"

    private fun meta(ctx: Context, info: LauncherActivityInfo): Bundle? {
        val pm = ctx.packageManager
        val a = runCatching { pm.getActivityInfo(info.componentName, PackageManager.ComponentInfoFlags.of(PackageManager.GET_META_DATA.toLong())).metaData }.getOrNull()
        val b = runCatching { pm.getApplicationInfo(info.applicationInfo.packageName, PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong())).metaData }.getOrNull()
        if (a == null) return b
        if (b == null) return a
        return Bundle(b).apply { putAll(a) }
    }

    /** Calendario con el día de hoy y Reloj con la hora real, como en Pixel Launcher. */
    private fun dynamic(ctx: Context, info: LauncherActivityInfo): Drawable? = runCatching {
        val pkg = info.applicationInfo.packageName
        val m = meta(ctx, info) ?: return null
        val res = ctx.packageManager.getResourcesForApplication(pkg)
        val now = Calendar.getInstance()
        val days = m.getInt("$pkg.dynamic_icons", 0)
        if (days != 0) {
            val arr = res.obtainTypedArray(days)
            val id = arr.getResourceId(now.get(Calendar.DAY_OF_MONTH) - 1, 0)
            arr.recycle()
            return if (id != 0) res.getDrawableForDensity(id, 640, null) else null
        }
        val clock = m.getInt(CLOCK, 0)
        if (clock == 0) return null
        val d = res.getDrawableForDensity(clock, 640, null)?.mutate() as? AdaptiveIconDrawable ?: return null
        fun setHands(l: LayerDrawable?) {
            l ?: return
            val hi = m.getInt("com.android.launcher3.HOUR_LAYER_INDEX", -1)
            val mi = m.getInt("com.android.launcher3.MINUTE_LAYER_INDEX", -1)
            val si = m.getInt("com.android.launcher3.SECOND_LAYER_INDEX", -1)
            val h = (now.get(Calendar.HOUR) + 12 - m.getInt("com.android.launcher3.DEFAULT_HOUR", 0)) % 12
            val mm = (now.get(Calendar.MINUTE) + 60 - m.getInt("com.android.launcher3.DEFAULT_MINUTE", 0)) % 60
            if (hi in 0 until l.numberOfLayers) l.getDrawable(hi).level = h * 60 + now.get(Calendar.MINUTE)
            if (mi in 0 until l.numberOfLayers) l.getDrawable(mi).level = mm
            if (si in 0 until l.numberOfLayers) l.getDrawable(si).alpha = 0
        }
        setHands(d.foreground as? LayerDrawable)
        setHands(d.monochrome as? LayerDrawable)
        d
    }.getOrNull()
}

/** Packs de íconos con el formato estándar appfilter.xml (ADW / Nova). */
class IconPack private constructor(ctx: Context, val pkg: String) {
    private val res = ctx.packageManager.getResourcesForApplication(pkg)
    private val map = HashMap<String, String>()

    init {
        val id = res.getIdentifier("appfilter", "xml", pkg)
        val parser: XmlPullParser = if (id != 0) res.getXml(id) else
            XmlPullParserFactory.newInstance().newPullParser().apply { setInput(res.assets.open("appfilter.xml"), "utf-8") }
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name != "item") continue
            val comp = parser.getAttributeValue(null, "component") ?: continue
            val dr = parser.getAttributeValue(null, "drawable") ?: continue
            android.content.ComponentName.unflattenFromString(comp.removePrefix("ComponentInfo{").removeSuffix("}"))
                ?.let { map.putIfAbsent(it.flattenToString(), dr) }
        }
    }

    fun drawableFor(component: String): Drawable? {
        val name = map[component] ?: return null
        val id = res.getIdentifier(name, "drawable", pkg)
        return if (id == 0) null else runCatching { res.getDrawableForDensity(id, 640, null) }.getOrNull()
    }

    companion object {
        fun open(ctx: Context, pkg: String): IconPack? = if (pkg.isEmpty()) null else runCatching { IconPack(ctx, pkg) }.getOrNull()

        fun installed(ctx: Context): List<Pair<String, String>> {
            val pm = ctx.packageManager
            return listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme")
                .flatMap { pm.queryIntentActivities(android.content.Intent(it), PackageManager.ResolveInfoFlags.of(0)) }
                .distinctBy { it.activityInfo.packageName }
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .sortedBy { it.second.lowercase() }
        }
    }
}
