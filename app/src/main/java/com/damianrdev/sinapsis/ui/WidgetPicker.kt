package com.damianrdev.sinapsis.ui

import android.appwidget.AppWidgetProviderInfo
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.damianrdev.sinapsis.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Group(val pkg: String, val name: String, val icon: Bitmap?, val list: List<AppWidgetProviderInfo>)

@Composable
fun WidgetPicker(s: LauncherState, pal: Palette) {
    val g = s.geo; val c = MaterialTheme.colorScheme
    val enter = remember { Anim(s.scope, 0f) }
    LaunchedEffect(Unit) { enter.to(1f) }
    var open by remember { mutableStateOf<String?>(null) }
    val groups by produceState(emptyList<Group>()) {
        value = withContext(Dispatchers.IO) {
            val pm = s.activity.packageManager
            s.activity.widgets.manager.installedProviders.filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 && it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0 }
                .groupBy { it.provider.packageName }.map { (p, l) ->
                    val ai = runCatching { pm.getApplicationInfo(p, 0) }.getOrNull()
                    Group(p, ai?.loadLabel(pm)?.toString() ?: p, runCatching { pm.getApplicationIcon(p).toBitmap(120, 120) }.getOrNull(), l)
                }.sortedBy { it.name.lowercase() }
        }
    }
    Column(
        Modifier.at(Rect(0f, g.sheetTop, g.w, g.h)).graphicsLayer { translationY = (1f - enter.value) * g.h; alpha = enter.value.coerceIn(0f, 1f) }
            .background(c.surfaceContainer.copy(alpha = if (Prefs.glassBlur > 0.01f) 0.88f else 1f), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).pointerInput(Unit) { detectTapGestures { } }
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Widgets", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, color = c.onSurface)
            IconButton({ s.showSheet(null) }) { Icon(Icons.Rounded.Close, "Cerrar", tint = c.onSurface) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 60.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(groups, { it.pkg }) { gr ->
                Column(Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.surfaceBright.copy(alpha = 0.7f))) {
                    Row(Modifier.fillMaxWidth().clickable { open = if (open == gr.pkg) null else gr.pkg }.padding(16.dp, 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        gr.icon?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.size(40.dp)) }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(gr.name, color = c.onSurface, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (gr.list.size == 1) "1 widget" else "${gr.list.size} widgets", color = c.onSurfaceVariant, fontSize = 13.sp)
                        }
                        Icon(Icons.Rounded.ExpandMore, null, Modifier.rotate(if (open == gr.pkg) 180f else 0f), c.onSurfaceVariant)
                    }
                    if (open == gr.pkg) Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp, 0.dp, 12.dp, 16.dp), Arrangement.spacedBy(10.dp)) { gr.list.forEach { Preview(s, it) } }
                }
            }
        }
    }
}

@Composable
private fun Preview(s: LauncherState, info: AppWidgetProviderInfo) {
    val c = MaterialTheme.colorScheme
    val (w, h) = remember(info) { s.activity.widgets.spans(info) }
    val bmp by produceState<Bitmap?>(null, info) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val d = info.loadPreviewImage(s.activity, 0) ?: info.loadIcon(s.activity, 0) ?: return@runCatching null
                val iw = d.intrinsicWidth.coerceAtLeast(1); val ih = d.intrinsicHeight.coerceAtLeast(1)
                val k = minOf(1f, 620f / maxOf(iw, ih))
                d.toBitmap((iw * k).toInt().coerceAtLeast(1), (ih * k).toInt().coerceAtLeast(1))
            }.getOrNull()
        }
    }
    Column(Modifier.width(176.dp).clip(RoundedCornerShape(20.dp)).background(c.surfaceContainerHighest).clickable { s.activity.widgets.add(info) }.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(128.dp), Alignment.Center) { bmp?.let { Image(remember(it) { it.asImageBitmap() }, null, Modifier.fillMaxWidth().height(128.dp), contentScale = ContentScale.Fit) } }
        Text(info.loadLabel(s.activity.packageManager), Modifier.padding(top = 8.dp), color = c.onSurface, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$w × $h", color = c.onSurfaceVariant, fontSize = 12.sp)
    }
}
