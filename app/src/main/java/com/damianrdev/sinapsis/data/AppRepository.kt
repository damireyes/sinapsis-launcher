package com.damianrdev.sinapsis.data

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.text.Normalizer
import java.util.Calendar

class AppEntry(val info: LauncherActivityInfo, val serial: Long, val systemLabel: String, val label: String) {
    val component: ComponentName get() = info.componentName
    val pkg: String get() = component.packageName
    val user: UserHandle get() = info.user
    val key = keyOf(component.flattenToString(), serial)
    val searchKey = normalize(label)
    val ref get() = AppRef(component.flattenToString(), serial)

    companion object {
        fun keyOf(component: String, serial: Long) = "$component#$serial"
        fun normalize(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase()
    }
}

class AppRepository(private val ctx: Context) {
    val launcherApps: LauncherApps = ctx.getSystemService(LauncherApps::class.java)
    private val users: UserManager = ctx.getSystemService(UserManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val worker = Dispatchers.Default.limitedParallelism(4)

    var apps by mutableStateOf<List<AppEntry>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set
    var byKey by mutableStateOf<Map<String, AppEntry>>(emptyMap()); private set
    private val art = mutableStateMapOf<String, IconArt>()
    private val shortcutArt = mutableStateMapOf<String, IconArt>()
    private val shortcutLabels = mutableStateMapOf<String, String>()
    private var pack: IconPack? = null
    private var reloadJob: Job? = null
    var onPackageRemoved: ((String, Long) -> Unit)? = null
    var onLoaded: (() -> Unit)? = null

    private val usage = ctx.getSharedPreferences("usage", Context.MODE_PRIVATE)
    var suggestionsVersion by mutableStateOf(0); private set

    fun art(key: String): IconArt? = art[key]
    fun shortcutArt(ref: AppRef): IconArt? = shortcutArt[ref.key]
    fun shortcutLabel(ref: AppRef): String? = shortcutLabels[ref.key]
    fun userFor(serial: Long): UserHandle = users.getUserForSerialNumber(serial) ?: Process.myUserHandle()

    fun start() {
        launcherApps.registerCallback(object : LauncherApps.Callback() {
            override fun onPackageRemoved(pkg: String, user: UserHandle) {
                onPackageRemoved?.invoke(pkg, users.getSerialNumberForUser(user)); reload()
            }
            override fun onPackageAdded(pkg: String, user: UserHandle) = reload(pkg)
            override fun onPackageChanged(pkg: String, user: UserHandle) = reload(pkg)
            override fun onPackagesAvailable(p: Array<out String>?, user: UserHandle?, replacing: Boolean) = reload()
            override fun onPackagesUnavailable(p: Array<out String>?, user: UserHandle?, replacing: Boolean) = reload()
        })
        ctx.registerReceiver(object : BroadcastReceiver() {
            private var day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
            override fun onReceive(c: Context?, i: Intent?) {
                val d = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
                if (i?.action == Intent.ACTION_LOCALE_CHANGED) return reload()
                refreshDynamic(includeCalendar = d != day || i?.action != Intent.ACTION_TIME_TICK)
                day = d
            }
        }, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(Intent.ACTION_LOCALE_CHANGED)
        })
        reload()
    }

    /** Recarga la lista; [changed] fuerza a regenerar los íconos de ese paquete. */
    fun reload(changed: String? = null, allArt: Boolean = false) {
        reloadJob?.cancel()
        reloadJob = scope.launch {
            val list = withContext(worker) {
                val coll = Collator.getInstance()
                users.userProfiles.flatMap { u ->
                    val serial = users.getSerialNumberForUser(u)
                    runCatching { launcherApps.getActivityList(null, u) }.getOrDefault(emptyList()).map {
                        val sys = it.label.toString()
                        val key = AppEntry.keyOf(it.componentName.flattenToString(), serial)
                        AppEntry(it, serial, sys, Prefs.customLabel(key) ?: sys)
                    }
                }.sortedWith { a, b -> coll.compare(a.label, b.label) }
            }
            if (allArt) pack = withContext(worker) { IconPack.open(ctx, Prefs.iconPack) }
            else if (pack == null && Prefs.iconPack.isNotEmpty()) pack = withContext(worker) { IconPack.open(ctx, Prefs.iconPack) }
            apps = list
            byKey = list.associateBy { it.key }
            loaded = true
            onLoaded?.invoke()
            art.keys.retainAll(byKey.keys)
            list.filter { allArt || it.key !in art || it.pkg == changed }.forEach { e ->
                launch {
                    val a = withContext(worker) { runCatching { IconFactory.load(ctx, e.info, pack) }.getOrNull() }
                    if (a != null) art[e.key] = a
                }
            }
        }
    }

    private fun refreshDynamic(includeCalendar: Boolean) {
        apps.forEach { e ->
            val clock = e.pkg.contains("clock")
            if (!clock && !(includeCalendar && e.pkg.contains("calendar"))) return@forEach
            scope.launch {
                val a = withContext(worker) { if (IconFactory.isDynamic(e.info, ctx)) runCatching { IconFactory.load(ctx, e.info, pack) }.getOrNull() else null }
                if (a != null) art[e.key] = a
            }
        }
    }

