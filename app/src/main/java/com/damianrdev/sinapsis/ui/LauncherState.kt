package com.damianrdev.sinapsis.ui

import android.os.UserHandle
import android.content.ComponentName
import com.damianrdev.sinapsis.fx.focusReach
import com.damianrdev.sinapsis.fx.slides
import com.damianrdev.sinapsis.fx.shift
import com.damianrdev.sinapsis.fx.pane
import com.damianrdev.sinapsis.fx.Pane
import com.damianrdev.sinapsis.data.DrawerFx
import com.damianrdev.sinapsis.data.EdgeFx
import android.annotation.SuppressLint
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Process
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.core.graphics.ColorUtils
import com.damianrdev.sinapsis.LauncherApp
import com.damianrdev.sinapsis.data.AppEntry
import com.damianrdev.sinapsis.data.AppRef
import com.damianrdev.sinapsis.data.Background
import com.damianrdev.sinapsis.data.DOCK
import com.damianrdev.sinapsis.data.HomeItem
import com.damianrdev.sinapsis.data.Kind
import com.damianrdev.sinapsis.data.PageFx
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.fx.Backdrop
import com.damianrdev.sinapsis.fx.Camera3D
import com.damianrdev.sinapsis.fx.EnergyColors
import com.damianrdev.sinapsis.fx.EdgeLight
import com.damianrdev.sinapsis.fx.GlassPainter
import com.damianrdev.sinapsis.fx.IconPainter
import com.damianrdev.sinapsis.fx.Shockwave
import com.damianrdev.sinapsis.fx.Tilt
import com.damianrdev.sinapsis.fx.Xform
import com.damianrdev.sinapsis.fx.apply
import com.damianrdev.sinapsis.fx.arrive
import com.damianrdev.sinapsis.fx.depart
import com.damianrdev.sinapsis.fx.frontX
import com.damianrdev.sinapsis.system.ReturnToIcon
import com.damianrdev.sinapsis.fx.smooth
import com.damianrdev.sinapsis.gl.SceneInput
import com.damianrdev.sinapsis.gl.Frost
import com.damianrdev.sinapsis.gl.SceneView
import com.damianrdev.sinapsis.gl.WallpaperSource
import com.damianrdev.sinapsis.system.WallpaperMotion
import com.damianrdev.sinapsis.system.Actions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

enum class Source { HOME, DRAWER, FOLDER }

data class PopupUi(val anchor: Rect, val item: HomeItem?, val entry: AppEntry?, val source: Source, val folderId: Long = -1)
data class Armed(val item: HomeItem, val entry: AppEntry?, val start: Offset, val center: Offset, val source: Source, val folderId: Long = -1)
data class Drop(val page: Int, val x: Int, val y: Int, val mergeWith: Long = -1, val valid: Boolean = true)
enum class Zone { REMOVE, UNINSTALL }
data class DragUi(val item: HomeItem, val entry: AppEntry?, val pos: Offset, val grab: Offset, val source: Source, val folderId: Long, val drop: Drop?, val zone: Zone?)
enum class Sheet { WIDGETS, WELCOME }

private const val LEAD = 110L

class LauncherState(val activity: LauncherActivity, val scene: SceneView, val scope: CoroutineScope) {
    val app = activity.application as LauncherApp
    val repo = app.apps
    val store = app.home
    val wallpaper = WallpaperSource(activity)
    val wallpaperMotion = WallpaperMotion(activity)
    val tilt = Tilt(activity)
    val camera = Camera3D()
    val energy = EnergyColors()
    val icons = IconPainter(energy)
    val glass = GlassPainter(energy)
    val edgeLight = EdgeLight(energy)
    val shock = Shockwave()
    private val backdropData = Backdrop()
    private var backdropVersion by mutableIntStateOf(0)

    var geo by mutableStateOf(Geometry()); private set
    val page = Anim(scope, 0f)
    val drawer = Anim(scope, 0f)
    val arrive = Anim(scope, 1f)
    val launchP = Anim(scope, 0f)
    var launchAt = Offset.Zero
    val shockP = Anim(scope, 1f)
    var shockAt by mutableStateOf(Offset.Zero)
    /** 0..1: energía recorriendo el contorno de la barra de búsqueda. 1 = en reposo. */
    val pulse = Anim(scope, 1f)
    /** 0..1: la app que se deja vuelve a su ícono y la luz se cierra sobre él. 1 = en reposo. */
    val landP = Anim(scope, 1f)
    private var landAt = Offset.Zero
    private var landId = -1L
    private var launchColor = 0xFFFFFFFF.toInt()
    val press = Anim(scope, 0f)
    var pressed by mutableStateOf<String?>(null)

