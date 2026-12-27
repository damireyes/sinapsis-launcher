package com.damianrdev.sinapsis.ui

import android.graphics.Matrix
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.damianrdev.sinapsis.data.AppRef
import com.damianrdev.sinapsis.data.Background
import com.damianrdev.sinapsis.data.DOCK
import com.damianrdev.sinapsis.data.HomeItem
import com.damianrdev.sinapsis.data.IconMaterial
import com.damianrdev.sinapsis.data.Kind
import com.damianrdev.sinapsis.data.Particles
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.fx.Xform
import com.damianrdev.sinapsis.gl.SceneView
import com.damianrdev.sinapsis.system.Actions
import com.damianrdev.sinapsis.system.NotificationDots
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Colores ya resueltos para dibujar sin leer el tema en cada cuadro. */
class Palette(val fg: Int, val bg: Int, val accent: Int, val glass: Int, val dot: Int, val label: Color, val surface: Int, val onSurface: Color, val dark: Boolean)

@Composable
fun rememberPalette(s: LauncherState): Palette {
    val c = MaterialTheme.colorScheme
    val dark = isDark()
    val label = if (s.darkText) Color(0xFF1B1B1F) else Color.White
    val tint = Prefs.glassTint
    return remember(c, dark, label, tint) {
        Palette(
            fg = (if (dark) c.primary else c.onSurfaceVariant).toArgb(), bg = (if (dark) c.secondaryContainer else c.primaryContainer).toArgb(),
            accent = (if (dark) c.primary else c.inversePrimary).toArgb(),
            glass = (if (dark) c.surfaceContainerHigh else c.surfaceBright).copy(alpha = 0.10f + tint * 0.8f).toArgb(),
            dot = c.primary.toArgb(), label = label, surface = c.surfaceContainer.toArgb(), onSurface = c.onSurface, dark = dark
        )
    }
}

@Composable
fun LauncherRoot(s: LauncherState) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.getTop(density)
    val bottom = WindowInsets.navigationBars.getBottom(density)
    if (size != IntSize.Zero) s.updateGeometry(
        Geometry(size.width.toFloat(), size.height.toFloat(), density.density, top.toFloat(), bottom.toFloat(), Prefs.columns, Prefs.rows, Prefs.dockCount, Prefs.searchBar, Prefs.iconScale, Prefs.labelsHome)
    )
    val pal = rememberPalette(s)
    SceneSync(s, size)

    Box(
        Modifier.fillMaxSize().onSizeChanged { size = it }.dragWatcher(s).graphicsLayer {
            val p = s.shockP.value
            renderEffect = if (p < 1f) s.shock.effect(s.shockAt.x, s.shockAt.y, p, s.geo.h * 0.75f).asComposeRenderEffect() else null
        }
    ) {
        if (size == IntSize.Zero) return@Box
        Workspace(s, pal)
        UndoPill(s)
        DrawerScreen(s, pal)
        FolderScreen(s, pal)
        PopupLayer(s, pal)
        ResizeLayer(s)
        DragLayer(s, pal)
        when (s.sheet) {
            Sheet.WIDGETS -> WidgetPicker(s, pal)
            Sheet.WELCOME -> Welcome(s, pal)
            null -> Unit
        }
        s.editing?.let { EditDialog(s, it) }
        if (Prefs.fpsHud) FpsHud(s)
    }
}

