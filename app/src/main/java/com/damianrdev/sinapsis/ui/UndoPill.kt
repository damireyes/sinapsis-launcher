package com.damianrdev.sinapsis.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.damianrdev.sinapsis.data.HomeItem
import com.damianrdev.sinapsis.fx.smooth
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Algo que se acaba de quitar del inicio y todavía puede volver. [after] identifica el estado al que se le puede aplicar. */
class Undo(val text: String, val before: List<HomeItem>, val after: List<HomeItem>, val page: Int, val widgetId: Int) {
    var closed by mutableStateOf(false)
}

private const val VISIBLE_MS = 5000L

/** Aviso con "Deshacer". Ocupa el lugar de los puntitos de página, así no tapa íconos. El contorno de luz es el tiempo que queda. */
@Composable
fun UndoPill(s: LauncherState) {
    val u = s.undo ?: return
    val c = MaterialTheme.colorScheme
    var spent by remember(u) { mutableFloatStateOf(0f) }
    // Con lectores de pantalla u otros ajustes de accesibilidad, el sistema pide más tiempo.
    val ms = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(VISIBLE_MS, containsText = true, containsControls = true) ?: VISIBLE_MS
    LaunchedEffect(u) {
        coroutineScope {
            // Si el inicio cambió por otra cosa, volver atrás pisaría ese cambio.
            val watch = launch { snapshotFlow { s.store.items }.first { it !== u.after }; if (!u.closed) s.expireUndo() }
            val clock = if (Anim.reduceMotion) null else launch {
                val t0 = withFrameNanos { it }
                while (spent < 1f) withFrameNanos { spent = ((it - t0) / 1e6f / ms).coerceIn(0f, 1f) }
            }
            delay(ms)
            watch.cancel(); clock?.cancel()
            s.expireUndo()
        }
    }
    Row(
        Modifier.layout { m, k ->
            val g = s.geo; val h = (44 * g.dp).roundToInt()
            val p = m.measure(Constraints(maxWidth = (k.maxWidth - 40 * g.dp).roundToInt().coerceAtLeast(0), minHeight = h, maxHeight = h))
            layout(0, 0) { p.place(((g.w - p.width) / 2).roundToInt(), (g.indicatorY - 2 * g.dp - h / 2f).roundToInt()) }
        }.graphicsLayer {
            val p = s.undoP.value; val k = (1f - p).coerceIn(0f, 1f)
            scaleX = 1f - 0.35f * (1f - p); scaleY = scaleX
            alpha = smooth(0f, 0.55f, p) * (1f - s.cover * 4f).coerceIn(0f, 1f) * (1f - s.launchP.value).coerceIn(0f, 1f) * (1f - s.folderP.value).coerceIn(0f, 1f)
            val b = k * 18.dp.toPx()
            renderEffect = if (b > 0.8f) BlurEffect(b, b, TileMode.Decal) else null
        }.background(c.surfaceContainerHigh, CircleShape).clip(CircleShape).drawWithCache {
            val w = 2.dp.toPx(); val i = w / 2
            val path = Path().apply { addRoundRect(RoundRect(i, i, size.width - i, size.height - i, CornerRadius(size.height / 2 - i))) }
            val pm = PathMeasure().apply { setPath(path, true) }
            val seg = Path(); val stroke = Stroke(w, cap = StrokeCap.Round)
            val light = Brush.horizontalGradient(listOf(Color(s.energy.a), Color(s.energy.b), Color(s.energy.c)))
            onDrawWithContent {
                drawContent()
                val len = pm.length; val cut = len * spent / 2
                seg.reset()
                if (len - 2 * cut > 1f) { pm.getSegment(cut, len - cut, seg, true); drawPath(seg, light, style = stroke) }
            }
        }.semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 20.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(u.text, color = c.onSurface, fontSize = 14.sp, maxLines = 1)
        Box(
            Modifier.padding(start = 6.dp).fillMaxHeight().clip(CircleShape).clickable(enabled = !u.closed, role = Role.Button) { s.undoRemoval() }.padding(horizontal = 14.dp),
            Alignment.Center
        ) { Text("Deshacer", color = c.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
    }
}
