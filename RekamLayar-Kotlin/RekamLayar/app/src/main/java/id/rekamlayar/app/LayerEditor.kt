package id.rekamlayar.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

const val L_TEXT = 0
const val L_EMOJI = 1
const val L_IMAGE = 2

/** Satu lapisan di atas video: teks, emoji (stiker), atau gambar/logo. Posisi dalam pecahan 0..1 dari bingkai. */
data class Layer(
    val id: Int,
    val kind: Int,
    val text: String = "",
    val color: Int = 0xFFFFFFFF.toInt(),
    val bmp: Bitmap? = null,
    val cx: Float = 0.5f,
    val cy: Float = 0.5f,
    val scale: Float = 1f,
    val startMs: Long = 0L,
    val endMs: Long = 0L,
)

/** Ukuran dasar lapisan sebagai pecahan sisi pendek bingkai (sama untuk pratinjau dan hasil akhir). */
fun layerFrac(kind: Int): Float = when (kind) {
    L_EMOJI -> 0.14f
    L_IMAGE -> 0.30f
    else -> 0.07f
}

/** Gambar lapisan menjadi bitmap seukuran di video akhir (dipakai saat menerapkan). */
fun renderLayerBitmap(l: Layer, shortSide: Int): Bitmap? {
    if (l.kind == L_IMAGE) {
        val src = l.bmp ?: return null
        val w = (shortSide * layerFrac(l.kind) * l.scale).toInt().coerceAtLeast(8)
        val h = (w * src.height / src.width.toFloat()).toInt().coerceAtLeast(8)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }
    if (l.text.isBlank()) return null
    val fontPx = shortSide * layerFrac(l.kind) * l.scale
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = l.color
        textSize = fontPx
        typeface = Typeface.DEFAULT_BOLD
        setShadowLayer(fontPx * 0.08f, 0f, fontPx * 0.04f, 0xCC000000.toInt())
    }
    val lines = l.text.split("\n")
    val pad = (fontPx * 0.2f).toInt()
    val fm = paint.fontMetrics
    val lineH = fm.descent - fm.ascent
    val w = (lines.maxOf { paint.measureText(it) } + pad * 2).toInt().coerceAtLeast(2)
    val h = (lineH * lines.size + pad * 2).toInt().coerceAtLeast(2)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    lines.forEachIndexed { i, s -> c.drawText(s, pad.toFloat(), pad + i * lineH - fm.ascent, paint) }
    return bmp
}

/** Buka gambar dari Uri, diperkecil supaya sisi terpanjang tidak lebih dari [maxDim]. */
fun loadBitmap(ctx: Context, uri: Uri, maxDim: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
}.getOrNull()

/** Taruh pusat anak di (cx, cy) pecahan dari area induk. */
private fun Modifier.centerAt(cx: Float, cy: Float): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        p.place((cx * constraints.maxWidth - p.width / 2f).roundToInt(), (cy * constraints.maxHeight - p.height / 2f).roundToInt())
    }
}

@Composable
private fun LayerItem(
    l: Layer, selected: Boolean, visible: Boolean, rectW: Float, rectH: Float,
    onSelect: (Int) -> Unit, onChange: (Layer) -> Unit,
) {
    val cur by rememberUpdatedState(l)
    val density = LocalDensity.current
    val short = minOf(rectW, rectH)
    val fontSp = with(density) { (short * layerFrac(l.kind) * l.scale).toSp() }
    Box(
        Modifier.centerAt(l.cx, l.cy)
            .alpha(if (visible) 1f else 0.35f)
            .then(if (selected) Modifier.border(1.5.dp, Accent, RoundedCornerShape(6.dp)) else Modifier)
            .pointerInput(l.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val c = cur
                    onSelect(c.id)
                    onChange(
                        c.copy(
                            cx = (c.cx + pan.x / rectW).coerceIn(0f, 1f),
                            cy = (c.cy + pan.y / rectH).coerceIn(0f, 1f),
                            scale = (c.scale * zoom).coerceIn(0.25f, 6f),
                        ),
                    )
                }
            }
            .pointerInput(l.id) { detectTapGestures { onSelect(cur.id) } }
            .padding(4.dp),
    ) {
        if (l.kind == L_IMAGE) {
            l.bmp?.let { b ->
                Image(b.asImageBitmap(), null, Modifier.width(with(density) { (short * layerFrac(L_IMAGE) * l.scale).toDp() }))
            }
        } else {
            Text(
                l.text, color = Color(l.color), fontSize = fontSp, fontWeight = FontWeight.Bold,
                style = TextStyle(shadow = Shadow(Color(0xCC000000), Offset(0f, 2f), 6f)),
            )
        }
    }
}

/** Lapisan di atas pratinjau video. Geser = pindah, cubit = ubah ukuran, ketuk = pilih. */
@Composable
fun LayerCanvas(
    layers: List<Layer>, selId: Int?, posMs: Float, rectW: Float, rectH: Float,
    onSelect: (Int) -> Unit, onChange: (Layer) -> Unit, modifier: Modifier = Modifier,
) {
    Box(modifier) {
        layers.forEach { l ->
            key(l.id) {
                val visible = posMs >= l.startMs && posMs <= l.endMs
                val selected = l.id == selId
                if (visible || selected) LayerItem(l, selected, visible, rectW, rectH, onSelect, onChange)
            }
        }
    }
}

val LAYER_COLORS = listOf(
    0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFFD60A.toInt(), 0xFFFF453A.toInt(),
    0xFF30D158.toInt(), 0xFF64D2FF.toInt(), 0xFFBF5AF2.toInt(), 0xFFFF9F0A.toInt(),
)

