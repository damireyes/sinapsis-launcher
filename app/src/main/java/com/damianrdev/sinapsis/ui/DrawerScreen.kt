package com.damianrdev.sinapsis.ui

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.core.graphics.withTranslation
import com.damianrdev.sinapsis.fx.fireAt
import com.damianrdev.sinapsis.fx.cellHash
import com.damianrdev.sinapsis.fx.cells
import com.damianrdev.sinapsis.fx.content
import com.damianrdev.sinapsis.fx.gone
import com.damianrdev.sinapsis.fx.shift
import com.damianrdev.sinapsis.fx.apply
import com.damianrdev.sinapsis.data.DrawerFx
import com.damianrdev.sinapsis.data.EdgeFx
import com.damianrdev.sinapsis.fx.STAGGER_MAX
import com.damianrdev.sinapsis.fx.absorb
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.drawWithContent
import android.graphics.Matrix
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.Shop
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.damianrdev.sinapsis.data.AppEntry
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.fx.Xform
import com.damianrdev.sinapsis.fx.depart
import com.damianrdev.sinapsis.fx.smooth
import com.damianrdev.sinapsis.system.Actions
import kotlinx.coroutines.launch

@Composable
fun DrawerScreen(s: LauncherState, pal: Palette) {
    // Se compone recién cuando hace falta y queda en memoria: abrirlo no cuesta un cuadro largo.
    val shown by remember { derivedStateOf { s.drawer.value > 0.001f } }
    var warm by remember { mutableStateOf(false) }
    LaunchedEffect(s.repo.loaded) { if (s.repo.loaded) { kotlinx.coroutines.delay(700); warm = true } }
    if (!shown && !warm) return

    val g = s.geo
    val sheetH = g.h - g.sheetTop
    val grid = rememberLazyGridState()
    val focus = remember { FocusRequester() }
    val fm = LocalFocusManager.current
    val kb = LocalSoftwareKeyboardController.current
    val measurer = rememberTextMeasurer(400)
    val open by remember { derivedStateOf { s.drawer.target == 1f && s.drawer.value > 0.92f } }
    var sheet by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var gridTop by remember { mutableStateOf(0f) }
    val edges = remember(grid) { Edges(s, grid) }
    // La luz de los bordes acompaña el movimiento: con la lista quieta queda apenas insinuada.
    val stir = animateFloatAsState(if (grid.isScrollInProgress) 1f else 0.40f, tween(if (grid.isScrollInProgress) 140 else 700), label = "stir")

    LaunchedEffect(open) {
        if (open) { if (Prefs.drawerKeyboard && s.drag == null) { runCatching { focus.requestFocus() }; kb?.show() } }
        else { fm.clearFocus(); kb?.hide() }
    }
    LaunchedEffect(shown) { if (!shown) grid.scrollToItem(0) }
    LaunchedEffect(grid.isScrollInProgress) { if (grid.isScrollInProgress && s.query.isEmpty()) kb?.hide() }

    fun settle(v: Float) { val vel = -v / sheetH; if (vel < -0.6f || (vel < 0.6f && s.drawer.value < 0.72f)) s.closeDrawer(vel) else s.openDrawer(vel) }
    val nested = remember(sheetH) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (s.drawer.value >= 1f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                s.dragDrawer(s.drawer.value - available.y / sheetH); return Offset(0f, available.y)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                s.dragDrawer(s.drawer.value - available.y / sheetH); return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (s.drawer.value >= 0.999f) return Velocity.Zero
                settle(available.y); return available
            }
        }
    }

    val surface = MaterialTheme.colorScheme.surfaceContainer
    val onSurface = MaterialTheme.colorScheme.onSurface
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.at(Rect(0f, g.sheetTop, g.w, g.h)).graphicsLayer {
            val p = s.drawer.value
            translationY = s.drawerFx.shift(p, sheetH) + if (p <= s.drawerFx.gone) sheetH else 0f
        }.drawBehind {
            val frosted = s.ownBackground || Prefs.glassBlur > 0.01f
            val tint = surface.copy(alpha = if (frosted) Prefs.drawerOpacity else 0.97f).toArgb()
            drawIntoCanvas {
                val o = s.drawerPane(); val y = o.t - g.sheetTop - s.drawerFx.shift(s.drawer.value, sheetH)
                it.nativeCanvas.withTranslation(o.l, y) { s.glass.draw(this, o.r - o.l, o.b - o.t, o.radius, tint, s.tilt.x, s.tilt.y, 0.7f, o.alpha, s.backdrop, o.l, o.t) }
            }
        }.onGloballyPositioned { sheet = it }
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        Box(Modifier.fillMaxWidth().emerging(s).draggable(rememberDraggableState { s.dragDrawer(s.drawer.value - it / sheetH) }, Orientation.Vertical, onDragStopped = { settle(it) })) {
            Box(Modifier.padding(top = 16.dp).size(32.dp, 4.dp).align(Alignment.TopCenter).background(onSurface.copy(alpha = 0.8f), CircleShape))
            Row(Modifier.padding(start = 24.dp, end = 12.dp, top = 38.dp).fillMaxWidth().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, Modifier.size(30.dp).padding(2.dp), dim)
                Box(Modifier.weight(1f).padding(horizontal = 16.dp), Alignment.CenterStart) {
                    if (s.query.isEmpty()) Text("Búsqueda web y más", color = onSurface.copy(alpha = 0.9f), fontSize = 18.sp, fontFamily = PixelFont)
                    BasicTextField(
                        s.query, { s.query = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = onSurface, fontSize = 18.sp), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onGo = {
                            val q = s.query.trim()
                            if (q.isNotEmpty()) s.repo.search(q).firstOrNull()?.let { s.open(it, Rect(Offset(g.w / 2, g.h * 0.3f), g.iconR)) } ?: Actions.webSearch(s.activity, q)
                        })
                    )
                }
                if (s.query.isNotEmpty()) BarButton(Icons.Rounded.Close, "Borrar", onSurface) { s.query = "" }
                else { BarButton(Icons.Rounded.Mic, "Búsqueda por voz", onSurface) { Actions.voice(s.activity) }; BarButton(Icons.Outlined.CenterFocusWeak, "Búsqueda con cámara", onSurface) { Actions.lens(s.activity) } }
            }
        }
        val hidden = Prefs.hidden
        val apps = remember(s.repo.apps, hidden) { val h = Prefs.hiddenSet; s.repo.apps.filter { it.key !in h } }
        val sug = remember(s.repo.apps, s.repo.suggestionsVersion, hidden, Prefs.drawerColumns, shown) { s.repo.suggested(Prefs.drawerColumns) }
        val results = remember(s.query, s.repo.apps, hidden) { if (s.query.isBlank()) null else s.repo.search(s.query) }
        val insets = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
        // Abajo se absorben antes de la barra de gestos, o del teclado si está abierto.
        SideEffect { edges.top = g.sheetTop + gridTop; edges.bottom = g.h - (insets.value + 2f) * g.dp }
        val rest = (cellH(g) - cellR(g)) / g.dp - 12f
        Box(Modifier.fillMaxSize().onGloballyPositioned { c -> sheet?.let { gridTop = it.localPositionOf(c, Offset.Zero).y } }
            .drawWithContent { impulses(s, grid, gridTop); drawContent(); edgeLights(s, edges, stir.value) }) {
            LazyVerticalGrid(
                GridCells.Fixed(Prefs.drawerColumns), Modifier.fillMaxSize().nestedScroll(nested), grid,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = insets + maxOf(24f, edges.zone * STAGGER_MAX / g.dp + 2f - rest).dp)
            ) {
                if (results != null) {
                    items(results, { "r" + it.key }) { DrawerIcon(s, pal, it, measurer, { sheet }, edges) }
                    item("web", { GridItemSpan(maxLineSpan) }) { SearchAction(s, Icons.Rounded.Search, "Buscar “${s.query.trim()}” en la web") { Actions.webSearch(s.activity, s.query.trim()) } }
                    item("store", { GridItemSpan(maxLineSpan) }) { SearchAction(s, Icons.Outlined.Shop, "Buscar en Play Store") { Actions.storeSearch(s.activity, s.query.trim()) } }
                } else {
                    if (Prefs.suggestions) {
                        items(sug, { "s" + it.key }) { DrawerIcon(s, pal, it, measurer, { sheet }, edges) }
                        item("h", { GridItemSpan(maxLineSpan) }) {
                            Text("Todas las apps", Modifier.emerging(s).fading(edges).padding(vertical = 14.dp), color = onSurface, fontSize = 15.sp, fontFamily = PixelFont, textAlign = TextAlign.Center)
                        }
                    }
                    items(apps, { it.key }) { DrawerIcon(s, pal, it, measurer, { sheet }, edges) }
                }
            }
            if (results == null && apps.size > 24) FastScroller(s, apps, grid, if (Prefs.suggestions) sug.size + 1 else 0, Modifier.align(Alignment.CenterEnd).emerging(s))
        }
    }
}

