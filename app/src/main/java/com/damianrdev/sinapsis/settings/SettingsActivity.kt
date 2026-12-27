package com.damianrdev.sinapsis.settings

import androidx.compose.runtime.mutableStateOf
import com.damianrdev.sinapsis.data.DrawerFx
import com.damianrdev.sinapsis.data.EdgeFx
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.damianrdev.sinapsis.LauncherApp
import com.damianrdev.sinapsis.data.Background
import com.damianrdev.sinapsis.data.Energy
import com.damianrdev.sinapsis.data.GestureAction
import com.damianrdev.sinapsis.data.IconMaterial
import com.damianrdev.sinapsis.data.IconPack
import com.damianrdev.sinapsis.data.IconShape
import com.damianrdev.sinapsis.data.PageFx
import com.damianrdev.sinapsis.data.Particles
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.data.Quality
import com.damianrdev.sinapsis.data.ThemeMode
import com.damianrdev.sinapsis.gl.WallpaperSource
import com.damianrdev.sinapsis.system.Actions
import com.damianrdev.sinapsis.system.NotificationDots
import com.damianrdev.sinapsis.ui.PixelTheme
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { PixelTheme { SettingsScreen() } }
    }
}

@Composable
private fun SettingsScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as LauncherApp
    val scope = rememberCoroutineScope()
    val c = MaterialTheme.colorScheme
    val source = remember { WallpaperSource(ctx.applicationContext) }
    var tick by remember { mutableIntStateOf(0) }
    /** Qué muestra el recuadro: el cajón apenas se toca una de sus opciones; si no, el cambio de página. */
    var preview by remember { mutableStateOf<DrawerFx?>(null) }
    var edges by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val packs = remember { listOf("" to "Sistema") + IconPack.installed(ctx) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            if (source.import(uri, ctx.resources.displayMetrics.heightPixels)) {
                // Cambiar y volver fuerza la recarga aunque ya estuviera en modo Foto.
                if (Prefs.background == Background.PHOTO) Prefs.background = Background.SYSTEM
                Prefs.background = Background.PHOTO
            } else Toast.makeText(ctx, "No se pudo leer la imagen", Toast.LENGTH_SHORT).show()
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(JSONObject().put("v", 1).put("prefs", Prefs.export()).put("home", app.home.export()).toString(2).toByteArray()) }
        }.onSuccess { Toast.makeText(ctx, "Copia guardada", Toast.LENGTH_SHORT).show() }.onFailure { Toast.makeText(ctx, "No se pudo guardar", Toast.LENGTH_SHORT).show() }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            // Las copias hechas antes del cambio de nombre apuntan al identificador viejo.
            val o = JSONObject(ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }.replace("com.pixel3d.launcher", ctx.packageName))
            Prefs.import(o.getJSONObject("prefs")); app.home.import(o.optJSONArray("home") ?: JSONArray()); app.apps.reload(allArt = true)
        }.onSuccess { Toast.makeText(ctx, "Copia restaurada", Toast.LENGTH_SHORT).show() }.onFailure { Toast.makeText(ctx, "El archivo no es una copia válida", Toast.LENGTH_SHORT).show() }
    }

    Column(Modifier.fillMaxSize().background(c.surfaceContainer).statusBarsPadding()) {
        Text("Sinapsis Launcher", Modifier.padding(24.dp, 14.dp, 24.dp, 12.dp), style = MaterialTheme.typography.headlineMedium, color = c.onSurface)
        LivePreview(app, preview, edges, Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(236.dp).clip(RoundedCornerShape(32.dp)))
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            tick.let { }
            section("Movimiento") {
                Choice("Entre páginas", PageFx.entries, Prefs.pageFx, { it.title }, Prefs.pageFx.desc) { Prefs.pageFx = it; preview = null; edges = false }
                Choice("Al abrir el cajón", DrawerFx.opening, Prefs.drawerFx, { it.title }, Prefs.drawerFx.desc) { Prefs.drawerFx = it; preview = it; edges = false }
                Choice("Al cerrar el cajón", DrawerFx.entries, Prefs.drawerCloseFx, { it.title }, Prefs.drawerCloseFx.desc) { Prefs.drawerCloseFx = it; preview = if (it == DrawerFx.SAME) Prefs.drawerFx else it; edges = false }
                Choice("Borde de arriba del cajón", EdgeFx.top, Prefs.edgeTop, { it.title }, Prefs.edgeTop.desc) { Prefs.edgeTop = it; preview = null; edges = true }
                Choice("Borde de abajo del cajón", EdgeFx.entries, Prefs.edgeBottom, { it.title }, Prefs.edgeBottom.desc) { Prefs.edgeBottom = it; preview = null; edges = true }
                Range("Alcance de los bordes", Prefs.drawerCurve) { Prefs.drawerCurve = it; preview = null; edges = true }
                Range("Rebote", Prefs.springiness) { Prefs.springiness = it }
                Toggle("Páginas en bucle", "Con tres páginas o más", Prefs.pageLoop) { Prefs.pageLoop = it }
                Toggle("Brote al abrir apps", "La luz toma el color de la app y se expande desde el ícono", Prefs.launchFx) { Prefs.launchFx = it }
                Toggle("Luz al volver", "La luz se cierra sobre el ícono de la app que dejaste", Prefs.arriveFx) { Prefs.arriveFx = it }
                Range("Respuesta a la inclinación", Prefs.tilt) { Prefs.tilt = it }
            }
            section("Íconos") {
                Choice("Material", IconMaterial.entries, Prefs.material, { it.title }, Prefs.material.desc) { Prefs.material = it }
                Choice("Forma en el inicio", IconShape.entries, Prefs.homeShape, { it.title }) { Prefs.homeShape = it }
                Choice("Forma en el cajón", IconShape.entries, Prefs.drawerShape, { it.title }) { Prefs.drawerShape = it }
                Toggle("Temáticos en el inicio", "Toman los colores del fondo", Prefs.themedHome) { Prefs.themedHome = it }
                Toggle("Temáticos en el cajón", null, Prefs.themedDrawer) { Prefs.themedDrawer = it }
                Range("Profundidad entre capas", Prefs.iconDepth) { Prefs.iconDepth = it }
                Range("Luz interior", Prefs.iconGloss) { Prefs.iconGloss = it }
                Range("Sombra", Prefs.iconShadow) { Prefs.iconShadow = it }
                Range("Tamaño", Prefs.iconScale, 0.7f..1.35f) { Prefs.iconScale = it }
                if (packs.size > 1) Choice("Pack de íconos", packs, packs.firstOrNull { it.first == Prefs.iconPack } ?: packs[0], { it.second }) { Prefs.iconPack = it.first; app.apps.reload(allArt = true) }
            }
            section("Energía y escena") {
                Choice("Color de la energía", Energy.entries, Prefs.energy, { it.title }) { Prefs.energy = it }
                Range("Resplandor", Prefs.glow) { Prefs.glow = it }
                Choice("Fondo", Background.entries, Prefs.background, { it.title }, Prefs.background.desc) {
                    when {
                        it == Background.PHOTO -> picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        else -> Prefs.background = it
                    }
                }
                Choice("Partículas", Particles.entries, Prefs.particles, { it.title }, "Simuladas por compute shader; reaccionan al dedo y a las páginas") { Prefs.particles = it }
                if (Prefs.particles != Particles.NONE) Range("Densidad", Prefs.particleDensity) { Prefs.particleDensity = it }
                Toggle("Ondas al tocar", null, Prefs.ripples) { Prefs.ripples = it }
                Range("Oscurecer fondo", Prefs.bgDim, 0f..0.7f) { Prefs.bgDim = it }
                Choice("Calidad", Quality.entries, Prefs.quality, { it.title }) { Prefs.quality = it }
                Choice("Cuadros en reposo", listOf(30, 60, 120), Prefs.ambientFps, { "$it fps" }, "Sólo si hay fondo animado o partículas. Menos cuadros, menos batería") { Prefs.ambientFps = it }
            }
            section("Vidrio y color") {
                Range("Tinte del vidrio", Prefs.glassTint) { Prefs.glassTint = it }
                Range("Desenfoque", Prefs.glassBlur) { Prefs.glassBlur = it }
                Range("Opacidad del cajón", Prefs.drawerOpacity, 0.2f..1f) { Prefs.drawerOpacity = it }
                Toggle("Dock de vidrio", null, Prefs.dockGlass) { Prefs.dockGlass = it }
                Choice("Tema", ThemeMode.entries, Prefs.theme, { it.title }) { Prefs.theme = it }
            }
            section("Pantalla de inicio") {
                Stepper("Columnas", Prefs.columns, 3..6) { Prefs.columns = it }
                Stepper("Filas", Prefs.rows, 4..8) { Prefs.rows = it }
                Stepper("Íconos en el dock", Prefs.dockCount, 3..6) { Prefs.dockCount = it }
                Stepper("Columnas del cajón", Prefs.drawerColumns, 3..6) { Prefs.drawerColumns = it }
                Toggle("Nombres en el inicio", null, Prefs.labelsHome) { Prefs.labelsHome = it }
                Toggle("Nombres en el cajón", null, Prefs.labelsDrawer) { Prefs.labelsDrawer = it }
                Range("Tamaño del texto", Prefs.labelScale, 0.8f..1.3f) { Prefs.labelScale = it }
                Toggle("Barra de búsqueda", null, Prefs.searchBar) { Prefs.searchBar = it }
                Toggle("De un vistazo", null, Prefs.glance) { Prefs.glance = it }
                if (Prefs.glance) Toggle("Usar el de Google", "Con clima y eventos", Prefs.glanceWidget != -1) {
                    // Como pantalla de inicio y no por su nombre: antes de Android 14 eso abre una segunda copia del launcher.
                    ctx.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(ctx.packageName).putExtra("glance", it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            section("Gestos y comportamiento") {
                Choice("Deslizar hacia abajo", GestureAction.entries, Prefs.swipeDown, { it.title }) { Prefs.swipeDown = it }
                Choice("Doble toque", GestureAction.entries, Prefs.doubleTap, { it.title }) { Prefs.doubleTap = it }
                Toggle("Teclado al abrir el cajón", null, Prefs.drawerKeyboard) { Prefs.drawerKeyboard = it }
                Toggle("Apps sugeridas", "Según tu uso; se calcula y queda en el teléfono", Prefs.suggestions) { Prefs.suggestions = it }
                Toggle("Vibración", null, Prefs.haptics) { Prefs.haptics = it }
                Link("Puntos de notificación", if (NotificationDots.enabled(ctx)) "Activados" else "Tocá para dar acceso") { Actions.notificationAccess(ctx) }
            }
            section("Sistema") {
                Link("Pantalla de inicio predeterminada", if (Actions.isDefaultHome(ctx)) "Este launcher está activo" else "Todavía usás otro launcher") { Actions.start(ctx, Intent(android.provider.Settings.ACTION_HOME_SETTINGS)) }
                Toggle("Medidor de rendimiento", "Cuadros por segundo y tiempo real de GPU", Prefs.fpsHud) { Prefs.fpsHud = it }
                Link("Guardar copia", "Distribución y ajustes en un archivo") { exporter.launch("sinapsis-launcher.json") }
                Link("Restaurar copia", null) { importer.launch(arrayOf("application/json", "application/octet-stream")) }
                Link("Política de privacidad", "La app no recopila ni envía datos") { Actions.start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/damireyes/sinapsis-launcher/blob/main/PRIVACIDAD.md"))) }
                if (Prefs.hiddenSet.isNotEmpty()) Link("Mostrar apps ocultas", "${Prefs.hiddenSet.size} ocultas") { Prefs.hidden = "" }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(title: String, content: @Composable ColumnScope.() -> Unit) = item(title) {
    Column {
        Text(title, Modifier.padding(start = 12.dp, top = 20.dp, bottom = 10.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)), Arrangement.spacedBy(3.dp), content = content)
    }
}

@Composable
private fun Cell(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceBright).then(modifier).padding(vertical = 14.dp), content = content)

@Composable
private fun Head(title: String, sub: String?, modifier: Modifier = Modifier) = Column(modifier) {
    Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
    if (sub != null) Text(sub, Modifier.padding(top = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp)
}

@Composable
private fun <T> Choice(title: String, options: List<T>, value: T, label: (T) -> String, sub: String? = null, set: (T) -> Unit) = Cell {
    Head(title, sub, Modifier.padding(horizontal = 20.dp))
    Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(o == value, { set(o) }, { Text(label(o)) }, shape = RoundedCornerShape(if (o == value) 20.dp else 10.dp)) }
    }
}

@Composable
private fun Range(title: String, value: Float, range: ClosedFloatingPointRange<Float> = 0f..1f, set: (Float) -> Unit) = Cell {
    Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Head(title, null, Modifier.weight(1f))
        val pct = if (range.start == 0f && range.endInclusive == 1f) value else if (range.start == 0f) value / range.endInclusive else value
        Text("${(pct * 100).roundToInt()} %", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    }
    Slider(value, set, Modifier.padding(horizontal = 20.dp), valueRange = range)
}

@Composable
private fun Toggle(title: String, sub: String?, value: Boolean, set: (Boolean) -> Unit) = Cell(Modifier.clickable { set(!value) }) {
    Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) { Head(title, sub, Modifier.weight(1f)); Spacer(Modifier.padding(6.dp)); Switch(value, set) }
}

@Composable
private fun Stepper(title: String, value: Int, range: IntRange, set: (Int) -> Unit) = Cell {
    Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Head(title, null, Modifier.weight(1f))
        FilledTonalIconButton({ set(value - 1) }, enabled = value > range.first) { Icon(Icons.Rounded.Remove, "Menos") }
        Text("$value", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp)
        FilledTonalIconButton({ set(value + 1) }, enabled = value < range.last) { Icon(Icons.Rounded.Add, "Más") }
    }
}

@Composable
private fun Link(title: String, sub: String?, onClick: () -> Unit) = Cell(Modifier.clickable(onClick = onClick)) { Head(title, sub, Modifier.padding(horizontal = 20.dp, vertical = 2.dp)) }
