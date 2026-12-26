package com.damianrdev.sinapsis.ui

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.AlarmClock
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.fx.Xform
import com.damianrdev.sinapsis.fx.smooth
import com.damianrdev.sinapsis.system.Actions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/** Transparencia compartida por los elementos fijos del inicio. */
fun LauncherState.fixedAlpha() = (1f - cover * 5f).coerceIn(0f, 1f) * (1f - launchP.value) * (1f - folderP.value.coerceIn(0f, 1f))

@Composable
fun SearchBar(s: LauncherState, pal: Palette) {
    val r = s.geo.searchRect
    val tint = Color(pal.glass)
    // En espacio perceptual (≈ raíz de la luminancia), que es donde se mezcla lo que se ve.
    val lum = sqrt(s.barLum) * (1f - tint.alpha) + sqrt(tint.luminance()) * tint.alpha
    val ink = if (lum < 0.6f) Color(0xFFF1F1F7) else Color(0xFF3A3D4A)
    Row(
        Modifier.at(r).graphicsLayer { alpha = s.fixedAlpha(); translationY = -s.drawer.value * 60.dp.toPx() }
            .drawBehind {
                // Al volver, la energía da una vuelta por el contorno y se apaga.
                val k = s.pulse.value
                val on = if (k >= 1f) 0f else smooth(0f, 0.18f, k) * (1f - smooth(0.55f, 1f, k)) * (Prefs.glow * 1.5f).coerceAtMost(1f)
                drawIntoCanvas { s.glass.draw(it.nativeCanvas, size.width, size.height, size.height / 2, pal.glass, s.tilt.x, s.tilt.y, 1f, 1f, s.backdrop, r.left, r.top, on, 0.25f + k * 1.6f) }
            }
            .clip(CircleShape).clickable(remember { MutableInteractionSource() }, null, enabled = !s.overlayOpen) { Actions.googleSearch(s.activity) }
            .semantics { contentDescription = "Buscar en la web" }
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, Modifier.size(28.dp).padding(1.dp), ink)
        Spacer(Modifier.weight(1f))
        BarButton(Icons.Outlined.ImageSearch, "Modo IA", ink) { Actions.aiMode(s.activity) }
        BarButton(Icons.Rounded.Mic, "Búsqueda por voz", ink) { Actions.voice(s.activity) }
        BarButton(Icons.Outlined.CenterFocusWeak, "Búsqueda con cámara", ink) { Actions.lens(s.activity) }
    }
}

@Composable
fun BarButton(icon: ImageVector, desc: String, tint: Color, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick), Alignment.Center) { Icon(icon, desc, Modifier.size(25.dp), tint) }

@Composable
fun Glance(s: LauncherState, pal: Palette) {
    val g = s.geo
    val r = g.rect(0, 0, 0, g.cols, 1)
    val t = remember { Xform() }
    val visible = s.current == 0
    val mod = Modifier.at(if (visible) r else r.translate(0f, -2 * g.h)).graphicsLayer {
        // Va con la primera página: usa la misma escena, simplificada a capa.
        s.transform(0, r.center.x, r.center.y, t)
        val k = s.camera.dist / (s.camera.dist - t.z).coerceAtLeast(1f)
        translationX = (r.center.x + t.x - s.camera.cx) * k + s.camera.cx - r.center.x
        translationY = (r.center.y + t.y - s.camera.cy) * k + s.camera.cy - r.center.y + if (visible) 0f else 2 * g.h
        scaleX = k; scaleY = k; alpha = t.alpha.coerceIn(0f, 1f) * if (s.drag != null) 1f - s.lift.value.coerceIn(0f, 1f) else 1f // deja lugar a "Quitar"
        rotationY = Math.toDegrees(t.ry.toDouble()).toFloat(); rotationX = -Math.toDegrees(t.rx.toDouble()).toFloat()
        cameraDistance = 14f
        val b = t.blur * 26.dp.toPx()
        renderEffect = if (b > 0.8f) BlurEffect(b, b, TileMode.Decal) else null
    }
    val wid = Prefs.glanceWidget
    val view = remember(wid) { if (wid != -1) s.activity.widgets.view(wid) else null }
    if (view != null) {
        LaunchedEffect(r.size) { s.activity.widgets.resize(wid, r.width / g.dp, r.height / g.dp) }
        AndroidView({ (view.parent as? android.view.ViewGroup)?.removeView(view); view }, mod)
        return
    }
    val ctx = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var charging by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(Unit) {
        val rc = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                if (i?.action == Intent.ACTION_BATTERY_CHANGED) {
                    val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                    charging = if (plugged) i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100) else null
                } else tick++
            }
        }
        ctx.registerReceiver(rc, IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED); addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED); addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        })
        onDispose { ctx.unregisterReceiver(rc) }
    }
    val date = remember(tick, s.labelTick) {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM"), Locale.getDefault()).format(Date()).replaceFirstChar { it.uppercase() }
    }
    val alarm = remember(tick, s.labelTick) {
        ctx.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.takeIf { it - System.currentTimeMillis() in 0..(18 * 3600_000L) }?.let { DateFormat.getTimeFormat(ctx).format(Date(it)) }
    }
    val sh = if (pal.label == Color.White) Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 10f) else Shadow.None
    val style = TextStyle(color = pal.label, fontFamily = PixelFont, fontSize = 22.sp, shadow = sh)
    Column(mod.padding(start = 11.dp), Arrangement.Center) {
        val quiet = remember { MutableInteractionSource() }
        Text(date, Modifier.clickable(quiet, null) { Actions.start(ctx, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)) }, style = style)
        val icon: ImageVector?; val sub: String?
        when {
            charging != null -> { icon = Icons.Outlined.BatteryChargingFull; sub = "Cargando · $charging %" }
            alarm != null -> { icon = Icons.Outlined.Alarm; sub = alarm }
            else -> { icon = null; sub = null }
        }
        if (sub != null) Row(Modifier.padding(top = 4.dp).clickable(quiet, null) { Actions.start(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)) }, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon!!, null, Modifier.size(18.dp), pal.label); Spacer(Modifier.width(6.dp))
            Text(sub, style = style.copy(fontSize = 16.sp))
        }
    }
}
