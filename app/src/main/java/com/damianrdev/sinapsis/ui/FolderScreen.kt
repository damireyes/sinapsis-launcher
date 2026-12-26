package com.damianrdev.sinapsis.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.damianrdev.sinapsis.data.AppRef
import com.damianrdev.sinapsis.data.Kind
import com.damianrdev.sinapsis.data.Prefs
import com.damianrdev.sinapsis.fx.Xform
import com.damianrdev.sinapsis.fx.smooth
import kotlin.math.ceil
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

@Composable
fun FolderScreen(s: LauncherState, pal: Palette) {
    val id = s.folderId ?: return
    val item = s.store.byId(id)
    if (item == null || item.kind != Kind.FOLDER) { LaunchedEffect(id) { s.closeFolder() }; return }
    val g = s.geo
    val cols = if (item.children.size <= 9) 3 else 4
    val rows = ceil(item.children.size / cols.toFloat()).toInt()
    val cellH = 112 * g.dp; val head = 72 * g.dp; val pad = 18 * g.dp
    val w = g.w - 2 * 28 * g.dp
    val h = min(head + rows * cellH + pad, g.h * 0.62f)
    val from = s.iconBounds(item)
    val cy = (from.center.y).coerceIn(g.top + h / 2, g.dockY - 60 * g.dp - h / 2 + 40 * g.dp)
    val to = Rect(28 * g.dp, cy - h / 2, 28 * g.dp + w, cy + h / 2)
    LaunchedEffect(to, from) { snapshotFlow { s.folderP.value.coerceIn(0f, 1f) }.collect { s.folderRect = lerp(from, to, it) } }
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val c = MaterialTheme.colorScheme

    Box(Modifier.fillMaxSize().pointerInput(id) { detectTapGestures { s.closeFolder() } })
    // El vidrio crece desde el ícono hasta el panel; recién entonces el contenido entra en foco.
    Box(Modifier.at(to).drawBehind {
        val p = s.folderP.value
        val r = lerp(from, to, p); val open = p.coerceIn(0f, 1f)
        val tint = surface.copy(alpha = (if (s.ownBackground || Prefs.glassBlur > 0.01f) 0.74f else 0.96f) * smooth(0f, 0.5f, p)).toArgb()
        val corner = from.width / 2 * folderCorner(Prefs.homeShape) * (1 - open) + 36 * g.dp * open
        drawIntoCanvas {
            val n = it.nativeCanvas
            n.save(); n.translate(r.left - to.left, r.top - to.top)
            s.glass.draw(n, r.width, r.height, corner, tint, s.tilt.x, s.tilt.y, 1f, smooth(0f, 0.12f, p), s.backdrop, r.left, r.top,
                glow = sin(open * PI.toFloat()) * (Prefs.glow * 1.5f).coerceAtMost(1f), phase = 0.1f + open * 0.9f)
            n.restore()
        }
    })
    Column(
        Modifier.at(to).graphicsLayer {
            val p = s.folderP.value; val k = 1f - smooth(0.25f, 1f, p)
            scaleX = 1f - 0.35f * k; scaleY = scaleX
            translationX = (from.center.x - to.center.x) * k * 0.6f; translationY = (from.center.y - to.center.y) * k * 0.6f
            alpha = smooth(0.30f, 0.85f, p)
        }.pointerInput(id) { detectTapGestures { } }
    ) {
        var title by remember(id) { mutableStateOf(item.title) }
        val fm = LocalFocusManager.current
        Box(Modifier.fillMaxWidth().height(72.dp), Alignment.Center) {
            if (title.isEmpty()) Text("Editar nombre", color = c.onSurfaceVariant, fontSize = 20.sp)
            BasicTextField(
                title, { title = it; s.store.rename(id, it.trim()) }, Modifier.fillMaxWidth().padding(horizontal = 24.dp), singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge.copy(color = c.onSurface, textAlign = TextAlign.Center, fontSize = 20.sp), cursorBrush = SolidColor(c.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { fm.clearFocus() })
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            item.children.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth().height(112.dp)) {
                    row.forEach { ref -> key(ref.key) { FolderIcon(s, pal, id, ref, Modifier.weight(1f)) } }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun FolderIcon(s: LauncherState, pal: Palette, folder: Long, ref: AppRef, modifier: Modifier) {
    val g = s.geo
    val measurer = rememberTextMeasurer(1)
    val label = s.labelOf(ref)
    val color = MaterialTheme.colorScheme.onSurface
    var pos by remember { mutableStateOf(Offset.Zero) }
    var width by remember { mutableStateOf(0) }
    var press by remember { mutableStateOf(false) }
    val t = remember { Xform() }
    val rad = 29 * g.dp; val cy = rad + 10 * g.dp
    val text = remember(label, width, color) {
        if (width == 0) null else measurer.measure(label, labelStyle(pal, Prefs.labelScale, false).copy(color = color), TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints.fixedWidth(width))
    }
    fun bounds() = Rect(Offset(pos.x + width / 2f, pos.y + cy), rad)
    Spacer(
        modifier.height(112.dp).onGloballyPositioned { pos = it.positionInRoot(); width = it.size.width }
            .semantics { contentDescription = label; role = Role.Button; onClick { s.open(ref, bounds()); true } }
            .pointerInput(ref.key) {
                detectTapGestures(
                    onPress = { press = true; tryAwaitRelease(); press = false },
                    onLongPress = { o ->
                        s.haptic(HapticFeedbackConstants.LONG_PRESS)
                        val e = if (ref.shortcutId == null) s.repo.byKey[ref.appKey] else null
                        s.armed = Armed(s.store.newDragItem(ref), e, pos + o, bounds().center, Source.FOLDER, folder)
                        s.openPopup(PopupUi(bounds(), null, e, Source.FOLDER, folder))
                    },
                    onTap = { s.open(ref, bounds()) }
                )
            }
            .drawBehind {
                if (s.drag?.source == Source.FOLDER && s.drag?.item?.app?.key == ref.key) return@drawBehind
                t.reset(); if (press) t.scale = 0.92f
                t.ry = s.tilt.x * 0.07f; t.rx = -s.tilt.y * 0.07f
                val p = s.folderP.value
                t.blur = 1f - smooth(0.45f, 1f, p); t.glow = smooth(0.4f, 0.7f, p) * t.blur
                drawTile(s, pal, ref, emptyList(), false, pos.x, pos.y, size.width, size.height, size.width / 2, cy, rad, t)
                text?.let { drawLabel(it, Offset(0f, cy + rad + 7 * g.dp), 1f - t.blur) }
            }
    )
}
