package com.damianrdev.sinapsis.settings

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import com.damianrdev.sinapsis.fx.shift
import com.damianrdev.sinapsis.fx.pane
import com.damianrdev.sinapsis.fx.Pane
import com.damianrdev.sinapsis.data.DrawerFx
import com.damianrdev.sinapsis.data.EdgeFx
import com.damianrdev.sinapsis.fx.EdgeLight
import com.damianrdev.sinapsis.fx.absorb
import kotlin.math.floor
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.damianrdev.sinapsis.LauncherApp
import com.damianrdev.sinapsis.data.IconMaterial
import com.damianrdev.sinapsis.data.PageFx
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.fx.Camera3D
import com.damianrdev.sinapsis.fx.EnergyColors
import com.damianrdev.sinapsis.fx.IconPainter
import com.damianrdev.sinapsis.fx.Xform
import com.damianrdev.sinapsis.fx.apply
import com.damianrdev.sinapsis.fx.frontX
import com.damianrdev.sinapsis.fx.smooth
import com.damianrdev.sinapsis.ui.isDark
import kotlin.math.sin

private fun DrawScope.orb(color: Int, x: Float, y: Float, r: Float, dark: Boolean) {
    val o = Offset(x * size.width, y * size.height); val rad = r * size.width
    drawCircle(Brush.radialGradient(listOf(Color(color).copy(alpha = if (dark) 0.62f else 0.45f), Color(color).copy(alpha = 0f)), o, rad), rad, o)
}

/** Íconos reales que cambian de página, el cajón que se abre y se cierra si [drawer] dice con qué efecto, o la lista que pasa por sus bordes si [edges]. Es el mismo motor del inicio. */
@Composable
fun LivePreview(app: LauncherApp, drawer: DrawerFx?, edges: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    val energy = remember { EnergyColors() }.resolve(ctx, Prefs.energy)
    val painter = remember { IconPainter(energy) }; val light = remember { EdgeLight(energy) }
    val cam = remember { Camera3D() }
    val t = remember { Xform() }; val pane = remember { Pane() }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { val t0 = withFrameNanos { it }; while (true) withFrameNanos { time = (it - t0) / 1e9f } }
    val c = MaterialTheme.colorScheme; val dark = isDark()
    val icons = remember(app.apps.apps, app.home.items) {
        (app.home.allRefs().map { it.appKey } + app.apps.apps.map { it.key }).distinct().filter { it in app.apps.byKey }.take(16)
    }
    val fg = if (Prefs.material == IconMaterial.AURA) 0xFFF1F0FF.toInt() else (if (dark) c.primary else c.onSurfaceVariant).toArgb(); val bg = (if (dark) c.secondaryContainer else c.primaryContainer).toArgb()
    val accent = (if (dark) c.primary else c.inversePrimary).toArgb()
    Canvas(modifier) {
        drawRect(if (dark) Color(0xFF07080D) else Color(0xFFF4F4FA))
        orb(energy.a, 0.12f, 0.05f, 0.55f, dark); orb(energy.b, 0.62f, 1.05f, 0.62f, dark); orb(energy.c, 1.0f, 0.12f, 0.46f, dark)
        // Cámara más lejana que en el inicio porque el recuadro es apaisado.
        cam.set(size.width, size.height); cam.dist = size.width * 1.9f
        if (edges) { edgePreview(app, icons, painter, light, cam, t, time, c.surfaceContainer, fg, bg, accent); return@Canvas }
        val cyc = time % 5.2f
        val pos = if (cyc < 2.6f) smooth(0.9f, 2.3f, cyc) else 1f - smooth(3.5f, 4.9f, cyc)
        if (drawer == null && Prefs.pageFx == PageFx.FLOW) {
            // El mismo frente de luz que en el inicio, simplificado a un degradé.
            val p = pos.coerceIn(0f, 1f); val x = frontX(p) * size.width; val tail = size.width * 0.34f
            val on = smooth(0f, 0.1f, p) * (1f - smooth(0.9f, 1f, p)) * (Prefs.glow * 1.3f).coerceAtMost(1f)
            if (on > 0.01f) drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.05f to Color(energy.c), 0.35f to Color(energy.b).copy(alpha = 0.45f), 1f to Color(energy.a).copy(alpha = 0f), startX = x - tail * 0.05f, endX = x + tail), alpha = on * 0.8f)
        }
        val fx = if (drawer == DrawerFx.MIX) DrawerFx.neural.let { it[(time / 5.2f).toInt() % it.size] } else drawer
        val dp = size.height / 236f; val ox = size.width / 2; val oy = size.height * 0.86f
        if (fx != null) fx.pane(pos, ox, oy, size.width, size.height, 0f, dp, pane).let { o ->
            val r = CornerRadius(o.radius); val at = Offset(o.l, o.t); val sz = Size(o.r - o.l, o.b - o.t)
            drawRoundRect(c.surfaceContainer.copy(alpha = 0.72f * o.alpha), at, sz, r)
            val on = smooth(0f, 0.08f, pos) * (1f - smooth(0.6f, 0.98f, pos)) * (Prefs.glow * 1.3f).coerceAtMost(1f)
            if (on > 0.01f && fx != DrawerFx.PIXEL) drawRoundRect(Brush.linearGradient(listOf(Color(energy.a), Color(energy.b), Color(energy.c)), at, at + Offset(sz.width, sz.height)), at, sz, r, on, Stroke(2.5f * dp))
        }
        val tx = sin(time * 0.9f) * 0.5f * Prefs.tilt; val ty = sin(time * 0.63f + 1f) * 0.4f * Prefs.tilt
        val cols = 4; val cw = size.width / cols; val ch = size.height / 2
        val r = minOf(cw * 0.36f, ch * 0.36f) * Prefs.iconScale.coerceAtMost(1.2f)
        drawIntoCanvas { canvas ->
            icons.forEachIndexed { i, key ->
                val art = app.apps.art(key) ?: return@forEachIndexed
                val page = i / 8; val x = i % 8 % cols; val y = i % 8 / cols
                val ctr = Offset((x + .5f) * cw, (y + .5f) * ch)
                t.reset()
                if (fx == null) Prefs.pageFx.apply(page - pos, ctr.x - size.width / 2, ctr.y - size.height / 2, size.width, size.height * 1.6f, t)
                else if (page == 0) { t.z -= pos * size.height * 0.24f; t.blur = smooth(0f, 0.42f, pos); t.alpha = (1f - pos * 2.3f).coerceAtLeast(0f) }
                else { t.y += fx.shift(pos, size.height); fx.apply(pos, ctr.x, ctr.y, ox, oy, size.width, size.height, cw, ch, dp, t) }
                if (t.alpha <= 0.01f) return@forEachIndexed
                t.ry += tx * 0.10f; t.rx -= ty * 0.10f
                painter.draw(canvas.nativeCanvas, art, ctr.x, ctr.y, r, Prefs.homeShape, Prefs.themedHome, Prefs.material, tx, ty, fg, bg,
                    if (Prefs.themedHome) accent else art.dominant, null, 0f, 0f, t, cam = cam, left = 0f, top = 0f, w = size.width, h = size.height)
            }
        }
    }
}

