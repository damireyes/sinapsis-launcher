package com.damianrdev.sinapsis.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONObject
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class IconShape(val title: String) {
    CIRCLE("Círculo"), ROUNDED("Cuadrado"), SQUIRCLE("Squircle"), COOKIE("Galleta"),
    CLOVER("Trébol"), HEXAGON("Hexágono"), TEARDROP("Gota"), ARCH("Arco"), SUNNY("Sol")
}

enum class IconMaterial(val title: String, val desc: String) {
    FLAT("Plano", "Sin luz ni relieve"),
    NEURAL("Neural", "Luz interior suave que sigue la inclinación"),
    GLASS("Vidrio", "Translúcido; toma el color del fondo"),
    AURA("Energía", "Contorno de luz con frente nítido y cola difusa")
}

enum class PageFx(val title: String, val desc: String) {
    PIXEL("Clásico", "El deslizamiento de siempre"),
    FLOW("Flujo", "Un frente de luz disuelve una página y condensa la otra"),
    DEPTH("Foco", "Una página sale de foco y la otra entra"),
    BLOOM("Brote", "La energía se concentra en un punto y florece"),
    WAVE("Onda", "Las columnas se siguen como un fluido"),
    DRIFT("Marea", "Cada fila flota a distinta profundidad")
}

enum class DrawerFx(val title: String, val desc: String) {
    SAME("Igual que al abrir", "Deshace el mismo efecto con el que se abrió"),
    TIDE("Marea", "La hoja sube y cada fila se condensa con un pulso de luz"),
    BLOOM("Brote", "El cajón nace de tu dedo y florece hasta los bordes"),
    FOCUS("Foco", "Un aro de luz se cierra y las apps entran en foco desde muy cerca"),
    SYNAPSE("Sinapsis", "Un impulso salta de app en app y las va encendiendo"),
    STREAM("Corriente", "Las apps suben serpenteando entre hilos de luz"),
    MIX("Variar", "Uno distinto cada vez"),
    PIXEL("Clásico", "La hoja sube, sin efectos");

    companion object {
        val opening = entries - SAME
        val neural = listOf(BLOOM, FOCUS, SYNAPSE, STREAM, TIDE)
    }
}

enum class EdgeFx(val title: String, val desc: String) {
    SAME("Igual que arriba", "El mismo efecto en los dos bordes"),
    THRESHOLD("Umbral", "Un hilo de luz las consume a medida que lo cruzan"),
    LIQUID("Gota", "Se estiran hasta el borde y se funden con él"),
    FUNNEL("Embudo", "El centro del borde las aspira en un punto de luz"),
    DUST("Polvo", "Se deshacen en granos que el borde se lleva"),
    SYNAPSE("Sinapsis", "Se vuelven un impulso que viaja por un hilo al borde"),
    FOG("Niebla", "Pierden foco y se apagan en su lugar"),
    MIX("Variar", "Uno distinto cada vez que abrís el cajón"),
    PIXEL("Ninguno", "Corte limpio");

    companion object {
        val top = entries - SAME
        val neural = listOf(THRESHOLD, FUNNEL, DUST, LIQUID, SYNAPSE, FOG)
    }
}

enum class Energy(val title: String) { GEMINI("Aurora"), SYSTEM("Tu fondo") }

enum class Background(val title: String, val desc: String) {
    SYSTEM("Del sistema", "Tu fondo actual, quieto"),
    SYSTEM_3D("Del sistema, con profundidad", "Tu fondo acompaña las páginas y la inclinación"),
    PHOTO("Foto propia", "Elegís una imagen"),
    AURA("Aura", "Formas orgánicas de luz, en tiempo real"),
    RIBBONS("Corrientes", "Gradientes que fluyen, en tiempo real");

    /** Lo pinta Android; el launcher no dibuja nada encima. */
    val real get() = this == SYSTEM || this == SYSTEM_3D
}

enum class Particles(val title: String, val base: Int) {
    NONE("Ninguna", 0), DUST("Motas", 2600), FLOW("Sinapsis", 60000)
}

enum class Quality(val title: String, val scale: Float) {
    SAVER("Ahorro", 0.35f), BALANCED("Equilibrado", 0.7f), MAX("Máxima", 1f)
}

enum class GestureAction(val title: String) {
    NONE("Nada"), NOTIFICATIONS("Notificaciones"), QUICK_SETTINGS("Ajustes rápidos"),
    SEARCH("Buscar"), SETTINGS("Ajustes del launcher"), ASSISTANT("Asistente")
}

enum class ThemeMode(val title: String) { SYSTEM("Sistema"), LIGHT("Claro"), DARK("Oscuro") }

/** Preferencias observables por Compose: leer una propiedad en composición o dibujo la deja suscripta. */
object Prefs {
    private lateinit var sp: SharedPreferences
    private val all = LinkedHashMap<String, Entry<*>>()