/** Lo que no es ícono aparece con la hoja cuando el efecto la revela en su lugar. */
private fun Modifier.emerging(s: LauncherState) = graphicsLayer { alpha = s.drawerFx.content(s.drawer.value) }

/** Los dos bordes que absorben apps, en coordenadas de pantalla con el cajón abierto. */
@Stable
private class Edges(val s: LauncherState, val grid: LazyGridState) {
    var top by mutableFloatStateOf(0f)
    var bottom by mutableFloatStateOf(0f)
    /** Desde qué distancia empieza a actuar. */
    val zone get() = (60f + 90f * Prefs.drawerCurve) * s.geo.dp
    /** Con la lista al principio, la primera fila ya está cerca del borde pero tiene que verse entera. */
    fun gate() = if (grid.firstVisibleItemIndex > 0) 1f else smooth(0f, 8 * s.geo.dp + centerY(s.geo), grid.firstVisibleItemScrollOffset.toFloat())
}

/** Los textos se apagan en la misma zona que los íconos. */
@Composable
private fun Modifier.fading(e: Edges): Modifier {
    var y by remember { mutableFloatStateOf(0f) }; var h by remember { mutableFloatStateOf(0f) }
    return onGloballyPositioned { y = it.localToWindow(Offset.Zero).y; h = it.size.height.toFloat() }.graphicsLayer {
        if (e.s.drawer.value < 1f) return@graphicsLayer
        val c = y + h / 2; val z = e.zone * 0.8f
        fun near(fx: EdgeFx, d: Float) = if (fx == EdgeFx.PIXEL) 0f else smooth(0.15f, 0.85f, 1f - d / z)
        alpha *= 1f - maxOf(near(e.s.edgeTop, c - e.top) * e.gate(), near(e.s.edgeBottom, e.bottom - c))
    }
}