    var folderId by mutableStateOf<Long?>(null)
    val folderP = Anim(scope, 0f)
    var popup by mutableStateOf<PopupUi?>(null)
    val popupP = Anim(scope, 0f)
    var menuAt by mutableStateOf<Offset?>(null)
    var armed: Armed? = null
    var drag by mutableStateOf<DragUi?>(null)
    val lift = Anim(scope, 0f)
    var settle by mutableStateOf<Pair<Long, Offset>?>(null)
    val settleP = Anim(scope, 0f)
    var resizing by mutableStateOf<Long?>(null)
    var undo by mutableStateOf<Undo?>(null); private set
    val undoP = Anim(scope, 0f)
    var sheet by mutableStateOf<Sheet?>(null); private set
    /** 0..1: cuánto tapa el inicio una hoja (bienvenida o selector de widgets). */
    val sheetP = Anim(scope, 0f)
    fun showSheet(v: Sheet?, animate: Boolean = true) { sheet = v; val t = if (v == null) 0f else 1f; if (animate) sheetP.to(t, spring(0.9f, 340f, 0.0005f)) else sheetP.snap(t) }
    /** El inicio retrocede igual ante el cajón que ante una hoja. */
    val cover get() = maxOf(drawer.value, sheetP.value)
    var editing by mutableStateOf<AppEntry?>(null)
    var query by mutableStateOf("")
    var darkText by mutableStateOf(false)
    /** Luminancia aproximada (0..1) detrás de la barra de búsqueda, para elegir tinta clara u oscura. */
    var barLum by mutableStateOf(0.3f); private set
    var labelTick by mutableIntStateOf(0)
    var folderRect by mutableStateOf<Rect?>(null)
    var popupRect by mutableStateOf<Rect?>(null)
    var view: View? = null

    val pages get() = store.pageCount + if (drag != null) 1 else 0
    private val currentState = derivedStateOf { wrap(page.target.roundToInt()) }
    val current get() = currentState.value
    private val loops get() = Prefs.pageLoop && drag == null && store.pageCount > 2
    private val overlayState = derivedStateOf { drawer.value > 0.01f || folderId != null || popup != null || menuAt != null || sheet != null || editing != null }
    val overlayOpen get() = overlayState.value

    private fun wrap(p: Int): Int = if (loops) Math.floorMod(p, store.pageCount) else p.coerceIn(0, (pages - 1).coerceAtLeast(0))
    fun offsetOf(p: Int): Float {
        if (!loops) return p - page.value
        val n = store.pageCount.toFloat()
        val o = p - page.value
        return o - n * floor(o / n + 0.5f)
    }

    fun updateGeometry(g: Geometry) { if (g != geo) { geo = g; camera.set(g.w, g.h) } }

    fun haptic(c: Int) { if (Prefs.haptics) view?.performHapticFeedback(if (Build.VERSION.SDK_INT >= 34) c else before34(c)) }

    /** Los toques finos llegaron en Android 14; antes el sistema los ignora y no se sentiría nada. */
    @SuppressLint("InlinedApi")
    private fun before34(c: Int) = when (c) {
        HapticFeedbackConstants.SEGMENT_TICK, HapticFeedbackConstants.SEGMENT_FREQUENT_TICK -> HapticFeedbackConstants.CLOCK_TICK
        HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE, HapticFeedbackConstants.DRAG_START -> HapticFeedbackConstants.CONTEXT_CLICK
        else -> c
    }

    // ---- Fondo refractable ----

    val backdrop: Backdrop? get() { backdropVersion; return backdropData.takeIf { it.shader != null } }
    val ownBackground: Boolean get() = when (Prefs.background) {
        Background.SYSTEM, Background.SYSTEM_3D -> false
        Background.PHOTO -> photoReady
        else -> true
    }
    var photoReady by mutableStateOf(false); private set

    fun onBackdrop(b: Bitmap) {
        if (!ownBackground) return
        backdropData.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
        backdropData.sx = b.width / geo.w; backdropData.sy = b.height / geo.h
        backdropVersion++
        val y = (geo.searchRect.center.y * backdropData.sy).toInt().coerceIn(0, b.height - 1)
        var l = 0f
        for (i in 1..8) l += ColorUtils.calculateLuminance(b.getPixel(b.width * i / 9, y)).toFloat() / 8f
        if (abs(l - barLum) > 0.06f) barLum = l
    }