/** Lleva el estado de la interfaz a la escena GL y al compositor. */
@Composable
private fun SceneSync(s: LauncherState, size: IntSize) {
    val dark = isDark()
    s.light = !dark
    LaunchedEffect(Prefs.background, size, Prefs.energy, dark) { if (size != IntSize.Zero) s.refreshBackground() }
    LaunchedEffect(Prefs.particles, Prefs.particleDensity, Prefs.quality, Prefs.ambientFps, Prefs.bgDim) {
        s.scene.input.particles = Prefs.particles; s.scene.input.density = Prefs.particleDensity
        s.scene.input.quality = Prefs.quality.scale; s.scene.input.dim = Prefs.bgDim; s.scene.ambientFps = Prefs.ambientFps
        s.scene.wake(300)
    }
    LaunchedEffect(Prefs.columns, Prefs.rows, Prefs.dockCount, Prefs.glance) {
        val st = s.store
        val bad = st.items.any { i ->
            (i.page == DOCK && i.x >= Prefs.dockCount) || (i.page >= 0 && (i.x + i.w > Prefs.columns || i.y + i.h > Prefs.rows || st.reservedRow(i.page, i.y)))
        }
        if (bad) st.reflow()
    }
    LaunchedEffect(Unit) {
        var lastPage = 0f; var lastT = 0L; var lit = false
        snapshotFlow { floatArrayOf(s.page.value, s.drawer.value, s.tilt.x, s.tilt.y, s.launchP.value, s.arrive.value, s.geo.w, s.sheetP.value, s.shockP.value, s.landP.value) }.collect { v ->
            val i = s.scene.input
            val now = System.nanoTime()
            val dt = ((now - lastT) / 1e9f).coerceIn(0.004f, 0.1f); lastT = now
            i.pageVel = ((v[0] - lastPage) / dt).coerceIn(-6f, 6f); lastPage = v[0]
            i.page = v[0]; i.pageNorm = if (s.store.pageCount > 1) (v[0] / (s.store.pageCount - 1)).coerceIn(-0.2f, 1.2f) else 0.5f
            i.drawer = maxOf(v[1], v[7]).coerceIn(0f, 1f); i.tiltX = v[2]; i.tiltY = v[3]
            i.zoom = v[1] * 0.10f + v[4] * 0.12f
            s.wallpaperMotion.move(s.activity.window.decorView.windowToken, v[0], s.store.pageCount, v[2].takeIf { v[5] >= 1f }, Prefs.background == Background.SYSTEM_3D)
            s.feed(i)
            // Con el fondo del sistema, sin partículas y sin energía no hay nada que redibujar. El cuadro extra apaga la luz.
            if (s.ownBackground || Prefs.particles != Particles.NONE || i.energized || lit) s.scene.wake(60)
            lit = i.energized
        }
    }
    LaunchedEffect(s.darkText) {
        // Los íconos del sistema siguen al fondo, igual que los nombres.
        androidx.core.view.WindowCompat.getInsetsController(s.activity.window, s.activity.window.decorView).isAppearanceLightStatusBars = s.darkText
    }
    LaunchedEffect(Unit) { snapshotFlow { s.frosts() }.collect { s.scene.setFrosts(it) } }
    if (!SceneView.BLUR_REGIONS) DisposableEffect(Unit) {
        // El vidrio es otra ventana: se actualiza dentro del mismo cuadro que la interfaz, o iría uno atrás.
        val main = Looper.getMainLooper()
        val h = Snapshot.registerApplyObserver { _, _ -> if (Looper.myLooper() === main) s.scene.setFrosts(s.frosts()) }
        onDispose { h.dispose() }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { Triple(s.store.pageCount, Prefs.tilt, 0) }.collect { (n, t, _) ->
            if (s.page.target > n - 1 && s.drag == null) s.goTo(n - 1)
            if (t != s.tilt.strength) { s.tilt.strength = t; if (s.activity.isResumedNow) { s.tilt.stop(); s.tilt.start() } }
        }
    }
}

/** Observa los punteros antes que nadie: una vez que un elemento está "armado" por toque largo, moverlo inicia el arrastre. */
private fun Modifier.dragWatcher(s: LauncherState) = pointerInput(s) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val c = e.changes.firstOrNull() ?: continue
            s.scene.input.touchX = c.position.x; s.scene.input.touchY = c.position.y; s.scene.input.touching = c.pressed
            val a = s.armed
            if (s.drag == null && a != null) {
                if (!c.pressed) s.armed = null
                else if ((c.position - a.start).getDistance() > viewConfiguration.touchSlop * 1.4f) s.startDrag(a, c.position)
            }
            if (s.drag != null) {
                s.moveDrag(c.position)
                e.changes.forEach { it.consume() }
                if (e.changes.none { it.pressed }) s.endDrag()
            }
        }
    }
}

