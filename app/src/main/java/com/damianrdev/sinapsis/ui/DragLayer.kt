package com.damianrdev.sinapsis.ui

import android.graphics.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.damianrdev.sinapsis.data.Kind
import com.damianrdev.sinapsis.fx.Xform
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun DragLayer(s: LauncherState, pal: Palette) {
    val d = s.drag ?: return
    val g = s.geo
    val c = MaterialTheme.colorScheme
    val t = remember { Xform() }; val m = remember { Matrix() }
    val motion = remember { FloatArray(4) } // posición anterior y velocidad suavizada
    val uninstall = d.entry != null && s.canUninstall(d.entry)
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 6.dp).height(52.dp).graphicsLayer { translationY = (s.lift.value - 1f) * 90.dp.toPx() }) {
        if (d.source != Source.DRAWER) ZonePill("Quitar", d.zone == Zone.REMOVE, c.secondaryContainer, c.onSecondaryContainer, Modifier.weight(1f))
        if (uninstall) ZonePill("Desinstalar", d.zone == Zone.UNINSTALL, c.errorContainer, c.onErrorContainer, Modifier.weight(1f))
    }
    Spacer(Modifier.fillMaxSize().drawBehind {
        val ctr = d.pos + d.grab
        motion[2] += ((ctr.x - motion[0]) - motion[2]) * 0.25f; motion[3] += ((ctr.y - motion[1]) - motion[3]) * 0.25f
        if (motion[0] == 0f) { motion[2] = 0f; motion[3] = 0f }
        motion[0] = ctr.x; motion[1] = ctr.y
        t.reset()
        val l = s.lift.value
        t.z = l * g.h * 0.10f
        // Cede apenas hacia donde va y se enciende con la velocidad.
        t.ry = (motion[2] / (40 * g.dp)).coerceIn(-0.22f, 0.22f); t.rx = -(motion[3] / (40 * g.dp)).coerceIn(-0.22f, 0.22f)
        t.glow = 0.35f * l.coerceIn(0f, 1f) + (abs(t.ry) + abs(t.rx)) * 0.8f
        if (d.zone != null) { t.scale = 0.72f }
        if (d.drop?.mergeWith?.let { it >= 0 } == true) t.scale = 0.72f
        if (d.item.kind == Kind.WIDGET) {
            val r = g.rect(0, 0, 0, d.item.w, d.item.h)
            val v = s.activity.widgets.view(d.item.widgetId) ?: return@drawBehind
            t.z *= 0.45f; t.rx *= 0.4f; t.ry *= 0.4f
            drawIntoCanvas { cv ->
                val n = cv.nativeCanvas
                n.save(); n.translate(ctr.x - r.width / 2, ctr.y - r.height / 2)
                if (s.camera.project(t, ctr.x - r.width / 2, ctr.y - r.height / 2, r.width, r.height, r.width / 2, r.height / 2, 0f, m)) { n.concat(m); v.draw(n) }
                n.restore()
            }
        } else {
            val rad = g.iconR; val w = rad * 2.6f
            drawIntoCanvas { cv ->
                cv.nativeCanvas.save(); cv.nativeCanvas.translate(ctr.x - w / 2, ctr.y - w / 2)
                drawTile(s, pal, d.item.app, d.item.children, d.item.kind == Kind.FOLDER, ctr.x - w / 2, ctr.y - w / 2, w, w, w / 2, w / 2, rad, t)
                cv.nativeCanvas.restore()
            }
        }
    })
}

@Composable
private fun ZonePill(text: String, on: Boolean, bg: Color, fg: Color, modifier: Modifier) =
    Box(modifier.padding(horizontal = 5.dp).height(52.dp).graphicsLayer { val k = if (on) 1.06f else 1f; scaleX = k; scaleY = k }.background(if (on) fg else bg, CircleShape), Alignment.Center) {
        Text(text, color = if (on) bg else fg, fontSize = 16.sp)
    }

