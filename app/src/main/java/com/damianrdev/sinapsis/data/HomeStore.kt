package com.damianrdev.sinapsis.data

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@Immutable
data class AppRef(val component: String, val serial: Long, val shortcutId: String? = null) {
    val pkg: String get() = component.substringBefore('/')
    val appKey: String get() = AppEntry.keyOf(component, serial)
    val key: String get() = if (shortcutId == null) appKey else "$appKey@$shortcutId"
}

enum class Kind { APP, FOLDER, WIDGET }

const val DOCK = -1

@Immutable
data class HomeItem(
    val id: Long, val kind: Kind, val page: Int, val x: Int, val y: Int,
    val w: Int = 1, val h: Int = 1,
    val app: AppRef? = null,
    val title: String = "", val children: List<AppRef> = emptyList(),
    val widgetId: Int = -1, val provider: String = ""
)

/** Contenido del escritorio. Todas las operaciones dejan un estado sin superposiciones y lo guardan. */
class HomeStore(private val ctx: Context, private val repo: AppRepository) {
    var items by mutableStateOf<List<HomeItem>>(emptyList()); private set
    private val file = File(ctx.filesDir, "home.json")
    private var nextId = 1L
    private var seeded = false

    init {
        runCatching { if (file.exists()) { parse(JSONArray(file.readText())); seeded = true } }
        repo.onLoaded = { if (!seeded) { seeded = true; seed() } else prune() }
        repo.onPackageRemoved = { pkg, serial -> removePackage(pkg, serial) }
    }

    val pageCount: Int get() = (items.maxOfOrNull { it.page } ?: 0).coerceAtLeast(0) + 1
    fun byId(id: Long) = items.firstOrNull { it.id == id }
    fun allRefs() = items.flatMap { listOfNotNull(it.app) + it.children }

    private fun commit(list: List<HomeItem>) {
        items = list
        val json = export().toString()
        // Escritura atómica: si el proceso muere a mitad, queda la versión anterior.
        Thread { synchronized(file) { val t = File(file.path + ".tmp"); t.writeText(json); t.renameTo(file) } }.start()
    }

    fun export() = JSONArray().apply {
        items.forEach { i ->
            put(JSONObject().put("id", i.id).put("k", i.kind.name).put("p", i.page).put("x", i.x).put("y", i.y).put("w", i.w).put("h", i.h)
                .put("a", i.app?.json()).put("t", i.title).put("c", JSONArray().apply { i.children.forEach { put(it.json()) } })
                .put("wid", i.widgetId).put("prov", i.provider))
        }
    }

    fun import(a: JSONArray) {
        // Los ids de widget pertenecen a esta instalación: al restaurar sólo se conservan los que ya existen acá.
        val current = items.filter { it.kind == Kind.WIDGET }.map { it.widgetId }.toSet()
        parse(a)
        commit(items.filter { it.kind != Kind.WIDGET || it.widgetId in current })
    }

    private fun AppRef.json() = JSONObject().put("c", component).put("u", serial).put("s", shortcutId)
    private fun ref(o: JSONObject) = AppRef(o.getString("c"), o.getLong("u"), if (o.has("s") && !o.isNull("s")) o.getString("s") else null)

    private fun parse(a: JSONArray) {
        val out = ArrayList<HomeItem>()
        for (n in 0 until a.length()) {
            val o = a.getJSONObject(n)
            val c = o.optJSONArray("c") ?: JSONArray()
            out += HomeItem(
                o.getLong("id"), Kind.valueOf(o.getString("k")), o.getInt("p"), o.getInt("x"), o.getInt("y"), o.getInt("w"), o.getInt("h"),
                o.optJSONObject("a")?.let(::ref), o.optString("t"), List(c.length()) { ref(c.getJSONObject(it)) },
                o.optInt("wid", -1), o.optString("prov")
            )
        }
        nextId = (out.maxOfOrNull { it.id } ?: 0L) + 1
        items = out
    }

    // ---- Grilla ----

    fun reservedRow(page: Int, y: Int) = page == 0 && y == 0 && Prefs.glance

    fun occupant(page: Int, x: Int, y: Int, ignore: Long = -1): HomeItem? =
        items.firstOrNull { it.id != ignore && it.page == page && x in it.x until it.x + it.w && y in it.y until it.y + it.h }

    fun isFree(page: Int, x: Int, y: Int, w: Int, h: Int, ignore: Long = -1): Boolean {
        if (page == DOCK) return x in 0 until Prefs.dockCount && w == 1 && h == 1 && occupant(DOCK, x, 0, ignore) == null
        if (x < 0 || y < 0 || x + w > Prefs.columns || y + h > Prefs.rows) return false
        for (j in y until y + h) {
            if (reservedRow(page, j)) return false
            for (i in x until x + w) if (occupant(page, i, j, ignore) != null) return false
        }
        return true
    }

    fun findSpace(page: Int, w: Int, h: Int, bottomUp: Boolean = false, ignore: Long = -1): Pair<Int, Int>? {
        val ys = 0..(Prefs.rows - h)
        for (y in if (bottomUp) ys.reversed() else ys) for (x in 0..(Prefs.columns - w)) if (isFree(page, x, y, w, h, ignore)) return x to y
        return null
    }