private enum class Mode { PENDING, PAGE, DRAWER, DOWN }

private fun Modifier.homeGestures(s: LauncherState, lastTap: LongArray, lastPos: FloatArray) = pointerInput(s) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (s.overlayOpen || s.resizing != null) return@awaitEachGesture
        val taken = down.isConsumed
        // Un widget con botones se queda con el toque, pero la pulsación larga sigue siendo del inicio: si no, no se podría mover ni quitar.
        val hit = s.hit(down.position)?.takeIf { !taken || it.kind == Kind.WIDGET }
        val holdable = !taken || hit != null
        val g = s.geo
        val slop = viewConfiguration.touchSlop
        val vt = VelocityTracker().apply { addPointerInputChange(down) }
        val startPage = s.page.value; val anchorPage = s.page.target.roundToInt()
        val moving = s.page.running
        if (hit != null && hit.kind != Kind.WIDGET) { s.pressed = "h${hit.id}"; s.press.to(1f, spring(0.7f, 900f)) }
        val deadline = SystemClock.uptimeMillis() + viewConfiguration.longPressTimeoutMillis
        var mode = Mode.PENDING
        var origin = down.position
        var fired = false; var zoom = 1f
        while (true) {
            val e = if (mode == Mode.PENDING && holdable) {
                val left = deadline - SystemClock.uptimeMillis()
                if (left <= 0) null else withTimeoutOrNull(left) { awaitPointerEvent() }
            } else awaitPointerEvent()
            if (e == null) {
                s.pressed = null; s.press.to(0f)
                longPress(s, hit, down.position)
                // El resto del gesto ya no es del widget: al consumirlo antes que él recibe una cancelación y no un clic.
                if (taken) do { val r = awaitPointerEvent(PointerEventPass.Initial); r.changes.forEach { it.consume() } } while (r.changes.any { it.pressed })
                return@awaitEachGesture
            }
            val c: PointerInputChange = e.changes.firstOrNull { it.id == down.id } ?: break
            if (e.changes.count { it.pressed } >= 2) {
                zoom *= e.calculateZoom(); s.pressed = null; s.press.to(0f)
                e.changes.forEach { it.consume() }
                if (zoom < 0.82f) { s.haptic(HapticFeedbackConstants.LONG_PRESS); s.menuAt = Offset(g.w / 2, g.h * 0.55f); s.popupP.snap(0f); s.popupP.to(1f); return@awaitEachGesture }
                if (!c.pressed) break
                continue
            }
            vt.addPointerInputChange(c)
            if (c.changedToUp()) {
                val v = vt.calculateVelocity()
                val ms = c.uptimeMillis - down.uptimeMillis; val all = c.position - down.position
                when (mode) {
                    Mode.PENDING -> if (!taken && !c.isConsumed) tap(s, hit, c.position, lastTap, lastPos)
                    Mode.PAGE -> {
                        val vel = -flick(v.x, all.x, ms) / g.w
                        val pos = s.page.value
                        val t = when {
                            abs(vel) > 0.45f -> if (vel > 0) anchorPage + 1 else anchorPage - 1
                            else -> pos.roundToInt()
                        }.coerceIn(anchorPage - 1, anchorPage + 1)
                        s.goTo(t, vel)
                    }
                    Mode.DRAWER -> { val vel = -flick(v.y, all.y, ms) / (g.h * 0.6f); if (vel > 0.5f || (vel > -0.5f && s.drawer.value > 0.4f)) s.openDrawer(vel) else s.closeDrawer(vel) }
                    Mode.DOWN -> Unit
                }
                c.consume()
                break
            }
            if (!c.pressed) break
            val d = c.position - origin
            if (mode == Mode.PENDING) {
                if (c.isConsumed) break
                if (hypot(d.x, d.y) > slop || (moving && abs(d.x) > slop * 0.4f)) {
                    mode = if (abs(d.x) > abs(d.y)) Mode.PAGE else if (d.y < 0) Mode.DRAWER else Mode.DOWN
                    origin = c.position
                    if (mode == Mode.DRAWER && s.drawer.value <= 0.001f) s.drawerAt = c.position
                    s.pressed = null; s.press.to(0f)
                }
            } else when (mode) {
                Mode.PAGE -> {
                    val n = s.store.pageCount
                    var p = startPage - d.x / g.w
                    if (!(Prefs.pageLoop && n > 2)) { if (p < 0f) p *= 0.28f; if (p > n - 1f) p = n - 1f + (p - (n - 1f)) * 0.28f }
                    s.page.snap(p)
                }
                Mode.DRAWER -> s.dragDrawer(-d.y / (g.h * 0.6f))
                Mode.DOWN -> if (!fired && d.y > 40 * g.dp) {
                    fired = true; s.haptic(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE)
                    Actions.run(s.activity, Prefs.swipeDown) { s.openDrawer() }
                }
                else -> Unit
            }
            if (mode != Mode.PENDING) c.consume()
        }
        if (mode == Mode.PAGE && !s.page.running && s.page.value != s.page.value.roundToInt().toFloat()) s.goTo(s.page.value.roundToInt())
        if (mode == Mode.DRAWER && !s.drawer.running && s.drawer.value > 0f && s.drawer.value < 1f) s.closeDrawer()
        s.press.to(0f) { s.pressed = null }
    }
}