/** La luz de cada borde, encendida por las apps que está absorbiendo. */
private fun DrawScope.edgeLights(s: LauncherState, e: Edges, stir: Float) {
    val g = s.geo; val open = smooth(0.70f, 1f, s.drawer.value) * (1f - s.launchP.value); val glow = (Prefs.glow * 1.6f).coerceAtMost(1f) * open
    if (glow <= 0.01f) return
    val cw = cellW(g); val r = cellR(g); val cols = Prefs.drawerColumns; val info = e.grid.layoutInfo; val h = e.bottom - e.top; val gate = e.gate()
    for (side in SIDES) {
        val fx = if (side < 0f) s.edgeTop else s.edgeBottom
        if (fx == EdgeFx.PIXEL || fx == EdgeFx.FOG) continue
        val line = if (side < 0f) 0f else h; val hold = if (side < 0f) gate else 1f
        s.edgeLight.clear()
        for (i in info.visibleItemsInfo) {
            if (i.size.width > cw * 1.5f) continue
            val x = 12 * g.dp + (i.column + 0.5f) * cw; val y = i.offset.y - info.viewportStartOffset + centerY(g)
            val d = (line - y) * side
            s.edgeLight.add(fx, d, r, e.zone, hold, x, i.column, cols, cw, g.w)
            if (fx == EdgeFx.SYNAPSE) s.edgeLight.impulse(this, d, e.zone, hold, side, x, line, i.column, cols, cw, g.dp, glow)
        }
        // Donde la luz sostiene la forma (la película de Gota, el foco de Embudo) no baja tanto al frenar.
        val f = if (fx == EdgeFx.LIQUID || fx == EdgeFx.FUNNEL) maxOf(stir, 0.70f) else stir
        drawIntoCanvas { s.edgeLight.draw(it.nativeCanvas, fx, line, side, g.w, g.dp, glow * f * (if (side < 0f) 0.25f + 0.75f * gate else 1f), cols) }
    }
}
private val SIDES = floatArrayOf(-1f, 1f)