    private fun nearestFree(page: Int, cx: Int, cy: Int, ignore: Long): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null; var bd = Int.MAX_VALUE
        for (y in 0 until Prefs.rows) for (x in 0 until Prefs.columns) if (isFree(page, x, y, 1, 1, ignore)) {
            val d = (x - cx) * (x - cx) + (y - cy) * (y - cy)
            if (d < bd) { bd = d; best = x to y }
        }
        return best
    }

    // ---- Operaciones ----

    fun addApp(ref: AppRef, page: Int): HomeItem {
        var p = page.coerceAtLeast(0)
        var s = findSpace(p, 1, 1, bottomUp = true)
        while (s == null) { p++; s = findSpace(p, 1, 1, bottomUp = true) }
        val it = HomeItem(nextId++, Kind.APP, p, s.first, s.second, app = ref)
        commit(items + it)
        return it
    }

    fun addWidget(widgetId: Int, provider: String, page: Int, w: Int, h: Int): HomeItem {
        val cw = w.coerceIn(1, Prefs.columns)
        val ch = h.coerceIn(1, (Prefs.rows - if (Prefs.glance) 1 else 0).coerceAtLeast(1))
        var p = page.coerceAtLeast(0)
        var s = findSpace(p, cw, ch)
        while (s == null) { p++; s = findSpace(p, cw, ch) }
        val it = HomeItem(nextId++, Kind.WIDGET, p, s.first, s.second, cw, ch, widgetId = widgetId, provider = provider)
        commit(items + it)
        return it
    }

    fun remove(id: Long) = commit(compact(items.filter { it.id != id }))

    /** Vuelve a un estado anterior de [items], para "Deshacer". */
    fun restore(list: List<HomeItem>) = commit(list)

    fun rename(id: Long, title: String) = commit(items.map { if (it.id == id) it.copy(title = title) else it })

    fun resize(id: Long, x: Int, y: Int, w: Int, h: Int): Boolean {
        val it = byId(id) ?: return false
        if (!isFree(it.page, x, y, w, h, id)) return false
        commit(items.map { i -> if (i.id == id) i.copy(x = x, y = y, w = w, h = h) else i })
        return true
    }

    /** Suelta [item] en la celda. Si está ocupada por un ícono, el que estaba se corre al hueco más cercano. */
    fun place(item: HomeItem, page: Int, x: Int, y: Int): Boolean {
        val existing = byId(item.id)
        val base = items.filter { it.id != item.id }
        if (page != DOCK && item.w == 1 && item.h == 1 && reservedRow(page, y)) return false
        if (page == DOCK && item.kind == Kind.WIDGET) return false
        val moved = item.copy(id = if (existing == null) nextId++ else item.id, page = page, x = x, y = if (page == DOCK) 0 else y)
        if (isFree(page, x, y, item.w, item.h, item.id)) { commit(compact(base + moved)); return true }
        if (item.w != 1 || item.h != 1) return false
        val occ = occupant(page, x, y, item.id) ?: return false
        if (occ.w != 1 || occ.h != 1) return false
        val displaced = if (existing != null && (existing.page == DOCK || page == DOCK)) occ.copy(page = existing.page, x = existing.x, y = existing.y)
        else if (page == DOCK) {
            val free = (0 until Prefs.dockCount).firstOrNull { occupant(DOCK, it, 0, item.id) == null } ?: return false
            occ.copy(x = free)
        } else {
            val f = nearestFree(page, x, y, item.id) ?: return false
            occ.copy(x = f.first, y = f.second)
        }
        commit(compact(base.filter { it.id != occ.id } + moved + displaced))
        return true
    }

    /** Junta [dragged] con lo que hay en [targetId]: crea una carpeta o agrega a la existente. */
    fun merge(dragged: HomeItem, targetId: Long): Boolean {
        val t = byId(targetId) ?: return false
        val incoming = dragged.app?.let(::listOf) ?: dragged.children
        if (incoming.isEmpty() || t.kind == Kind.WIDGET || t.id == dragged.id) return false
        val kids = ((t.app?.let(::listOf) ?: t.children) + incoming).distinctBy { it.key }
        val folder = t.copy(kind = Kind.FOLDER, app = null, children = kids, title = t.title.ifEmpty { dragged.title })
        commit(compact(items.filter { it.id != dragged.id && it.id != t.id } + folder))
        return true
    }

    /** Saca una app de una carpeta; si queda una sola, la carpeta se disuelve. */
    fun takeFromFolder(folderId: Long, ref: AppRef) {
        val f = byId(folderId) ?: return
        val rest = f.children.filter { it.key != ref.key }
        commit(items.mapNotNull {
            when {
                it.id != folderId -> it
                rest.isEmpty() -> null
                rest.size == 1 -> it.copy(kind = Kind.APP, app = rest[0], children = emptyList(), title = "")
                else -> it.copy(children = rest)
            }
        })
    }

    fun newDragItem(ref: AppRef) = HomeItem(-System.nanoTime(), Kind.APP, 0, 0, 0, app = ref)

    /** Elimina páginas vacías intermedias y del final. */
    private fun compact(list: List<HomeItem>): List<HomeItem> {
        val used = list.filter { it.page >= 0 }.map { it.page }.toSortedSet().toMutableList()
        if (0 !in used) used.add(0, 0)
        return list.map { if (it.page >= 0) it.copy(page = used.indexOf(it.page)) else it }
    }

    /** Reacomoda cuando cambian filas, columnas o la fila de "De un vistazo". */
    fun reflow() {
        val old = items
        items = emptyList()
        val out = ArrayList<HomeItem>()
        val pending = ArrayList<HomeItem>()
        old.sortedWith(compareBy({ it.page }, { it.y }, { it.x })).forEach { i ->
            val c = i.copy(w = i.w.coerceAtMost(Prefs.columns), h = i.h.coerceAtMost(Prefs.rows - 1))
            if (isFree(c.page, c.x, c.y, c.w, c.h)) { out += c; items = out.toList() } else pending += c
        }
        pending.forEach { i ->
            var p = i.page.coerceAtLeast(0)
            var s = findSpace(p, i.w, i.h, bottomUp = i.kind != Kind.WIDGET)
            while (s == null) { p++; s = findSpace(p, i.w, i.h, bottomUp = i.kind != Kind.WIDGET) }
            out += i.copy(page = p, x = s.first, y = s.second); items = out.toList()
        }
        commit(compact(out))
    }

    private fun removePackage(pkg: String, serial: Long) {
        fun gone(r: AppRef) = r.pkg == pkg && r.serial == serial
        val out = items.mapNotNull { i ->
            when (i.kind) {
                Kind.APP -> i.takeUnless { it.app?.let(::gone) == true }
                Kind.WIDGET -> i.takeUnless { it.provider.substringBefore('/') == pkg }
                Kind.FOLDER -> dissolve(i.copy(children = i.children.filterNot(::gone)))
            }
        }
        if (out != items) commit(compact(out))
    }

    private fun dissolve(i: HomeItem) = when (i.children.size) {
        0 -> null
        1 -> i.copy(kind = Kind.APP, app = i.children[0], children = emptyList(), title = "")
        else -> i
    }

    private fun prune() {
        // Sólo se quitan apps cuyo paquete ya no existe para ningún perfil (no las que están momentáneamente no disponibles).
        val pm = ctx.packageManager
        fun gone(r: AppRef) = r.appKey !in repo.byKey && r.shortcutId == null &&
            runCatching { pm.getApplicationInfo(r.pkg, PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong())) }.isFailure
        val out = items.mapNotNull { i ->
            when (i.kind) {
                Kind.APP -> i.takeUnless { it.app?.let(::gone) == true }
                Kind.FOLDER -> dissolve(i.copy(children = i.children.filterNot(::gone)))
                Kind.WIDGET -> i
            }
        }
        if (out != items) commit(compact(out))
        allRefs().filter { it.shortcutId != null }.forEach(repo::loadShortcut)
    }

    private fun seed() {
        val out = ArrayList<HomeItem>()
        fun ref(pkgs: List<String>): AppRef? = pkgs.firstNotNullOfOrNull { p -> repo.apps.firstOrNull { it.pkg == p } }?.ref
        val used = HashSet<String>()
        fun take(cands: List<String>) = ref(cands.filter { it !in used })?.also { used += it.pkg }
        val roles = ctx.getSystemService(RoleManager::class.java)
        val fallback = ArrayDeque(listOfNotNull(
            resolve(Intent(Intent.ACTION_DIAL)), resolve(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))),
            resolve(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))), resolve(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
            "com.android.settings"
        ).distinct())
        check(roles != null)
        DefaultLayout.dock.take(Prefs.dockCount).forEachIndexed { i, c ->
            (take(c) ?: take(fallback.toList()))?.let { out += HomeItem(nextId++, Kind.APP, DOCK, i, 0, app = it) }
        }
        DefaultLayout.home.take(Prefs.columns).forEachIndexed { i, c ->
            (take(c) ?: take(fallback.toList()))?.let { out += HomeItem(nextId++, Kind.APP, 0, i, Prefs.rows - 1, app = it) }
        }
        commit(out)
    }

    private fun resolve(i: Intent) = ctx.packageManager.resolveActivity(i, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))?.activityInfo?.packageName
}

/** Distribución inicial. Lo que no esté instalado se completa con las apps predeterminadas del teléfono. */
object DefaultLayout {
    val dock = listOf(
        listOf("com.google.android.dialer"), listOf("com.google.android.apps.messaging"),
        listOf("com.android.chrome"), listOf("com.google.android.GoogleCamera")
    )
    val home = listOf(
        listOf("com.android.vending"), listOf("com.google.android.apps.photos"),
        listOf("com.google.android.apps.maps"), listOf("com.google.android.youtube")
    )
    val suggestionSeed = listOf(
        "com.google.android.deskclock", "com.google.android.gm", "com.google.android.apps.maps",
        "com.google.android.apps.messaging", "com.android.settings", "com.google.android.calendar"
    )
}