/** Con un cuadro largo en el medio, el medidor cree que el dedo se detuvo y da 0. En un gesto corto vale la velocidad promedio. */
private fun flick(v: Float, d: Float, ms: Long) = if (v == 0f && ms in 1..250) d * 1000f / ms else v

private fun tap(s: LauncherState, hit: HomeItem?, pos: Offset, lastTap: LongArray, lastPos: FloatArray) {
    when {
        hit == null -> {
            val now = SystemClock.uptimeMillis()
            if (now - lastTap[0] < 320 && hypot(pos.x - lastPos[0], pos.y - lastPos[1]) < 60 * s.geo.dp) { lastTap[0] = 0; Actions.run(s.activity, Prefs.doubleTap) { s.openDrawer() } }
            else { lastTap[0] = now; lastPos[0] = pos.x; lastPos[1] = pos.y; s.ripple(pos, 0.55f) }
        }
        hit.kind == Kind.APP -> s.open(hit.app!!, s.iconBounds(hit))
        hit.kind == Kind.FOLDER -> { s.haptic(HapticFeedbackConstants.VIRTUAL_KEY); s.openFolder(hit.id) }
    }
}

private fun longPress(s: LauncherState, hit: HomeItem?, pos: Offset) {
    s.haptic(HapticFeedbackConstants.LONG_PRESS)
    if (hit == null) { s.ripple(pos, 0.8f); s.menuAt = pos; s.popupP.snap(0f); s.popupP.to(1f, spring(0.72f, 480f, 0.0005f)); return }
    openItemMenu(s, hit, pos)
}

private fun openItemMenu(s: LauncherState, hit: HomeItem, pos: Offset) {
    val e = hit.app?.takeIf { it.shortcutId == null }?.let { s.repo.byKey[it.appKey] }
    val r = s.geo.rect(hit.page, hit.x, hit.y, hit.w, hit.h)
    val b = s.iconBounds(hit)
    s.armed = Armed(hit, e, pos, if (hit.kind == Kind.WIDGET) r.center else b.center, Source.HOME)
    s.openPopup(PopupUi(b, hit, e, Source.HOME))
}

