package com.damianrdev.sinapsis.ui

import androidx.compose.material.icons.outlined.Apps
import com.damianrdev.sinapsis.data.DrawerFx
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.damianrdev.sinapsis.data.AppEntry
import com.damianrdev.sinapsis.data.Background
import com.damianrdev.sinapsis.data.Kind
import com.damianrdev.sinapsis.data.PageFx
import com.damianrdev.sinapsis.data.Particles
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.fx.smooth
import com.damianrdev.sinapsis.system.Actions
import kotlin.math.roundToInt

private class MenuRow(val icon: ImageVector?, val text: String, val image: Drawable? = null, val keepOpen: Boolean = false, val action: () -> Unit)

@Composable
fun PopupLayer(s: LauncherState, pal: Palette) {
    val p = s.popup; val at = s.menuAt
    if (p == null && at == null) return
    val g = s.geo
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { s.closePopup() } })
    if (at != null) {
        val rows = listOf(
            MenuRow(Icons.Outlined.ViewInAr, "Transición: ${Prefs.pageFx.title}", keepOpen = true) { Prefs.pageFx = PageFx.entries[(Prefs.pageFx.ordinal + 1) % PageFx.entries.size]; s.haptic(HapticFeedbackConstants.SEGMENT_TICK) },
            MenuRow(Icons.Outlined.Apps, "Cajón: ${Prefs.drawerFx.title}", keepOpen = true) { Prefs.drawerFx = DrawerFx.opening.let { it[(it.indexOf(Prefs.drawerFx) + 1) % it.size] }; s.haptic(HapticFeedbackConstants.SEGMENT_TICK) },
            MenuRow(Icons.Outlined.AutoAwesome, "Partículas: ${Prefs.particles.title}", keepOpen = true) { Prefs.particles = Particles.entries[(Prefs.particles.ordinal + 1) % Particles.entries.size]; s.haptic(HapticFeedbackConstants.SEGMENT_TICK) },
            MenuRow(Icons.Outlined.Palette, "Fondo de pantalla y estilo") { Actions.wallpaperPicker(s.activity) },
            MenuRow(Icons.Outlined.Widgets, "Widgets") { s.showSheet(Sheet.WIDGETS) },
            MenuRow(Icons.Outlined.Settings, "Ajustes del launcher") { Actions.settings(s.activity) }
        )
        Menu(s, Rect(at, 8 * g.dp), listOf(rows.take(3), rows.drop(3)))
        return
    }
    p ?: return
    val item = p.item; val e = p.entry
    var shortcuts by remember(p) { mutableStateOf<List<Pair<ShortcutInfo, Drawable?>>>(emptyList()) }
    LaunchedEffect(p) { if (e != null) shortcuts = s.repo.shortcuts(e) }
    val b = p.anchor
    val rows = buildList {
        when {
            item?.kind == Kind.WIDGET -> {
                add(MenuRow(Icons.Outlined.AspectRatio, "Cambiar tamaño") { s.resizing = item.id })
                if (s.activity.widgets.info(item.widgetId)?.configure != null) add(MenuRow(Icons.Outlined.Tune, "Configurar") { s.activity.widgets.reconfigure(item.widgetId) })
                add(MenuRow(Icons.Outlined.RemoveCircleOutline, "Quitar") { s.remove(item) })
            }
            item?.kind == Kind.FOLDER -> {
                add(MenuRow(Icons.Outlined.Edit, "Cambiar nombre") { s.openFolder(item.id) })
                add(MenuRow(Icons.Outlined.RemoveCircleOutline, "Quitar carpeta") { s.remove(item) })
            }
            else -> {
                if (e != null) {
                    add(MenuRow(Icons.Outlined.Info, "Información de la app") { s.appInfo(e, b) })
                    add(MenuRow(Icons.Outlined.Edit, "Editar") { s.editing = e })
                    if (p.source == Source.DRAWER) add(MenuRow(Icons.Outlined.ViewInAr, "Agregar al inicio") {
                        val i = s.store.addApp(e.ref, s.current); s.closeDrawer(); if (i.page != s.current) s.goTo(i.page)
                    })
                    if (s.canUninstall(e)) add(MenuRow(Icons.Outlined.Delete, "Desinstalar") { s.uninstall(e) })
                }
                if (item != null) add(MenuRow(Icons.Outlined.RemoveCircleOutline, "Quitar del inicio") { s.remove(item) })
            }
        }
    }
    val sc = shortcuts.map { (i, d) -> MenuRow(null, (i.shortLabel ?: i.longLabel ?: "").toString(), d) { s.openShortcut(i, b) } }
    Menu(s, b, listOf(sc, rows).filter { it.isNotEmpty() })
}