    private class Entry<T>(
        val key: String, val def: T,
        val read: (SharedPreferences, String, T) -> T,
        val write: (SharedPreferences.Editor, String, T) -> Unit
    ) : ReadWriteProperty<Any?, T> {
        var state by mutableStateOf(def)
        fun load(sp: SharedPreferences) { state = runCatching { read(sp, key, def) }.getOrDefault(def) }
        override fun getValue(thisRef: Any?, property: KProperty<*>) = state
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            if (state == value) return
            state = value
            sp.edit { write(this, key, value) }
        }
    }

    private fun <T> reg(e: Entry<T>): Entry<T> { all[e.key] = e; return e }
    private fun bool(k: String, d: Boolean) = reg(Entry(k, d, { s, a, b -> s.getBoolean(a, b) }, { e, a, v -> e.putBoolean(a, v) }))
    private fun int(k: String, d: Int) = reg(Entry(k, d, { s, a, b -> s.getInt(a, b) }, { e, a, v -> e.putInt(a, v) }))
    private fun float(k: String, d: Float) = reg(Entry(k, d, { s, a, b -> s.getFloat(a, b) }, { e, a, v -> e.putFloat(a, v) }))
    private fun str(k: String, d: String) = reg(Entry(k, d, { s, a, b -> s.getString(a, b) ?: b }, { e, a, v -> e.putString(a, v) }))
    private inline fun <reified E : Enum<E>> enum(k: String, d: E) =
        reg(Entry(k, d, { s, a, b -> enumValues<E>().firstOrNull { it.name == s.getString(a, b.name) } ?: b }, { e, a, v -> e.putString(a, v.name) }))

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)
        all.values.forEach { it.load(sp) }
    }

    // Grilla
    var columns by int("columns", 4)
    var rows by int("rows", 6)
    var dockCount by int("dockCount", 4)
    var drawerColumns by int("drawerColumns", 4)
    var iconScale by float("iconScale", 1f)
    var labelsHome by bool("labelsHome", true)
    var labelsDrawer by bool("labelsDrawer", true)
    var labelScale by float("labelScale", 1f)

    // Íconos
    var homeShape by enum("homeShape", IconShape.ROUNDED)
    var drawerShape by enum("drawerShape", IconShape.CIRCLE)
    var themedHome by bool("themedHome", true)
    var themedDrawer by bool("themedDrawer", false)
    var iconPack by str("iconPack", "")
    var material by enum("material", IconMaterial.NEURAL)
    var iconDepth by float("iconDepth", 0.6f)
    var iconGloss by float("iconGloss", 0.6f)
    var iconShadow by float("iconShadow", 0.35f)

    // Movimiento
    var pageFx by enum("pageFx", PageFx.FLOW)
    var drawerFx by enum("drawerFx", DrawerFx.MIX)
    var drawerCloseFx by enum("drawerCloseFx", DrawerFx.SAME)
    var edgeTop by enum("edgeTop", EdgeFx.THRESHOLD)
    var edgeBottom by enum("edgeBottom", EdgeFx.LIQUID)
    var pageLoop by bool("pageLoop", false)
    var springiness by float("springiness", 0.2f)
    var launchFx by bool("launchFx", true)
    var arriveFx by bool("arriveFx", true)
    var drawerCurve by float("drawerCurve", 0.6f)
    var tilt by float("tilt", 0.6f)

    // Escena GPU
    var energy by enum("energy", Energy.GEMINI)
    var glow by float("glow", 0.6f)
    var background by enum("background", Background.SYSTEM)
    var particles by enum("particles", Particles.NONE)
    var particleDensity by float("particleDensity", 0.5f)
    var ripples by bool("ripples", true)
    var quality by enum("quality", Quality.MAX)
    var ambientFps by int("ambientFps", 60)
    var bgDim by float("bgDim", 0f)

    // Superficies
    var glassTint by float("glassTint", 0.25f)
    var glassBlur by float("glassBlur", 0.6f)
    var drawerOpacity by float("drawerOpacity", 0.78f)
    var dockGlass by bool("dockGlass", false)
    var searchBar by bool("searchBar", true)
    var glance by bool("glance", true)
    var glanceWidget by int("glanceWidget", -1)
    var theme by enum("theme", ThemeMode.SYSTEM)

    // Comportamiento
    var swipeDown by enum("swipeDown", GestureAction.NOTIFICATIONS)
    var doubleTap by enum("doubleTap", GestureAction.NONE)
    var drawerKeyboard by bool("drawerKeyboard", true)
    var suggestions by bool("suggestions", true)
    var haptics by bool("haptics", true)
    var fpsHud by bool("fpsHud", false)
    var hidden by str("hidden", "")
    var renamed by str("renamed", "{}")
    var onboarded by bool("onboarded", false)

    val hiddenSet: Set<String> get() = hidden.split('\n').filter { it.isNotEmpty() }.toSet()
    fun setHidden(key: String, hide: Boolean) {
        hidden = (if (hide) hiddenSet + key else hiddenSet - key).joinToString("\n")
    }
    fun customLabel(key: String): String? = JSONObject(renamed).optString(key).ifEmpty { null }
    fun rename(key: String, label: String?) {
        renamed = JSONObject(renamed).apply { if (label.isNullOrBlank()) remove(key) else put(key, label.trim()) }.toString()
    }

    private val notExported = setOf("glanceWidget", "onboarded")

    fun export(): JSONObject = JSONObject().apply {
        all.values.forEach { e ->
            if (e.key !in notExported) put(e.key, (e.state as? Enum<*>)?.name ?: (e.state as? Float)?.toDouble() ?: e.state)
        }
    }

    fun import(json: JSONObject) {
        sp.edit {
            all.values.forEach { e ->
                if (e.key in notExported || !json.has(e.key)) return@forEach
                when (e.def) {
                    is Boolean -> putBoolean(e.key, json.getBoolean(e.key))
                    is Int -> putInt(e.key, json.getInt(e.key))
                    is Float -> putFloat(e.key, json.getDouble(e.key).toFloat())
                    else -> putString(e.key, json.getString(e.key))
                }
            }
        }
        all.values.forEach { it.load(sp) }
    }
}