@Composable
fun Workspace(s: LauncherState, pal: Palette) {
    val measurer = rememberTextMeasurer(256)
    val lastTap = remember { LongArray(1) }; val lastPos = remember { FloatArray(2) }
    Box(Modifier.fillMaxSize().homeGestures(s, lastTap, lastPos)) {
        // Destino del arrastre y contorno del dock
        Spacer(Modifier.fillMaxSize().drawBehind { drawDropHint(s, pal); if (Prefs.dockGlass) drawDock(s, pal) })
        val g = s.geo
        if (Prefs.glance) Glance(s, pal)
        for (item in s.store.items) key(item.id, item.page) {
            if (item.kind == Kind.WIDGET) WidgetItem(s, item) else IconItem(s, pal, item, measurer)
        }
        PageDots(s, pal)
        if (g.search) SearchBar(s, pal)
        if (s.drag != null) EdgeFlip(s)
    }
}

@Composable
private fun EdgeFlip(s: LauncherState) {
    val d = s.drag ?: return
    val g = s.geo
    val edge = when { d.zone != null || d.pos.y > g.dockY - 58 * g.dp -> 0; d.pos.x > g.w - 26 * g.dp -> 1; d.pos.x < 26 * g.dp -> -1; else -> 0 }
    LaunchedEffect(edge) {
        while (edge != 0) {
            kotlinx.coroutines.delay(620)
            val t = s.current + edge
            if (t in 0 until s.pages) s.goTo(t)
        }
    }
}

fun Modifier.at(r: Rect) = layout { m, _ ->
    val p = m.measure(Constraints.fixed(r.width.roundToInt().coerceAtLeast(0), r.height.roundToInt().coerceAtLeast(0)))
    layout(0, 0) { p.place(r.left.roundToInt(), r.top.roundToInt()) }
}

/** Dibuja [block] con la homografía del elemento ya aplicada. */
inline fun DrawScope.projected(s: LauncherState, t: Xform, left: Float, top: Float, w: Float, h: Float, px: Float, py: Float, m: Matrix, block: () -> Unit) {
    drawIntoCanvas { c ->
        val n = c.nativeCanvas
        if (t.isFlat) { block(); return@drawIntoCanvas }
        if (!s.camera.project(t, left, top, w, h, px, py, 0f, m)) return@drawIntoCanvas
        n.save(); n.concat(m)
        try { block() } finally { n.restore() }
    }
}

fun labelStyle(pal: Palette, scale: Float, home: Boolean) = TextStyle(
    color = if (home) pal.label else pal.onSurface, fontSize = (14 * scale).sp, fontFamily = PixelFont, textAlign = TextAlign.Center,
    shadow = if (home && pal.label == Color.White) Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 9f) else null
)

/** drawText sólo atenúa el relleno: la sombra hay que apagarla aparte o queda una mancha oscura. */
fun DrawScope.drawLabel(text: TextLayoutResult, at: Offset, alpha: Float) {
    if (alpha <= 0.01f) return
    val sh = text.layoutInput.style.shadow
    drawText(text, topLeft = at, alpha = alpha.coerceAtMost(1f), shadow = if (sh == null) Shadow.None else if (alpha > 0.99f) sh else sh.copy(color = sh.color.copy(alpha = sh.color.alpha * alpha * alpha)))
}