/** Menú segmentado: brota del lado del ícono y entra en foco. */
@Composable
private fun Menu(s: LauncherState, anchor: Rect, groups: List<List<MenuRow>>) {
    val g = s.geo; val c = MaterialTheme.colorScheme
    val above = anchor.center.y > g.h * 0.48f
    val left = anchor.center.x < g.w / 2
    Column(
        Modifier.layout { m, k ->
            val p = m.measure(k.copy(minWidth = 0, minHeight = 0, maxHeight = (g.h * 0.7f).toInt()))
            val pad = 14 * g.dp
            val x = (if (left) anchor.left - 6 * g.dp else anchor.right + 6 * g.dp - p.width).coerceIn(pad, (g.w - p.width - pad).coerceAtLeast(pad))
            val y = (if (above) anchor.top - p.height - 12 * g.dp else anchor.bottom + 12 * g.dp + if (anchor.height > 20 * g.dp) 20 * g.dp else 0f).coerceIn(g.top * 0.8f, (g.h - p.height - 30 * g.dp).coerceAtLeast(g.top * 0.8f))
            layout(0, 0) { p.place(x.roundToInt(), y.roundToInt()) }
        }.graphicsLayer {
            val p = s.popupP.value
            transformOrigin = TransformOrigin(if (left) 0.15f else 0.85f, if (above) 1f else 0f)
            val k = (1f - p).coerceIn(0f, 1f)
            scaleX = 1f - 0.45f * (1f - p); scaleY = scaleX
            alpha = smooth(0f, 0.55f, p)
            val b = k * 22.dp.toPx()
            renderEffect = if (b > 0.8f) BlurEffect(b, b, TileMode.Decal) else null
        }.width(264.dp),
        Arrangement.spacedBy(8.dp)
    ) {
        (if (above) groups else groups.reversed()).forEach { rows ->
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(2.dp)) {
                rows.forEachIndexed { i, r ->
                    val big = 28.dp; val small = 8.dp
                    val shape = RoundedCornerShape(if (i == 0) big else small, if (i == 0) big else small, if (i == rows.size - 1) big else small, if (i == rows.size - 1) big else small)
                    Row(
                        Modifier.fillMaxWidth().background(c.surfaceContainerHigh, shape).clip(shape)
                            .clickable { s.armed = null; if (!r.keepOpen) s.closePopup(); r.action() }.height(54.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (r.image != null) { val bmp = remember(r.image) { r.image.toBitmap(96, 96).asImageBitmap() }; Image(bmp, null, Modifier.size(30.dp)) }
                        else r.icon?.let { Icon(it, null, Modifier.padding(3.dp).size(24.dp), c.primary) }
                        Spacer(Modifier.width(14.dp))
                        Text(r.text, color = c.onSurface, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun EditDialog(s: LauncherState, e: AppEntry) {
    val c = MaterialTheme.colorScheme
    var name by remember(e.key) { mutableStateOf(Prefs.customLabel(e.key) ?: e.systemLabel) }
    var hidden by remember(e.key) { mutableStateOf(e.key in Prefs.hiddenSet) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { s.editing = null } }.imePadding(), Alignment.Center) {
        Column(Modifier.padding(28.dp).fillMaxWidth().background(c.surfaceContainerHigh, RoundedCornerShape(32.dp)).pointerInput(Unit) { detectTapGestures { } }.padding(24.dp)) {
            Text("Editar ${e.systemLabel}", style = MaterialTheme.typography.titleLarge, color = c.onSurface)
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true, shape = RoundedCornerShape(18.dp))
            Row(Modifier.padding(top = 14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Ocultar del cajón", Modifier.weight(1f), color = c.onSurface); Switch(hidden, { hidden = it })
            }
            Row(Modifier.padding(top = 18.dp).fillMaxWidth(), Arrangement.End) {
                TextButton({ Prefs.rename(e.key, null); s.repo.reload(); s.editing = null }) { Text("Restablecer") }
                Spacer(Modifier.width(8.dp))
                Button({ Prefs.rename(e.key, name.takeIf { it.trim() != e.systemLabel }); Prefs.setHidden(e.key, hidden); s.repo.reload(); s.editing = null }) { Text("Guardar") }
            }
        }
    }
}

/** Primer arranque: los accesos son opcionales y cada uno explica para qué sirve. */
@Composable
fun Welcome(s: LauncherState, pal: Palette) {
    val c = MaterialTheme.colorScheme
    val g = s.geo
    s.labelTick
    val isHome = Actions.isDefaultHome(s.activity)
    val dots = com.damianrdev.sinapsis.system.NotificationDots.enabled(s.activity)
    Column(
        Modifier.at(Rect(0f, g.sheetTop, g.w, g.h)).background(c.surfaceContainer.copy(alpha = if (Prefs.glassBlur > 0.01f) 0.86f else 1f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .pointerInput(Unit) { detectTapGestures { } }.padding(24.dp)
    ) {
        Spacer(Modifier.height(20.dp))
        Text("Tu inicio, con otra energía", style = MaterialTheme.typography.displaySmall, color = c.onSurface)
        Text("Todo lo de abajo es opcional y se puede cambiar después.", Modifier.padding(top = 8.dp, bottom = 22.dp), color = c.onSurfaceVariant)
        Step("Usar como pantalla de inicio", "Habilita los accesos directos de las apps y el botón de inicio.", isHome) { s.activity.requestHomeRole() }
        Step("Clima y eventos de Google", "Muestra el “De un vistazo” original.", Prefs.glanceWidget != -1) { s.activity.widgets.useGoogleGlance() }
        Step("Puntos de notificación", "Cuenta avisos por app; no lee su contenido.", dots) { Actions.notificationAccess(s.activity) }
        Spacer(Modifier.weight(1f))
        Button({ Prefs.onboarded = true; s.showSheet(null) }, Modifier.fillMaxWidth().padding(bottom = 24.dp).height(60.dp), shape = RoundedCornerShape(24.dp)) { Text("Empezar", fontSize = 18.sp) }
    }
}

@Composable
private fun Step(title: String, body: String, done: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.padding(vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (done) c.primaryContainer else c.surfaceBright).clickable(enabled = !done, onClick = onClick).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.onSurface, fontSize = 17.sp); Text(body, Modifier.padding(top = 3.dp), color = c.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Spacer(Modifier.width(14.dp))
        Text(if (done) "Listo" else "Activar", color = c.primary, fontSize = 15.sp)
    }
}