/** La lista del cajón, en chico: sube y baja sola para que se vea a las apps entrar y salir de los dos bordes. */
private fun DrawScope.edgePreview(app: LauncherApp, icons: List<String>, painter: IconPainter, light: EdgeLight, cam: Camera3D, t: Xform, time: Float, sheet: Color, fg: Int, bg: Int, accent: Int) {
    drawRect(sheet.copy(alpha = 0.72f))
    val cols = 4; val cw = size.width / cols; val ch = size.height * 0.47f; val dp = size.height / 236f
    val r = minOf(cw * 0.32f, ch * 0.33f) * Prefs.iconScale.coerceAtMost(1.2f); val zone = ch * (0.55f + 0.45f * Prefs.drawerCurve)
    val rows = icons.size / cols; if (rows < 1) return
    val all = EdgeFx.neural; val n = (time / 4f).toInt()
    val up = Prefs.edgeTop.let { if (it == EdgeFx.MIX) all[n % all.size] else it }
    val down = Prefs.edgeBottom.let { if (it == EdgeFx.MIX) all[(n + 1) % all.size] else if (it == EdgeFx.SAME) up else it }
    val roll = time * ch * 0.42f; val first = floor(roll / ch).toInt(); val a = 10 * dp; val b = size.height - 10 * dp
    val force = (Prefs.glow * 1.6f).coerceAtMost(1f)
    for (pass in 0..1) for (side in intArrayOf(-1, 1)) {
        val fx = if (side < 0) up else down; val line = if (side < 0) a else b
        if (pass == 1) light.clear()
        for (row in first - 1..first + 3) for (col in 0 until cols) {
            val x = (col + .5f) * cw; val y = (row + .5f) * ch - roll
            if ((y < size.height / 2) != (side < 0)) continue
            val d = (line - y) * side
            if (pass == 1) { light.add(fx, d, r, zone, 1f, x, col, cols, cw, size.width); if (fx == EdgeFx.SYNAPSE) light.impulse(this, d, zone, 1f, side.toFloat(), x, line, col, cols, cw, dp, force); continue }
            val key = icons[Math.floorMod(row, rows) * cols + col]; val art = app.apps.art(key) ?: continue
            t.reset(); fx.absorb(d, r, zone, 1f, side.toFloat(), x, col, size.width, t)
            if (t.alpha <= 0.01f) continue
            drawIntoCanvas { painter.draw(it.nativeCanvas, art, x, y, r, Prefs.drawerShape, Prefs.themedDrawer, Prefs.material, 0f, 0f, fg, bg, if (Prefs.themedDrawer) accent else art.dominant, null, 0f, 0f, t, cam = cam, left = 0f, top = 0f, w = size.width, h = size.height) }
        }
        if (pass == 1) drawIntoCanvas { light.draw(it.nativeCanvas, fx, line, side.toFloat(), size.width, dp, force, cols) }
    }
}