@Composable
private fun IconItem(s: LauncherState, pal: Palette, item: HomeItem, measurer: TextMeasurer) {
    val g = s.geo
    val r = g.rect(item.page, item.x, item.y)
    val left by animateFloatAsState(r.left, spring(0.75f, 420f), label = "x")
    val top by animateFloatAsState(r.top, spring(0.75f, 420f), label = "y")
    val label = if (item.kind == Kind.FOLDER) item.title else s.labelOf(item.app!!)
    if (item.app?.shortcutId != null) LaunchedEffect(item.app, s.labelTick) { s.repo.loadShortcut(item.app) }
    val showLabel = Prefs.labelsHome && item.page != DOCK
    val text: TextLayoutResult? = remember(label, showLabel, pal, Prefs.labelScale, r.width) {
        if (!showLabel || label.isEmpty()) null
        else measurer.measure(label, labelStyle(pal, Prefs.labelScale, true), TextOverflow.Ellipsis, maxLines = 1, softWrap = false,
            constraints = Constraints(minWidth = r.width.toInt(), maxWidth = r.width.toInt()))
    }
    val t = remember { Xform() }; val m = remember { Matrix() }
    val visible = item.page == DOCK || item.page == s.current
    val desc = label.ifEmpty { if (item.kind == Kind.FOLDER) "Carpeta" else "App" }
    Spacer(
        Modifier.at(r).then(
            if (visible && !s.overlayOpen) Modifier.semantics {
                contentDescription = desc; role = Role.Button
                onClick { tap(s, item, Offset.Zero, LongArray(1), FloatArray(2)); true }
                onLongClick { openItemMenu(s, item, s.iconBounds(item).center); s.armed = null; true }
            } else Modifier.clearAndSetSemantics { }
        ).drawBehind {
            if (s.drag?.item?.id == item.id && s.drag?.source == Source.HOME) return@drawBehind
            if (s.folderId == item.id && s.folderP.value > 0.02f) return@drawBehind
            val dx = left - r.left; val dy = top - r.top
            val rad = if (item.page == DOCK) g.dockR else g.iconR
            val cx = r.width / 2f; val cy = g.iconCy(r, item.page) - r.top
            s.transform(item.page, r.left + cx, r.top + cy, t, item.id)
            if (t.alpha <= 0.004f) return@drawBehind
            t.x += dx; t.y += dy
            if (s.pressed == "h${item.id}") { t.scale *= 1f - 0.10f * s.press.value; t.z -= s.press.value * 10f * g.dp }
            if (s.popup?.item?.id == item.id) t.scale *= 1f + 0.10f * s.popupP.value.coerceIn(0f, 1.2f)
            val merge = s.drag?.drop?.mergeWith == item.id
            drawTile(s, pal, item.app, item.children, item.kind == Kind.FOLDER, r.left, r.top, r.width, r.height, cx, cy, rad, t, merge, if (s.pressed == "h${item.id}") s.press.value else 0f)
            if (text != null) projected(s, t, r.left, r.top, r.width, r.height, cx, cy, m) {
                drawLabel(text, Offset(0f, cy + rad + 8.5f * g.dp), t.alpha * (1f - t.blur * 1.7f))
            }
        }
    )
}

private val folderMatrix = Matrix()