private val EMOJIS = listOf(
    "😀", "😂", "😍", "🥰", "😎", "🤩", "😭", "😡", "👍", "👏", "🙏", "💪",
    "🔥", "✨", "⭐", "❤️", "💯", "🎉", "🎁", "🏆", "🚀", "💡", "📌", "⚠️",
    "✅", "❌", "➡️", "⬅️", "⬆️", "⬇️", "👀", "💬", "📷", "🎵", "😴", "🤔",
)

@Composable
fun EmojiDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1C1C22),
        text = {
            Column {
                EMOJIS.chunked(6).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        row.forEach { e ->
                            Box(Modifier.size(44.dp).clip(CircleShape).clickable { onPick(e) }, contentAlignment = Alignment.Center) {
                                Text(e, fontSize = 26.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = Color(0xFF9A9AA5)) } },
    )
}

/** Dialog isi teks (boleh beberapa baris). */
@Composable
fun TextInputDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1C1C22),
        title = { Text(title, color = Color.White) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, maxLines = 4,
                placeholder = { Text("Tulis teks…", color = Color(0xFF9A9AA5)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = Accent, unfocusedBorderColor = Color(0xFF9A9AA5), cursorColor = Accent,
                ),
            )
        },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onOk(text) }) { Text("OK", color = Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = Color(0xFF9A9AA5)) } },
    )
}

@Composable
private fun AddChip(label: String, onClick: () -> Unit) {
    Text(
        label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Accent,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Accent.copy(alpha = 0.16f))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** Panel kendali lapisan: pilih lapisan, ukuran, warna teks, waktu muncul, hapus, lalu Terapkan. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayerPanel(
    layers: List<Layer>, selId: Int?, durMs: Long, posMs: Float,
    onSelect: (Int) -> Unit, onChange: (Layer) -> Unit, onDelete: (Int) -> Unit,
    onAddText: () -> Unit, onAddEmoji: () -> Unit, onAddImage: () -> Unit, onEditText: (Layer) -> Unit,
    onApply: () -> Unit, onCancel: () -> Unit,
) {
    val mut = Color(0xFF9A9AA5)
    val panel = Color(0xFF1C1C22)
    val sel = layers.firstOrNull { it.id == selId }
    Column(Modifier.fillMaxWidth().heightIn(max = 290.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            layers.forEach { l ->
                val s = l.id == selId
                val label = when (l.kind) {
                    L_IMAGE -> "Gambar"
                    else -> l.text.replace("\n", " ").take(8)
                }
                Text(
                    label, fontSize = 13.sp, color = if (s) Color.White else Color.White.copy(alpha = 0.8f), maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (s) Accent else panel)
                        .clickable { onSelect(l.id) }.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            AddChip("Aa", onAddText)
            AddChip("😀", onAddEmoji)
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(14.dp)).background(Accent.copy(alpha = 0.16f)).clickable(onClick = onAddImage),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Image, "Gambar atau logo", Modifier.size(22.dp), tint = Accent) }
        }
        if (sel != null) {
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Ukuran", fontSize = 13.sp, color = mut, modifier = Modifier.width(64.dp))
                Slider(
                    value = sel.scale, onValueChange = { onChange(sel.copy(scale = it)) }, valueRange = 0.25f..4f,
                    colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Color(0xFF3A3A44)),
                    modifier = Modifier.weight(1f),
                )
            }
            if (sel.kind == L_TEXT) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LAYER_COLORS.forEach { c ->
                        Box(
                            Modifier.size(28.dp).clip(CircleShape).background(Color(c))
                                .border(if (sel.color == c) 2.dp else 1.dp, if (sel.color == c) Accent else Color(0xFF55555F), CircleShape)
                                .clickable { onChange(sel.copy(color = c)) },
                        )
                    }
                }
            }
            if (sel.kind != L_IMAGE) {
                Row(Modifier.padding(top = 8.dp)) {
                    Text(
                        "Ubah teks", fontSize = 13.sp, color = Accent, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onEditText(sel) }.padding(vertical = 6.dp, horizontal = 4.dp),
                    )
                }
            }
            Text(
                "Muncul: " + mmss((sel.startMs / 1000).toInt()) + " sampai " + mmss((sel.endMs / 1000).toInt()),
                Modifier.padding(top = 6.dp), fontSize = 13.sp, color = mut,
            )
            RangeSlider(
                value = sel.startMs.toFloat()..maxOf(sel.endMs, sel.startMs + 100L).toFloat(),
                onValueChange = { r -> onChange(sel.copy(startMs = r.start.toLong(), endMs = r.endInclusive.toLong())) },
                valueRange = 0f..durMs.toFloat().coerceAtLeast(1000f),
                colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Color(0xFF3A3A44)),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Mulai di penanda", fontSize = 13.sp, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(panel)
                        .clickable { onChange(sel.copy(startMs = posMs.toLong().coerceAtMost(sel.endMs - 100L).coerceAtLeast(0L))) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
                Text(
                    "Akhir di penanda", fontSize = 13.sp, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(panel)
                        .clickable { onChange(sel.copy(endMs = posMs.toLong().coerceAtLeast(sel.startMs + 100L).coerceAtMost(durMs))) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { onDelete(sel.id) }) { Icon(Icons.Outlined.Delete, "Hapus lapisan", tint = Color(0xFFFF453A)) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(panel).clickable(onClick = onCancel),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Close, "Batal", tint = Color.White) }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Accent).clickable(onClick = onApply),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Check, "Terapkan", tint = Color.White) }
        }
    }
}