private fun centerY(g: Geometry) = cellR(g) + 12 * g.dp
private fun cellW(g: Geometry) = (g.w - 24 * g.dp) / Prefs.drawerColumns
private fun cellR(g: Geometry) = minOf(29.5f * g.dp * Prefs.iconScale, cellW(g) * 0.42f)
private fun cellH(g: Geometry) = (if (Prefs.labelsDrawer) 58f else 26f) * g.dp + 2f * cellR(g)

/** Sinapsis: el impulso sale de una app ya encendida, recorre un hilo curvo y enciende a la vecina. */
private fun DrawScope.impulses(s: LauncherState, grid: LazyGridState, gridTop: Float) {
    if (s.drawerFx != DrawerFx.SYNAPSE) return
    val p = s.drawer.value; if (p <= 0.02f || p >= 0.99f) return
    val force = (Prefs.glow * 1.5f).coerceAtMost(1f); if (force <= 0.01f) return
    val g = s.geo; val cw = cellW(g); val ch = cellH(g); val at = s.drawerAt
    val top = g.sheetTop + gridTop + s.drawerFx.shift(p, g.h - g.sheetTop)
    val info = grid.layoutInfo
    val hues = arrayOf(Color(s.energy.a), Color(s.energy.b), Color(s.energy.c))
    // Las filas de apps, sin el título que las separa: el hilo tiene que llegar a la vecina de verdad.
    val rows = info.visibleItemsInfo.filter { it.size.width <= cw * 1.5f }.map { it.offset.y }.distinct()
    for (i in info.visibleItemsInfo) {
        if (i.size.width > cw * 1.5f) continue
        val x = 12 * g.dp + (i.column + 0.5f) * cw; val y = i.offset.y - info.viewportStartOffset + cellR(g) + 12 * g.dp
        val c = cells(x - at.x, cw); val r = cells(g.sheetTop + gridTop + y - at.y, ch); val h = cellHash(c, r)
        val fire = fireAt(c, r); val head = ((p - fire + 0.13f) / 0.16f).coerceIn(0f, 1f); val fade = (1f - smooth(fire + 0.05f, fire + 0.24f, p)) * force
        if (head <= 0f || fade <= 0.01f) continue
        var fx = x; var fy = y
        if (c == 0 && r == 0) { fx = at.x; fy = at.y - top } else {
            if (c != 0 && (r == 0 || h < 0.35f || h > 0.65f)) fx -= if (c > 0) cw else -cw
            if (r != 0 && (c == 0 || h >= 0.35f)) fy += (rows.getOrNull(rows.indexOf(i.offset.y) + if (r > 0) -1 else 1)?.minus(i.offset.y))?.toFloat() ?: if (r > 0) -ch else ch
        }
        val bow = (h - 0.5f) * 0.9f; val mx = (fx + x) / 2 - (y - fy) * bow; val my = (fy + y) / 2 + (x - fx) * bow
        fun at(t: Float) = Offset((1 - t) * (1 - t) * fx + 2 * t * (1 - t) * mx + t * t * x, (1 - t) * (1 - t) * fy + 2 * t * (1 - t) * my + t * t * y)
        val hue = hues[(h * 2.99f).toInt()]; val n = 9
        var a = at(0f)
        for (j in 1..n) {
            val f = j / n.toFloat(); val b = at(f * head); val k = (0.10f + 0.90f * f * f) * fade
            drawLine(hue.copy(alpha = k * 0.22f), a, b, 7 * g.dp)
            drawLine(hue.copy(alpha = k), a, b, 1.7f * g.dp)
            a = b
        }
        if (head < 1f) { drawCircle(hue.copy(alpha = 0.35f * fade), 7 * g.dp, a); drawCircle(Color.White.copy(alpha = fade), 2.4f * g.dp, a) }
    }
}