/** Ícono de app o carpeta, con su material, foco, encendido y punto de notificación. */
fun DrawScope.drawTile(
    s: LauncherState, pal: Palette, app: AppRef?, children: List<AppRef>, folder: Boolean,
    left: Float, top: Float, w: Float, h: Float, cx: Float, cy: Float, rad: Float, t: Xform, highlight: Boolean = false, press: Float = 0f, home: Boolean = true
) {
    val shape = if (home) Prefs.homeShape else Prefs.drawerShape
    val themed = if (home) Prefs.themedHome else Prefs.themedDrawer
    val mat = Prefs.material
    val back = s.backdrop
    // Sobre vidrio la tinta depende de lo que haya detrás, no del tema.
    val fg = when {
        mat == IconMaterial.GLASS && home -> if (s.barLum < 0.32f) 0xFFF6F6FC.toInt() else 0xFF2A2C38.toInt()
        mat == IconMaterial.AURA -> 0xFFF1F0FF.toInt()
        else -> pal.fg
    }
    drawIntoCanvas { c ->
        val n = c.nativeCanvas
        val cam = if (t.isFlat) null else s.camera
        if (highlight || folder) {
            n.save()
            if (cam == null || cam.project(t, left, top, w, h, cx, cy, 0f, folderMatrix)) {
                if (cam != null) n.concat(folderMatrix)
                val rr = rad * if (highlight) 1.22f else 1f
                n.translate(cx - rr, cy - rr)
                s.glass.draw(n, rr * 2, rr * 2, rr * folderCorner(shape), pal.glass, s.tilt.x, s.tilt.y, 1f, t.alpha * (1f - 0.6f * t.blur.coerceIn(0f, 1f)), back, left + cx - rr, top + cy - rr,
                    glow = (if (highlight) 1f else t.glow) * Prefs.glow, phase = 0.35f)
            }
            n.restore()
        }
        if (!folder) {
            val art = app?.let { if (it.shortcutId != null) s.repo.shortcutArt(it) else s.repo.art(it.appKey) } ?: return@drawIntoCanvas
            s.icons.draw(n, art, cx, cy, rad, shape, themed, mat, s.tilt.x, s.tilt.y, fg, pal.bg,
                if (themed) pal.accent else art.dominant, back, left, top, t, press, cam, left, top, w, h)
        } else {
            val mr = rad * 0.36f; val gap = rad * 0.41f
            children.take(4).forEachIndexed { i, ref ->
                val art = (if (ref.shortcutId != null) s.repo.shortcutArt(ref) else s.repo.art(ref.appKey)) ?: return@forEachIndexed
                val ox = if (i % 2 == 0) -gap else gap; val oy = if (i < 2) -gap else gap
                n.save()
                if (cam == null || cam.project(t, left, top, w, h, cx, cy, rad * 0.12f, folderMatrix)) {
                    if (cam != null) n.concat(folderMatrix)
                    s.icons.draw(n, art, cx + ox, cy + oy, mr, shape, themed, if (mat == IconMaterial.GLASS) IconMaterial.NEURAL else mat, s.tilt.x, s.tilt.y, if (mat == IconMaterial.GLASS) pal.fg else fg, pal.bg,
                        if (themed) pal.accent else art.dominant, null, left, top, t, press, shadow = Prefs.iconShadow * 0.5f)
                }
                n.restore()
            }
        }
        val count = if (folder) children.sumOf { NotificationDots.counts[it.pkg] ?: 0 } else app?.takeIf { it.shortcutId == null }?.let { NotificationDots.counts[it.pkg] } ?: 0
        if (count > 0) {
            n.save()
            if (cam == null || cam.project(t, left, top, w, h, cx, cy, rad * 0.15f, folderMatrix)) {
                if (cam != null) n.concat(folderMatrix)
                val dr = rad * 0.20f
                dotPaint.color = if (themed) pal.accent else pal.dot
                dotPaint.alpha = (t.alpha * 255).toInt()
                n.drawCircle(cx + rad * 0.80f, cy - rad * 0.80f, dr, dotPaint)
            }
            n.restore()
        }
    }
}

private val dotPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

fun folderCorner(s: com.damianrdev.sinapsis.data.IconShape) = when (s) {
    com.damianrdev.sinapsis.data.IconShape.ROUNDED -> 0.42f
    com.damianrdev.sinapsis.data.IconShape.SQUIRCLE, com.damianrdev.sinapsis.data.IconShape.ARCH -> 0.62f
    else -> 1f
}

@Composable
private fun WidgetItem(s: LauncherState, item: HomeItem) {
    val g = s.geo
    val r = g.rect(item.page, item.x, item.y, item.w, item.h)
    val view = remember(item.widgetId) { s.activity.widgets.view(item.widgetId) } ?: return
    LaunchedEffect(r.width, r.height) { s.activity.widgets.resize(item.widgetId, r.width / g.dp, r.height / g.dp) }
    val t = remember { Xform() }; val m = remember { Matrix() }
    val layer = rememberGraphicsLayer()
    // Las páginas están apiladas en el mismo lugar: las que no se ven se ubican fuera de pantalla para no
    // interceptar toques, y al dibujar se compensa el corrimiento.
    val shift = if (item.page == s.current) 0f else 4 * g.w
    AndroidView(
        factory = { (view.parent as? android.view.ViewGroup)?.removeView(view); view },
        modifier = Modifier.at(r.translate(shift, 0f)).drawWithContent {
            if (s.drag?.item?.id == item.id) return@drawWithContent
            s.transform(item.page, r.center.x, r.center.y, t, item.id)
            if (t.alpha <= 0.004f) return@drawWithContent
            if (s.popup?.item?.id == item.id) t.scale *= 1f + 0.03f * s.popupP.value.coerceIn(0f, 1.2f)
            t.x -= shift
            projected(s, t, r.left + shift, r.top, r.width, r.height, r.width / 2, r.height / 2, m) {
                if (t.alpha >= 0.996f && t.blur < 0.01f) drawContent()
                else {
                    // Mismo foco que los íconos, hecho por la GPU sobre la capa del widget.
                    layer.record { this@drawWithContent.drawContent() }
                    layer.alpha = t.alpha
                    val b = t.blur * 26f * g.dp
                    layer.renderEffect = if (b > 0.8f) BlurEffect(b, b, TileMode.Decal) else null
                    drawLayer(layer)
                }
            }
        }.clip(RoundedCornerShape(28.dp))
    )
}