/** Marco con manijas para cambiar el tamaño de un widget. */
@Composable
fun ResizeLayer(s: LauncherState) {
    val id = s.resizing ?: return
    val item = s.store.byId(id)
    val info = item?.let { s.activity.widgets.info(it.widgetId) }
    if (item == null || info == null || item.page != s.current) { LaunchedEffect(id, item?.page) { s.resizing = null }; return }
    val g = s.geo
    val color = MaterialTheme.colorScheme.primary
    val r = g.rect(item.page, item.x, item.y, item.w, item.h)
    var live by remember(item) { mutableStateOf(r) }
    val (mw, mh) = remember(item.widgetId, g) { s.activity.widgets.minSpans(info) }
    Box(Modifier.fillMaxSize().pointerInput(item) {
        awaitEachGesture {
            val d = awaitFirstDown()
            val reach = 34 * g.dp
            val p = d.position
            val inY = p.y in r.top - reach..r.bottom + reach; val inX = p.x in r.left - reach..r.right + reach
            val side = when {
                inY && abs(p.x - r.right) < reach -> 0; inY && abs(p.x - r.left) < reach -> 1
                inX && abs(p.y - r.bottom) < reach -> 2; inX && abs(p.y - r.top) < reach -> 3; else -> -1
            }
            if (side < 0) { s.resizing = null; return@awaitEachGesture }
            d.consume()
            while (true) {
                val e = awaitPointerEvent(); val c = e.changes.first()
                val q = c.position; val min = 40 * g.dp
                live = when (side) {
                    0 -> r.copy(right = maxOf(q.x, r.left + min)); 1 -> r.copy(left = minOf(q.x, r.right - min))
                    2 -> r.copy(bottom = maxOf(q.y, r.top + min)); else -> r.copy(top = minOf(q.y, r.bottom - min))
                }
                c.consume()
                // Se ajusta a la grilla en vivo.
                val cw = g.cellW + g.gapX; val ch = g.cellH + g.gapY
                var x0 = item.x; var y0 = item.y; var x1 = item.x + item.w; var y1 = item.y + item.h
                when (side) {
                    0 -> x1 = ((live.right - g.side + g.gapX) / cw).roundToInt().coerceIn(x0 + mw, maxOf(g.cols, x0 + mw)); 1 -> x0 = ((live.left - g.side) / cw).roundToInt().coerceIn(0, maxOf(0, x1 - mw))
                    2 -> y1 = ((live.bottom - g.top + g.gapY) / ch).roundToInt().coerceIn(y0 + mh, maxOf(g.rows, y0 + mh)); else -> y0 = ((live.top - g.top) / ch).roundToInt().coerceIn(0, maxOf(0, y1 - mh))
                }
                if (!c.pressed) {
                    if (x0 != item.x || y0 != item.y || x1 - x0 != item.w || y1 - y0 != item.h) { if (!s.store.resize(id, x0, y0, x1 - x0, y1 - y0)) live = r } else live = r
                    break
                }
            }
        }
    }.drawBehind {
        val b = live.inflate(4 * g.dp)
        drawRoundRect(color, b.topLeft, b.size, CornerRadius(30 * g.dp), style = Stroke(2.5f * g.dp))
        listOf(Offset(b.right, b.center.y), Offset(b.left, b.center.y), Offset(b.center.x, b.bottom), Offset(b.center.x, b.top)).forEach { drawCircle(color, 8 * g.dp, it); drawCircle(Color.White, 3.5f * g.dp, it) }
    })
}

/** Medidor opcional: cuadros por segundo y tiempo de CPU/GPU reales por cuadro, según FrameMetrics. */
@Composable
fun FpsHud(s: LauncherState) {
    var text by remember { mutableStateOf("—") }
    DisposableEffect(Unit) {
        val th = HandlerThread("hud").apply { start() }
        var n = 0; var total = 0L; var gpu = 0L; var late = 0; var t0 = System.nanoTime(); var worst = 0L
        val l = Window.OnFrameMetricsAvailableListener { _, f, _ ->
            val tot = f.getMetric(FrameMetrics.TOTAL_DURATION)
            n++; total += tot; gpu += f.getMetric(FrameMetrics.GPU_DURATION); worst = maxOf(worst, tot)
            if (tot > f.getMetric(FrameMetrics.DEADLINE)) late++
            val now = System.nanoTime()
            if (now - t0 > 500_000_000L) {
                val fps = n * 1e9 / (now - t0)
                text = "%.0f fps · %.1f ms · GPU %.1f ms · peor %.1f · tarde %d".format(fps, total / 1e6 / n, gpu / 1e6 / n, worst / 1e6, late)
                n = 0; total = 0; gpu = 0; late = 0; worst = 0; t0 = now
            }
        }
        s.activity.window.addOnFrameMetricsAvailableListener(l, Handler(th.looper))
        onDispose { runCatching { s.activity.window.removeOnFrameMetricsAvailableListener(l) }; th.quitSafely() }
    }
    Box(Modifier.fillMaxWidth().statusBarsPadding(), Alignment.TopCenter) {
        Text(text, Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(12.dp, 5.dp), color = Color(0xFF9CFFB0), fontSize = 11.sp)
    }
}