@Composable
private fun SearchAction(s: LauncherState, icon: ImageVector, text: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.emerging(s).padding(horizontal = 6.dp, vertical = 3.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surfaceBright.copy(alpha = 0.55f)).clickable(onClick = onClick).padding(18.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c.primary); Spacer(Modifier.width(16.dp)); Text(text, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DrawerIcon(s: LauncherState, pal: Palette, e: AppEntry, measurer: TextMeasurer, sheet: () -> LayoutCoordinates?, edges: Edges) {
    val g = s.geo
    val cellW = cellW(g); val rad = cellR(g); val cellH = cellH(g)
    val text = remember(e.label, pal, Prefs.labelScale, cellW, Prefs.labelsDrawer) {
        if (!Prefs.labelsDrawer) null
        else measurer.measure(e.label, labelStyle(pal, Prefs.labelScale, false), TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints.fixedWidth((cellW - 6 * g.dp).toInt()))
    }
    var rel by remember { mutableStateOf(Offset(0f, -9999f)) }
    var press by remember { mutableStateOf(false) }
    val t = remember { Xform() }; val m = remember { Matrix() }
    fun top() = g.sheetTop + rel.y + s.drawerFx.shift(s.drawer.value, g.h - g.sheetTop)
    val cyLocal = rad + 12 * g.dp
    val taken = remember { FloatArray(1) }
    fun seen() = (s.drawer.value >= 1f || t.alpha > 0.3f) && taken[0] < 0.85f
    fun bounds() = Rect(Offset(rel.x + cellW / 2, top() + cyLocal), rad)
    Spacer(
        Modifier.fillMaxWidth().height((cellH / g.dp).dp).onGloballyPositioned { c -> sheet()?.takeIf { it.isAttached }?.let { rel = it.localPositionOf(c, Offset.Zero) } }
            .semantics { contentDescription = e.label; role = Role.Button; onClick { s.open(e, bounds()); true } }
            .pointerInput(e.key) {
                detectTapGestures(
                    onPress = { press = true; tryAwaitRelease(); press = false },
                    onLongPress = { o ->
                        if (!seen()) return@detectTapGestures
                        s.haptic(HapticFeedbackConstants.LONG_PRESS)
                        val b = bounds()
                        s.armed = Armed(s.store.newDragItem(e.ref), e, Offset(rel.x, top()) + o, b.center, Source.DRAWER)
                        s.openPopup(PopupUi(b, null, e, Source.DRAWER))
                    },
                    // A medio abrir o cerrar, o ya absorbidas por un borde, puede haber apps que no se ven: tocarlas a ciegas no hace nada.
                    onTap = { if (seen()) s.open(e, bounds()) }
                )
            }
            .drawBehind {
                if (s.drag?.source == Source.DRAWER && s.drag?.entry?.key == e.key) return@drawBehind
                val p = s.drawer.value
                val cx = size.width / 2
                val yRest = g.sheetTop + rel.y + cyLocal
                val yAbs = top() + cyLocal
                t.reset()
                s.drawerFx.apply(p, rel.x + cx, yRest, s.drawerAt.x, s.drawerAt.y, g.w, g.h, cellW, cellH, g.dp, t)
                // En los bordes de la lista las apps son absorbidas, cada columna a su tiempo.
                val col = ((rel.x + cx - 12 * g.dp) / cellW).toInt(); val dt = yRest - edges.top; val db = edges.bottom - yRest
                val k = if (dt < db) s.edgeTop.absorb(dt, rad, edges.zone, edges.gate(), -1f, rel.x + cx, col, g.w, t) else s.edgeBottom.absorb(db, rad, edges.zone, 1f, 1f, rel.x + cx, col, g.w, t)
                taken[0] = k
                val lx = s.launchP.value
                if (lx > 0f) depart(lx, rel.x + cx - s.launchAt.x, yAbs - s.launchAt.y, g.w, g.h, t)
                val tx = s.tilt.x; val ty = s.tilt.y
                if (tx != 0f || ty != 0f) { t.ry += tx * 0.07f; t.rx -= ty * 0.07f }
                if (press) { t.scale *= 0.92f; t.z -= 6 * g.dp }
                if (t.alpha <= 0.004f) return@drawBehind
                drawTile(s, pal, e.ref, emptyList(), false, rel.x, yAbs - cyLocal, size.width, size.height, cx, cyLocal, rad, t, home = false)
                if (text != null) projected(s, t, rel.x, yAbs - cyLocal, size.width, size.height, cx, cyLocal, m) {
                    drawLabel(text, Offset(3 * g.dp, cyLocal + rad + 8.5f * g.dp), t.alpha * (1f - t.blur * 1.5f) * (1f - smooth(0.05f, 0.60f, k)))
                }
            }
    )
}

@Composable
private fun FastScroller(s: LauncherState, apps: List<AppEntry>, grid: androidx.compose.foundation.lazy.grid.LazyGridState, header: Int, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    var letter by remember { mutableStateOf<String?>(null) }
    var y by remember { mutableStateOf(0f) }
    val c = MaterialTheme.colorScheme
    Box(modifier.fillMaxHeight(0.86f).width(96.dp)) {
        Canvas(Modifier.align(Alignment.TopEnd).fillMaxHeight().width(26.dp).pointerInput(apps, header) {
            awaitEachGesture {
                val d = awaitFirstDown(); d.consume()
                fun go(py: Float) {
                    y = py.coerceIn(0f, size.height.toFloat())
                    val i = ((y / size.height) * (apps.size - 1)).toInt().coerceIn(0, apps.size - 1)
                    val l = apps[i].searchKey.firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"
                    if (l != letter) { letter = l; s.haptic(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK) }
                    scope.launch { grid.scrollToItem(i + header) }
                }
                go(d.position.y)
                while (true) {
                    val e = awaitPointerEvent(); val ch = e.changes.first()
                    if (!ch.pressed) break
                    go(ch.position.y); ch.consume()
                }
                letter = null
            }
        }) {
            val f = grid.firstVisibleItemIndex.toFloat() / (apps.size + header).coerceAtLeast(1)
            val th = 36.dp.toPx(); val py = if (letter != null) y - th / 2 else f * (size.height - th)
            val w = if (letter != null) 7.dp.toPx() else 4.dp.toPx()
            drawRoundRect(c.primary.copy(alpha = if (letter != null) 1f else 0.55f), Offset(size.width - w - 3.dp.toPx(), py.coerceIn(0f, size.height - th)), androidx.compose.ui.geometry.Size(w, th), androidx.compose.ui.geometry.CornerRadius(w))
        }
        letter?.let {
            Box(Modifier.graphicsLayer { translationY = (y - 28.dp.toPx()).coerceAtLeast(0f) }.size(56.dp).background(c.primaryContainer, CircleShape), Alignment.Center) {
                Text(it, color = c.onPrimaryContainer, fontSize = 26.sp, fontFamily = PixelFont)
            }
        }
    }
}