@Composable
private fun PageDots(s: LauncherState, pal: Palette) {
    Spacer(Modifier.fillMaxSize().drawBehind {
        val g = s.geo; val n = s.pages
        if (n < 2) return@drawBehind
        val a = (1f - s.cover * 4f).coerceIn(0f, 1f) * (1f - s.launchP.value) * (1f - s.folderP.value.coerceIn(0f, 1f)) * (1f - s.undoP.value.coerceIn(0f, 1f))
        if (a <= 0f) return@drawBehind
        val gap = 13 * g.dp; val rad = 3.1f * g.dp
        var x = g.w / 2 - (n - 1) * gap / 2
        for (i in 0 until n) {
            // El punto activo se estira como una gota entre páginas.
            val k = (1f - abs(s.offsetOf(i))).coerceIn(0f, 1f)
            val wdt = rad * (2f + 3.2f * k)
            drawRoundRect(pal.label.copy(alpha = a * (0.42f + 0.58f * k)), Offset(x - wdt / 2, g.indicatorY - rad), androidx.compose.ui.geometry.Size(wdt, rad * 2), androidx.compose.ui.geometry.CornerRadius(rad))
            x += gap
        }
    })
}

private fun DrawScope.drawDock(s: LauncherState, pal: Palette) {
    val r = s.dockRect()
    val a = (1f - s.cover * 4.2f).coerceIn(0f, 1f) * (1f - s.launchP.value) * (1f - s.folderP.value.coerceIn(0f, 1f))
    drawIntoCanvas { c ->
        c.nativeCanvas.save(); c.nativeCanvas.translate(r.left, r.top)
        s.glass.draw(c.nativeCanvas, r.width, r.height, 34 * s.geo.dp, pal.glass, s.tilt.x, s.tilt.y, 0.9f, a, s.backdrop, r.left, r.top)
        c.nativeCanvas.restore()
    }
}

private fun DrawScope.drawDropHint(s: LauncherState, pal: Palette) {
    val d = s.drag ?: return
    val drop = d.drop ?: return
    if (drop.mergeWith >= 0 || !drop.valid) return
    val g = s.geo
    val r = g.rect(drop.page, drop.x, drop.y, d.item.w, d.item.h)
    val b = if (d.item.kind == Kind.WIDGET) r else Rect(Offset(r.center.x, g.iconCy(r, drop.page)), if (drop.page == DOCK) g.dockR else g.iconR)
    drawIntoCanvas { c ->
        c.nativeCanvas.save(); c.nativeCanvas.translate(b.left, b.top)
        s.glass.draw(c.nativeCanvas, b.width, b.height, if (d.item.kind == Kind.WIDGET) 28 * g.dp else b.width / 2 * folderCorner(Prefs.homeShape), pal.glass, s.tilt.x, s.tilt.y, 1f, 0.75f * s.lift.value.coerceIn(0f, 1f), s.backdrop, b.left, b.top, glow = Prefs.glow, phase = 0.35f)
        c.nativeCanvas.restore()
    }
}