    // ---- Accesos directos ----

    val hasShortcutPermission: Boolean get() = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

    suspend fun shortcuts(e: AppEntry): List<Pair<ShortcutInfo, android.graphics.drawable.Drawable?>> = withContext(worker) {
        if (!hasShortcutPermission) return@withContext emptyList()
        runCatching {
            val q = LauncherApps.ShortcutQuery().setPackage(e.pkg).setActivity(e.component).setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
            )
            launcherApps.getShortcuts(q, e.user).orEmpty()
                .sortedWith(compareBy({ !it.isDeclaredInManifest }, { it.rank })).take(5)
                .map { it to launcherApps.getShortcutIconDrawable(it, 480) }
        }.getOrDefault(emptyList())
    }

    fun loadShortcut(ref: AppRef) {
        if (ref.shortcutId == null || ref.key in shortcutArt || !hasShortcutPermission) return
        scope.launch {
            val r = withContext(worker) {
                runCatching {
                    val q = LauncherApps.ShortcutQuery().setPackage(ref.pkg).setShortcutIds(listOf(ref.shortcutId)).setQueryFlags(
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                    )
                    val s = launcherApps.getShortcuts(q, userFor(ref.serial))?.firstOrNull() ?: return@runCatching null
                    val d = launcherApps.getShortcutIconDrawable(s, 480) ?: return@runCatching null
                    (s.shortLabel ?: "").toString() to IconFactory.build(d)
                }.getOrNull()
            } ?: return@launch
            shortcutLabels[ref.key] = r.first
            shortcutArt[ref.key] = r.second
        }
    }

    fun pinShortcut(ref: AppRef, keep: List<AppRef>) {
        runCatching {
            val ids = (keep.filter { it.pkg == ref.pkg && it.serial == ref.serial }.mapNotNull { it.shortcutId } + listOfNotNull(ref.shortcutId)).distinct()
            launcherApps.pinShortcuts(ref.pkg, ids, userFor(ref.serial))
        }
    }

    // ---- Sugerencias (conteo local con decaimiento, nunca sale del teléfono) ----

    fun recordLaunch(key: String) {
        if (!Prefs.suggestions) { if (usage.all.isNotEmpty()) usage.edit().clear().apply(); return }
        val now = System.currentTimeMillis()
        val (score, last) = usageOf(key)
        val decayed = score * Math.pow(0.5, (now - last) / HALF_LIFE).toFloat() + 1f
        usage.edit().putString(key, "$decayed|$now").apply()
        suggestionsVersion++
    }

    private fun usageOf(key: String): Pair<Float, Long> {
        val p = usage.getString(key, null)?.split('|') ?: return 0f to System.currentTimeMillis()
        return (p[0].toFloatOrNull() ?: 0f) to (p.getOrNull(1)?.toLongOrNull() ?: 0L)
    }

    fun suggested(n: Int): List<AppEntry> {
        val now = System.currentTimeMillis()
        val hidden = Prefs.hiddenSet
        val visible = apps.filter { it.key !in hidden && it.pkg != ctx.packageName }
        val scored = visible.map { e -> e to usageOf(e.key).let { (s, t) -> s * Math.pow(0.5, (now - t) / HALF_LIFE) } }
            .filter { it.second > 0.01 }.sortedByDescending { it.second }.map { it.first }
        if (scored.size >= n) return scored.take(n)
        val seed = DefaultLayout.suggestionSeed.mapNotNull { p -> visible.firstOrNull { it.pkg == p } }
        return (scored + seed + visible).distinctBy { it.key }.take(n)
    }

    fun search(q: String): List<AppEntry> {
        val n = AppEntry.normalize(q.trim())
        if (n.isEmpty()) return emptyList()
        val hidden = Prefs.hiddenSet
        return apps.mapNotNull { e ->
            if (e.key in hidden) return@mapNotNull null
            val l = e.searchKey
            val s = when {
                l == n -> 100
                l.startsWith(n) -> 90
                l.split(' ', '-', '.', '_').any { it.startsWith(n) } -> 75
                l.contains(n) -> 60
                l.split(' ').mapNotNull { it.firstOrNull() }.joinToString("").startsWith(n) -> 50
                n.length >= 3 && subsequence(n, l) -> 30
                n.length >= 4 && e.pkg.contains(n) -> 20
                else -> return@mapNotNull null
            }
            e to s
        }.sortedWith(compareByDescending<Pair<AppEntry, Int>> { it.second }.thenByDescending { usageOf(it.first.key).first }.thenBy { it.first.label.length })
            .map { it.first }
    }

    private fun subsequence(q: String, s: String): Boolean {
        var i = 0
        for (c in s) if (i < q.length && c == q[i]) i++
        return i == q.length
    }

    private companion object { const val HALF_LIFE = 3.0 * 24 * 3600 * 1000 }
}