    private var bgJob: Job? = null
    fun refreshBackground() {
        val mode = Prefs.background
        bgJob?.cancel()
        bgJob = scope.launch {
            val photo = wallpaper.load(mode, geo.h.toInt().coerceAtLeast(1000))
            photoReady = photo != null
            scene.input.background = mode
            scene.setPhoto(photo)
            scene.input.wantBackdrop = ownBackground
            if (!ownBackground) { backdropData.shader = null; backdropVersion++ }
            refreshColors()
            scene.wake(600)
        }
    }

    /** Lo fija la composición: los fondos en tiempo real tienen versión clara y oscura. */
    var light = false

    fun refreshColors(colors: WallpaperColors? = WallpaperManager.getInstance(activity).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)) {
        val procedural = Prefs.background.ordinal >= Background.AURA.ordinal
        if (!ownBackground) barLum = colors?.primaryColor?.luminance() ?: 0.3f
        darkText = if (procedural) light else (colors?.colorHints ?: 0) and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        energy.resolve(activity, Prefs.energy)
        val base = EnergyColors.tone(energy.b, 0f, 0f, if (light) 0.975f else 0.030f)
        scene.input.palette = intArrayOf(base, energy.a, energy.b, energy.c)
        scene.input.light = light
        scene.wake()
    }

    /** Traduce el momento de cada animación a posición y fuerza de la luz. */
    fun feed(i: SceneInput) {
        i.glow = Prefs.glow
        val f = page.value - floor(page.value)
        val on = smooth(0f, 0.10f, f) * (1f - smooth(0.90f, 1f, f)) * (1f - (cover * 3f).coerceIn(0f, 1f))
        i.frontX = frontX(f); i.frontA = if (Prefs.pageFx == PageFx.FLOW) on else 0f
        i.core = if (Prefs.pageFx == PageFx.BLOOM) on * smooth(0.10f, 0.48f, f) * (1f - smooth(0.52f, 0.88f, f)) else 0f
        val d = drawer.value
        val fx = drawerFx; val lit = smooth(0f, 0.07f, d) * (1f - smooth(0.62f, 0.98f, d))
        i.sheetY = geo.sheetTop + fx.shift(d, geo.h - geo.sheetTop); i.sheetA = if (fx == DrawerFx.TIDE) lit else 0f
        i.paneA = if (fx == DrawerFx.BLOOM) lit else 0f
        if (i.paneA > 0f) drawerPane().let { i.pane[0] = it.l; i.pane[1] = it.t; i.pane[2] = it.r; i.pane[3] = it.b; i.pane[4] = it.radius }
        i.streamP = d; i.streamA = if (fx == DrawerFx.STREAM) lit else 0f
        val l = shockP.value
        i.bloomX = shockAt.x; i.bloomY = shockAt.y; i.bloomP = 1f - (1f - l) * (1f - l); i.bloomColor = launchColor
        i.bloomA = if (l >= 1f) 0f else smooth(0f, 0.05f, l) * (1f - smooth(0.5f, 1f, l)); i.bloomDir = 1f
        val b = landP.value
        if (l >= 1f && b < 1f) {
            // La luz viaja al revés que al abrir: se cierra sobre el ícono junto con la ventana.
            i.bloomX = landAt.x; i.bloomY = landAt.y; i.bloomP = 0.30f * (1f - b) * (1f - b); i.bloomDir = -1f
            i.bloomA = smooth(0.10f, 0.40f, b) * (1f - smooth(0.66f, 1f, b)) * 0.8f
        }
        // El mismo aro sirve al cajón cuando no se está abriendo una app.
        if (l >= 1f && d > 0f && d < 1f) {
            if (fx == DrawerFx.FOCUS) {
                i.bloomX = geo.w / 2f; i.bloomY = geo.h / 2f; i.bloomP = focusReach(d); i.bloomDir = -1f; i.bloomColor = energy.b
                i.bloomA = smooth(0f, 0.12f, d) * (1f - smooth(0.42f, 0.60f, d))
            } else if (fx == DrawerFx.SYNAPSE) {
                i.bloomX = drawerAt.x; i.bloomY = drawerAt.y; i.bloomP = (d * 1.15f).coerceAtMost(1f); i.bloomColor = energy.a
                i.bloomA = smooth(0f, 0.05f, d) * (1f - smooth(0.35f, 0.80f, d)) * 0.55f
            }
        }
    }

    // ---- Transformación común a todo lo que vive en el inicio ----

    fun transform(p: Int, cx: Float, cy: Float, t: Xform, id: Long = -1): Xform {
        t.reset()
        val g = geo
        val px = cx - g.w / 2f; val py = cy - g.h / 2f
        if (p != DOCK) {
            Prefs.pageFx.apply(offsetOf(p), px, py, g.w, g.h, t)
            if (t.alpha <= 0.004f) return t
        }
        val d = cover
        if (d > 0f) {
            // El inicio se aleja y pierde foco. El dock se va antes porque la hoja lo alcanza primero.
            t.z -= d * g.h * 0.24f; t.y -= d * g.h * 0.045f
            t.blur = maxOf(t.blur, smooth(0f, 0.42f, d))
            t.alpha *= (1f - d * if (p == DOCK) 4.2f else 2.3f).coerceIn(0f, 1f)
        }
        arrive(arrive.value, g.h, t)
        depart(launchP.value, cx - launchAt.x, cy - launchAt.y, g.w, g.h, t)
        if (id == landId && landP.value < 1f) { val hit = 1f - (abs(landP.value - 0.62f) / 0.30f).coerceAtMost(1f); val k = hit * hit * (3 - 2 * hit); t.glow = maxOf(t.glow, k * 0.9f); t.scale *= 1f + 0.07f * k }
        val f = folderP.value
        if (f > 0f) { t.z -= f * g.h * 0.10f; t.blur = maxOf(t.blur, f.coerceAtMost(1f)); t.alpha *= 1f - smooth(0.05f, 0.75f, f) }
        val tx = tilt.x; val ty = tilt.y
        if (tx != 0f || ty != 0f) {
            t.x += tx * 9f * g.dp; t.y += ty * 9f * g.dp
            t.ry += tx * 0.08f; t.rx -= ty * 0.08f
        }
        settle?.let { (sid, from) -> if (sid == id) { val s = settleP.value; t.x += (from.x - cx) * s; t.y += (from.y - cy) * s; t.z += s * g.h * 0.06f } }
        return t
    }

    // ---- Navegación ----

    private fun pageSpec() = spring(1f - Prefs.springiness * 0.55f, 260f, 0.0005f)

    fun goTo(p: Int, velocity: Float = page.velocity) {
        val t = if (loops) p else p.coerceIn(0, (pages - 1).coerceAtLeast(0))
        if (t != page.target.roundToInt()) haptic(HapticFeedbackConstants.SEGMENT_TICK)
        page.to(t.toFloat(), pageSpec(), velocity) { if (loops) page.snap(Math.floorMod(t, store.pageCount).toFloat()) }
    }

    fun openDrawer(v: Float = 0f) {
        popup = null
        // Sin gesto de por medio, nace donde suele estar el pulgar.
        if (drawer.value <= 0.001f && v == 0f) drawerAt = Offset(geo.w / 2f, geo.h * 0.86f)
        chooseFx(); drawer.to(1f, if (drawerFx.slides) spring(0.86f, 320f, 0.0005f) else spring(0.94f, 210f, 0.0005f), v)
    }
    fun closeDrawer(v: Float = 0f) { chooseFx(); drawer.to(0f, if (drawerFx.slides) spring(0.95f, 360f, 0.0005f) else spring(1f, 270f, 0.0005f), v) { query = "" } }
    fun dragDrawer(v: Float) { chooseFx(); drawer.snap(v.coerceIn(0f, 1f)) }

    /** El efecto en curso. Sólo cambia con el cajón quieto en un extremo, donde todos se ven igual. */
    var drawerFx by mutableStateOf(DrawerFx.TIDE); private set
    var drawerAt by mutableStateOf(Offset.Zero)
    private var turn = -1
    private val panes = Pane()
    fun drawerPane(): Pane { val g = geo; return drawerFx.pane(drawer.value, drawerAt.x, drawerAt.y, g.w, g.h, g.sheetTop, g.dp, panes) }
    /** Cómo absorbe las apps cada borde de la lista. Se elige al abrir, con el cajón fuera de la vista. */
    var edgeTop by mutableStateOf(EdgeFx.THRESHOLD); private set
    var edgeBottom by mutableStateOf(EdgeFx.LIQUID); private set
    private var edgeTurn = -1
    private fun chooseFx() {
        val v = drawer.value
        if (v <= 0.001f) {
            val all = EdgeFx.neural; edgeTurn++
            edgeTop = Prefs.edgeTop.let { if (it == EdgeFx.MIX) all[edgeTurn % all.size] else it }
            // Con los dos en Variar, abajo va uno distinto al de arriba.
            edgeBottom = Prefs.edgeBottom.let { if (it == EdgeFx.MIX) all[(edgeTurn + 1 + edgeTurn / all.size % (all.size - 1)) % all.size] else if (it == EdgeFx.SAME) edgeTop else it }
        }
        val want = if (v <= 0.001f) Prefs.drawerFx else if (v >= 0.999f) Prefs.drawerCloseFx else return
        drawerFx = when (want) {
            DrawerFx.SAME -> drawerFx
            DrawerFx.MIX -> DrawerFx.neural.let { it[++turn % it.size] }
            else -> want
        }
    }

    fun openFolder(id: Long) { folderId = id; folderP.to(1f, spring(0.78f, 330f, 0.0005f)) }
    fun closeFolder() { if (folderId != null) folderP.to(0f, spring(1f, 520f, 0.0005f)) { folderId = null; folderRect = null } }
    fun openPopup(p: PopupUi) { popup = p; popupP.snap(0f); popupP.to(1f, spring(0.72f, 480f, 0.0005f)) }
    fun closePopup() { armed = null; if (popup != null) popupP.to(0f, spring(1f, 900f, 0.001f)) { popup = null; popupRect = null }; menuAt = null }

    /** Botón/gesto de inicio: cierra lo que esté abierto o vuelve a la primera página. */
    fun home(): Boolean {
        val had = overlayOpen || resizing != null
        closePopup(); closeFolder(); resizing = null; editing = null
        if (sheet != Sheet.WELCOME) showSheet(null)
        if (drawer.target > 0f) closeDrawer()
        if (!had && page.target != 0f) goTo(0)
        return had
    }

    fun back(): Boolean {
        when {
            editing != null -> editing = null
            popup != null || menuAt != null -> closePopup()
            folderId != null -> closeFolder()
            sheet == Sheet.WIDGETS -> showSheet(null)
            resizing != null -> resizing = null
            drawer.target > 0f -> if (query.isNotEmpty()) query = "" else closeDrawer()
            page.target != 0f -> goTo(0)
            else -> return false
        }
        return true
    }

    fun onReturn() {
        launchP.snap(0f); pressed = null; press.snap(0f)
        if (Prefs.arriveFx) {
            arrive.snap(0f); arrive.to(1f, tween(800, easing = LinearEasing))
            if (drawer.value < 0.01f) { pulse.snap(0f); pulse.to(1f, tween(1700, 60, LinearEasing)) }
            scene.wake(900)
        } else arrive.snap(1f)
    }

    fun onLeave() {
        expireUndo()
        tidy()
        launchP.snap(0f)
    }

    private fun tidy() {
        if (drawer.value > 0f) { drawer.snap(0f); query = "" }
        folderP.snap(0f); folderId = null; closePopup(); popup = null; drag = null; armed = null
    }

    /** El sistema está trayendo de vuelta la ventana de una app: se le dice a qué ícono llevarla. */
    fun land(r: ReturnToIcon) {
        tidy()
        if (launchP.value > 0f) launchP.to(0f, tween(260))
        val item = iconOf(r.component, r.user) ?: return
        val b = iconBounds(item)
        r.land(android.graphics.RectF(b.left, b.top, b.right, b.bottom))
        if (!Prefs.arriveFx || Anim.reduceMotion) return
        landAt = b.center; landId = item.id
        launchColor = EnergyColors.tone((item.app ?: item.children.firstOrNull())?.let { repo.art(it.appKey)?.dominant } ?: energy.b, 0f, 0.55f, 0.66f)
        landP.snap(0f); landP.to(1f, tween(500, easing = LinearEasing)); scene.wake(800)
    }

    /** El ícono a la vista que representa a esa app: primero el que se tocó, después otro igual, después la carpeta que la contiene. */
    private fun iconOf(c: ComponentName, user: UserHandle): HomeItem? {
        fun mine(r: AppRef) = r.pkg == c.packageName && repo.userFor(r.serial) == user
        val here = store.items.filter { it.page == current || it.page == DOCK }.sortedBy { (iconBounds(it).center - launchAt).getDistanceSquared() }
        return here.firstOrNull { it.app != null && it.app.shortcutId == null && mine(it.app) && it.app.component == c.flattenToString() }
            ?: here.firstOrNull { it.app != null && mine(it.app) } ?: here.firstOrNull { it.children.any(::mine) }
    }

    // ---- Abrir ----

    fun open(ref: AppRef, bounds: Rect) {
        if (ref.shortcutId != null) return openShortcut(ref.pkg, ref.shortcutId, ref.serial, bounds)
        val e = repo.byKey[ref.appKey] ?: return Toast.makeText(activity, "La app no está disponible", Toast.LENGTH_SHORT).show()
        open(e, bounds)
    }

    private fun android(b: Rect) = android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())

    fun open(e: AppEntry, bounds: Rect) = fly(bounds, EnergyColors.tone(repo.art(e.key)?.dominant ?: energy.b, 0f, 0.55f, 0.66f), "No se pudo abrir ${e.label}") {
        repo.launcherApps.startMainActivity(e.component, e.user, android(bounds), null)
        repo.recordLaunch(e.key)
    }

    private fun openShortcut(pkg: String, id: String, serial: Long, bounds: Rect) = fly(bounds, energy.b, "El acceso directo no está disponible") {
        repo.launcherApps.startShortcut(pkg, id, android(bounds), null, repo.userFor(serial))
    }

    fun openShortcut(s: ShortcutInfo, bounds: Rect) = fly(bounds, energy.b, "El acceso directo no está disponible") { repo.launcherApps.startShortcut(s, android(bounds), null) }

    private var flight: Job? = null

    /**
     * Enciende el ícono, expande la luz y lanza. Android reserva la animación entre apps para el launcher del sistema
     * y a los demás les aplica la suya; por eso la luz sale [LEAD] ms antes y la app aparece adentro de ella.
     */
    private fun fly(b: Rect, color: Int, error: String, start: () -> Unit) {
        if (flight?.isActive == true) return
        haptic(HapticFeedbackConstants.VIRTUAL_KEY)
        val fx = Prefs.launchFx && !Anim.reduceMotion
        launchAt = b.center; launchColor = color
        if (fx) {
            launchP.to(1f, tween(360, easing = FastOutSlowInEasing))
            shockAt = b.center; shockP.snap(0f); shockP.to(1f, tween(640, easing = LinearEasing))
        } else ripple(b.center, 0.5f)
        flight = scope.launch {
            if (fx) delay(LEAD)
            runCatching(start).onFailure { launchP.snap(0f); Toast.makeText(activity, error, Toast.LENGTH_SHORT).show() }
        }
        // Si la app no llegó a cubrir el inicio (diálogo, error), los íconos vuelven solos.
        if (fx) scope.launch { delay(1700); if (activity.isResumedNow && launchP.value > 0f) launchP.to(0f) }
    }

    fun ripple(at: Offset, strength: Float) { if (Prefs.ripples) scene.ripple(at.x, at.y, strength) }

    fun appInfo(e: AppEntry, b: Rect) = runCatching { repo.launcherApps.startAppDetailsActivity(e.component, e.user, android(b), null) }.let { }
    fun uninstall(e: AppEntry) {
        Actions.start(activity, Intent(Intent.ACTION_DELETE, Uri.fromParts("package", e.pkg, null)).putExtra(Intent.EXTRA_USER, e.user))
    }
    fun canUninstall(e: AppEntry) = e.info.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0 && e.user == Process.myUserHandle()

    // ---- Quitar y deshacer ----

    fun remove(item: HomeItem) = removing(
        when (item.kind) { Kind.WIDGET -> "Widget quitado"; Kind.FOLDER -> "Carpeta quitada"; else -> "Ícono quitado" }, item.widgetId.takeIf { item.kind == Kind.WIDGET } ?: -1
    ) { store.remove(item.id) }

    private fun removing(text: String, widgetId: Int = -1, op: () -> Unit) {
        expireUndo()
        val before = store.items; val from = current.coerceAtMost(store.pageCount - 1)
        op()
        if (store.items === before) return
        undo = Undo(text, before, store.items, from, widgetId)
        undoP.to(1f, spring(0.72f, 420f, 0.001f))
        if (page.target > store.pageCount - 1) goTo(store.pageCount - 1)
    }

    fun undoRemoval() {
        val u = undo ?: return
        if (u.closed || store.items !== u.after) return
        u.closed = true
        store.restore(u.before)
        haptic(HapticFeedbackConstants.CONFIRM)
        if (u.page != current) goTo(u.page)
        // Vuelve a su celda saliendo del propio aviso.
        val ids = u.after.map { it.id }.toSet()
        u.before.firstOrNull { it.id !in ids }?.let { i ->
            settle = i.id to Offset(geo.w / 2, geo.indicatorY)
            settleP.snap(1f); settleP.to(0f, spring(0.74f, 260f, 0.001f)) { settle = null }
        }
        hideUndo(u)
    }

    /** Cierra el aviso y hace definitivo lo quitado. El id del widget se libera recién acá. */
    fun expireUndo() {
        val u = undo ?: return
        if (u.closed) return
        u.closed = true
        if (u.widgetId != -1) activity.widgets.delete(u.widgetId)
        hideUndo(u)
    }

    private fun hideUndo(u: Undo) = undoP.to(0f, spring(1f, 700f, 0.001f)) { if (undo === u) undo = null }

    // ---- Arrastre ----

    fun startDrag(a: Armed, pos: Offset) {
        closePopup(); popup = null; popupRect = null
        haptic(HapticFeedbackConstants.DRAG_START)
        drag = DragUi(a.item, a.entry, pos, a.center - a.start, a.source, a.folderId, null, null)
        lift.snap(0f); lift.to(1f, spring(0.6f, 420f, 0.001f))
        if (a.source == Source.DRAWER) closeDrawer()
        if (a.source == Source.FOLDER) closeFolder()
    }

    fun moveDrag(pos: Offset) {
        val d = drag ?: return
        val g = geo
        val c = pos + d.grab
        val zone = if (pos.y < g.top + 58 * g.dp) {
            if (d.entry != null && canUninstall(d.entry) && (d.source == Source.DRAWER || pos.x > g.w / 2f)) Zone.UNINSTALL
            else if (d.source == Source.DRAWER) null else Zone.REMOVE
        } else null
        val drop = if (zone != null) null else dropFor(d.item, c)
        if (drop != d.drop && drop != null) haptic(HapticFeedbackConstants.CLOCK_TICK)
        drag = d.copy(pos = pos, zone = zone, drop = drop)
    }

    private fun dropFor(item: HomeItem, c: Offset): Drop? {
        val g = geo
        if (item.kind != Kind.WIDGET && c.y > g.dockY - 58 * g.dp) {
            val i = (0 until g.dock).minBy { abs(g.rect(DOCK, it, 0).center.x - c.x) }
            val o = store.occupant(DOCK, i, 0, item.id)
            val merge = o != null && abs(g.rect(DOCK, i, 0).center.x - c.x) < g.dockR * 0.7f
            return Drop(DOCK, i, 0, if (merge) o!!.id else -1)
        }
        val p = current
        val x = ((c.x - g.side - (item.w * g.cellW + (item.w - 1) * g.gapX) / 2f) / (g.cellW + g.gapX)).roundToInt().coerceIn(0, (g.cols - item.w).coerceAtLeast(0))
        val y = ((c.y - g.top - (item.h * g.cellH + (item.h - 1) * g.gapY) / 2f) / (g.cellH + g.gapY)).roundToInt().coerceIn(0, (g.rows - item.h).coerceAtLeast(0))
        if (store.reservedRow(p, y)) return Drop(p, x, y, valid = false)
        if (item.kind == Kind.WIDGET || item.w > 1 || item.h > 1) return Drop(p, x, y, valid = store.isFree(p, x, y, item.w, item.h, item.id))
        val o = store.occupant(p, x, y, item.id) ?: return Drop(p, x, y)
        if (o.kind == Kind.WIDGET) return Drop(p, x, y, valid = false)
        val r = g.rect(p, x, y)
        val near = abs(c.x - r.center.x) < g.iconR * 0.8f && abs(c.y - g.iconCy(r, p)) < g.iconR * 0.8f
        return Drop(p, x, y, if (near) o.id else -1)
    }

    fun endDrag() {
        val d = drag ?: return
        val c = d.pos + d.grab
        drag = null; armed = null
        val drop = d.drop
        when {
            d.zone == Zone.REMOVE -> {
                if (d.source == Source.FOLDER && d.item.app != null) removing("App quitada de la carpeta") { store.takeFromFolder(d.folderId, d.item.app) }
                else remove(d.item)
                haptic(HapticFeedbackConstants.CONFIRM); ripple(d.pos, 0.6f)
            }
            d.zone == Zone.UNINSTALL -> d.entry?.let(::uninstall)
            drop != null && drop.valid -> {
                if (d.source == Source.FOLDER && d.item.app != null && drop.mergeWith != d.folderId) store.takeFromFolder(d.folderId, d.item.app)
                val before = store.items.map { it.id }.toSet()
                val ok = if (drop.mergeWith >= 0) store.merge(d.item, drop.mergeWith) else store.place(d.item, drop.page, drop.x, drop.y)
                if (ok) {
                    haptic(HapticFeedbackConstants.GESTURE_END); ripple(c, 0.55f)
                    val id = if (drop.mergeWith >= 0) drop.mergeWith else store.items.firstOrNull { it.id !in before }?.id ?: d.item.id
                    if (drop.mergeWith < 0) { settle = id to c; settleP.snap(1f); settleP.to(0f, spring(0.62f, 420f, 0.001f)) { settle = null } }
                    if (d.item.kind == Kind.WIDGET) resizing = id
                } else haptic(HapticFeedbackConstants.REJECT)
            }
            else -> haptic(HapticFeedbackConstants.REJECT)
        }
        if (page.target > store.pageCount - 1) goTo(store.pageCount - 1)
    }

    fun hit(pos: Offset): HomeItem? = store.items.firstOrNull { (it.page == current || it.page == DOCK) && geo.rect(it.page, it.x, it.y, it.w, it.h).contains(pos) }

    fun iconBounds(item: HomeItem): Rect {
        val r = geo.rect(item.page, item.x, item.y, item.w, item.h)
        if (item.kind == Kind.WIDGET) return r
        val rad = if (item.page == DOCK) geo.dockR else geo.iconR
        return Rect(Offset(r.center.x, geo.iconCy(r, item.page)), rad)
    }

    fun labelOf(ref: AppRef): String = Prefs.customLabel(ref.key) ?: if (ref.shortcutId != null) repo.shortcutLabel(ref) ?: "" else repo.byKey[ref.appKey]?.label ?: ""

    // ---- Vidrio esmerilado del compositor ----

    /** Antes de Android 17 el sistema puede apagarlo: ahorro de batería, ajustes de accesibilidad o un teléfono que no lo soporta. */
    var blurReady by mutableStateOf(true)
    /** Hay desenfoque detrás de los paneles. Si no, van casi opacos para que se pueda leer. */
    val frosted get() = Prefs.glassBlur > 0.01f && (ownBackground || blurReady)

    fun frosts(): List<Frost> {
        if (ownBackground || !frosted) return emptyList()
        val g = geo; val out = ArrayList<Frost>(4)
        val blur = Prefs.glassBlur * 150f
        val vis = (1f - launchP.value) * (1f - folderP.value.coerceIn(0f, 1f)) * (1f - cover * 5f).coerceIn(0f, 1f)
        if (vis > 0.02f) {
            if (g.search) g.searchRect.let { out += Frost(Frost.SEARCH, it.left, it.top, it.right, it.bottom, g.searchH / 2, vis, blur * 0.5f) }
            if (Prefs.dockGlass) dockRect().let { out += Frost(Frost.DOCK, it.left, it.top, it.right, it.bottom, 34 * g.dp, vis, blur * 0.5f) }
        }
        val s = cover
        if (s > 0.005f) {
            val a = (s * 5f).coerceIn(0f, 1f); val b = blur * (0.35f + 0.65f * s)
            out += if (sheetP.value > drawer.value) Frost(Frost.MOVING, 0f, g.sheetTop + (1f - s) * (g.h - g.sheetTop), g.w, g.h + 60 * g.dp, 28 * g.dp, a, b)
            else drawerPane().let { Frost(Frost.MOVING, it.l, it.t, it.r, minOf(it.b, g.h + 60 * g.dp), it.radius, a * it.alpha, b) }
        }
        folderRect?.let { if (folderP.value > 0.02f) out += Frost(Frost.MOVING, it.left, it.top, it.right, it.bottom, 36 * g.dp, folderP.value.coerceIn(0f, 1f), blur) }
        return out
    }

    fun dockRect(): Rect { val g = geo; return Rect(g.side * 0.7f, g.dockY - g.dockR - 13 * g.dp, g.w - g.side * 0.7f, g.dockY + g.dockR + 13 * g.dp) }
}
