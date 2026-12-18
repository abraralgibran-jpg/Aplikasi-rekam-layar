package id.rekamlayar.app

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val EdBg = Color(0xFF0F0F12)
private val EdPanel = Color(0xFF1C1C22)
private val EdMut = Color(0xFF9A9AA5)

/** Alat di dalam editor (hanya ikon, seperti editor video pada umumnya). */
private enum class EdTool(val icon: ImageVector, val desc: String) {
    TRIM(Icons.Outlined.ContentCut, "Pangkas"),
    ENHANCE(Icons.Outlined.AutoAwesome, "Jernihkan"),
    ADD_AUDIO(Icons.Outlined.LibraryMusic, "Tambah audio"),
    MUTE(Icons.Outlined.VolumeOff, "Hapus suara"),
    ROTATE(Icons.Outlined.RotateRight, "Putar 90°"),
    SPEED(Icons.Outlined.Speed, "Kecepatan"),
    FRAME(Icons.Outlined.PhotoCamera, "Ambil gambar"),
    AUDIO(Icons.Outlined.Audiotrack, "Ambil audio"),
}

@Composable
private fun ToolBtn(t: EdTool, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(50.dp).clip(CircleShape)
            .background(if (selected) Accent else EdPanel).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(t.icon, t.desc, Modifier.size(24.dp), tint = Color.White) }
}

@Composable
private fun ChoiceDialog(
    items: List<Pair<String, Double>>, note: String, onDismiss: () -> Unit, onPick: (Double) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EdPanel,
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items.forEach { (label, value) ->
                        Box(
                            Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(16.dp))
                                .background(Accent.copy(alpha = 0.18f)).clickable { onPick(value) },
                            contentAlignment = Alignment.Center,
                        ) { Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Accent) }
                    }
                }
                Text(note, Modifier.padding(top = 12.dp), fontSize = 12.sp, color = EdMut)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = EdMut) } },
    )
}

/** Deretan gambar kecil dari video untuk garis waktu. */
private fun filmstrip(ctx: Context, uri: Uri, n: Int): List<Bitmap> {
    val out = ArrayList<Bitmap>()
    val mr = MediaMetadataRetriever()
    runCatching {
        mr.setDataSource(ctx, uri)
        val d = (mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
        for (i in 0 until n) {
            val t = if (d > 0) d * i / n else 0L
            val b = mr.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
            val hh = 96
            val ww = maxOf(1, b.width * hh / maxOf(1, b.height))
            val sc = Bitmap.createScaledBitmap(b, ww, hh, true)
            if (sc !== b) b.recycle()
            out.add(sc)
        }
    }
    runCatching { mr.release() }
    return out
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Timeline(
    frames: List<Bitmap>, dur: Float, pos: Float,
    onSeek: (Float) -> Unit, onSeekDone: () -> Unit,
    trim: Boolean, range: ClosedFloatingPointRange<Float>, onRange: (ClosedFloatingPointRange<Float>) -> Unit,
) {
    val sl = SliderDefaults.colors(
        thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Color(0xFF3A3A44),
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(10.dp)).background(EdPanel)) {
            Row(Modifier.fillMaxSize()) {
                frames.forEach { b ->
                    Image(b.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                }
            }
            if (trim) {
                Box(Modifier.fillMaxHeight().width(maxWidth * (range.start / dur)).background(Color(0xB3000000)))
                Box(
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                        .width(maxWidth * (1f - range.endInclusive / dur)).background(Color(0xB3000000)),
                )
            }
            Box(
                Modifier.offset(x = maxWidth * (pos / dur).coerceIn(0f, 1f)).fillMaxHeight()
                    .width(2.dp).background(Color.White),
            )
        }
        if (trim) {
            RangeSlider(value = range, onValueChange = onRange, valueRange = 0f..dur, colors = sl)
        }
        Slider(
            value = pos.coerceIn(0f, dur), onValueChange = onSeek, onValueChangeFinished = onSeekDone,
            valueRange = 0f..dur, colors = sl,
        )
    }
}

/**
 * Editor video layar penuh: pratinjau, garis waktu, dan alat berupa ikon di bawah.
 * Setiap alat menghasilkan versi baru di file sementara (bisa diurungkan); baru masuk Koleksi saat Simpan.
 */
@Composable
fun EditorScreen(m: Item, toast: (String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val stack = remember { mutableStateListOf(m.uri) }
    val cur = stack.last()
    var durMs by remember { mutableStateOf(m.durMs.coerceAtLeast(1L)) }
    var pos by remember { mutableStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var trimOn by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf(0f..1f) }
    var busy by remember { mutableStateOf(false) }
    var pct by remember { mutableStateOf(-1) }
    var dialog by remember { mutableStateOf(0) } // 1 jernihkan, 2 kecepatan, 3 buang hasil edit

    val v = remember(cur) {
        VideoView(ctx).apply {
            setVideoURI(cur)
            seekTo(1) // tampilkan frame pertama
            setOnCompletionListener { playing = false }
        }
    }
    DisposableEffect(v) { onDispose { v.stopPlayback() } }
    // hapus file sementara saat editor ditutup
    DisposableEffect(Unit) {
        onDispose {
            stack.forEachIndexed { i, u ->
                if (i > 0 && u.scheme == "file") u.path?.let { runCatching { File(it).delete() } }
            }
        }
    }

    LaunchedEffect(cur) {
        val d = withContext(Dispatchers.IO) { VideoTools.durationUs(ctx, cur) / 1000L }
        if (d > 0) durMs = d
        pos = 0f
        playing = false
        trimOn = false
        range = 0f..durMs.toFloat()
    }
    LaunchedEffect(v) {
        while (true) {
            val p = v.currentPosition
            if (!dragging) pos = p.toFloat()
            if (trimOn && v.isPlaying && p >= range.endInclusive) v.pause()
            playing = v.isPlaying
            delay(100)
        }
    }
    val frames by produceState<List<Bitmap>>(emptyList(), cur) {
        value = withContext(Dispatchers.IO) { filmstrip(ctx, cur, 8) }
    }

    fun runOp(ok: String?, body: () -> Uri) {
        scope.launch {
            pct = -1
            busy = true
            val r = withContext(Dispatchers.IO) { runCatching { body() } }
            busy = false
            pct = -1
            r.onSuccess { u ->
                stack.add(u)
                if (ok != null) toast(ok)
            }.onFailure { toast(it.message ?: "Gagal") }
        }
    }

    fun runSave(ok: String, body: () -> Unit) {
        scope.launch {
            pct = -1
            busy = true
            val r = withContext(Dispatchers.IO) { runCatching { body() } }
            busy = false
            if (r.isSuccess) {
                RecorderBus.changes.value += 1
                toast(ok)
            } else {
                toast(r.exceptionOrNull()?.message ?: "Gagal")
            }
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val c = stack.last()
            runOp("Audio dipasang") { AudioTools.addAudio(ctx, c, uri, temp = true) }
        }
    }

    fun toggle() {
        if (v.isPlaying) {
            v.pause()
            return
        }
        if (trimOn && (pos < range.start || pos >= range.endInclusive - 50f)) v.seekTo(range.start.toInt())
        else if (pos >= durMs - 100) v.seekTo(0)
        v.start()
    }

    fun applyTrim() {
        val s = range.start.toLong()
        val e = range.endInclusive.toLong()
        if (e - s < 500L) {
            toast("Pilih bagian minimal 0,5 detik")
            return
        }
        v.pause()
        val c = cur
        runOp("Video dipangkas") { VideoTools.trim(ctx, c, s, e, temp = true) }
    }

    fun onTool(t: EdTool) {
        v.pause()
        val c = cur
        when (t) {
            EdTool.TRIM -> {
                trimOn = !trimOn
                range = 0f..durMs.toFloat()
            }
            EdTool.ENHANCE -> dialog = 1
            EdTool.ADD_AUDIO -> audioPicker.launch(arrayOf("audio/*"))
            EdTool.MUTE -> runOp("Suara dihapus") { VideoTools.mute(ctx, c, temp = true) }
            EdTool.ROTATE -> runOp(null) { VideoTools.rotate(ctx, c, 90, temp = true) }
            EdTool.SPEED -> dialog = 2
            EdTool.FRAME -> {
                val ms = pos.toLong()
                runSave("Gambar tersimpan di Koleksi") { VideoTools.frame(ctx, c, ms) }
            }
            EdTool.AUDIO -> runSave("Audio tersimpan di Koleksi") { VideoTools.extractAudio(ctx, c) }
        }
    }

    fun undo() {
        if (stack.size <= 1) return
        val u = stack.removeAt(stack.lastIndex)
        if (u.scheme == "file") u.path?.let { runCatching { File(it).delete() } }
    }

    fun save() {
        val c = stack.last()
        scope.launch {
            pct = -1
            busy = true
            val r = withContext(Dispatchers.IO) { runCatching { VideoTools.saveCopy(ctx, c) } }
            busy = false
            if (r.isSuccess) {
                RecorderBus.changes.value += 1
                toast("Video tersimpan di Koleksi")
                onClose()
            } else {
                toast(r.exceptionOrNull()?.message ?: "Gagal menyimpan")
            }
        }
    }

    fun close() {
        if (stack.size > 1) dialog = 3 else onClose()
    }
    BackHandler(onBack = { close() })

    val edited = stack.size > 1
    val dur = durMs.toFloat()

    Column(Modifier.fillMaxSize().background(EdBg).safeDrawingPadding()) {
        // bar atas: tutup | urungkan, simpan
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { close() }) { Icon(Icons.Outlined.Close, "Tutup", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { undo() }, enabled = edited) {
                Text("↶", fontSize = 26.sp, color = if (edited) Color.White else EdMut)
            }
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(if (edited) Accent else EdPanel)
                    .clickable(enabled = edited) { save() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Check, "Simpan", tint = Color.White) }
            Spacer(Modifier.width(4.dp))
        }

        // pratinjau
        Box(Modifier.weight(1f).fillMaxWidth()) {
            key(v) {
                AndroidView(
                    factory = { c ->
                        FrameLayout(c).apply {
                            addView(
                                v,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    toggle()
                },
            )
            if (!playing) {
                Box(
                    Modifier.align(Alignment.Center).size(64.dp).clip(CircleShape).background(Color(0x66000000)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.PlayArrow, "Putar", Modifier.size(36.dp), tint = Color.White) }
            }
        }

        // waktu + putar/jeda (+ terapkan pangkas)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(EdPanel).clickable { toggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    if (playing) "Jeda" else "Putar", Modifier.size(22.dp), tint = Color.White,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                mmss((pos / 1000f).toInt()) + " / " + mmss((dur / 1000f).toInt()),
                fontSize = 13.sp, color = EdMut,
            )
            Spacer(Modifier.weight(1f))
            if (trimOn) {
                Text(
                    mmss(((range.endInclusive - range.start) / 1000f).toInt()),
                    Modifier.padding(end = 10.dp), fontSize = 13.sp, color = Accent, fontWeight = FontWeight.SemiBold,
                )
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Accent).clickable { applyTrim() },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.ContentCut, "Terapkan pangkas", Modifier.size(20.dp), tint = Color.White) }
            }
        }

        Timeline(
            frames = frames, dur = dur, pos = pos,
            onSeek = { f -> dragging = true; pos = f; v.seekTo(f.toInt()) },
            onSeekDone = { dragging = false },
            trim = trimOn, range = range, onRange = { range = it },
        )

        // alat (ikon saja, bisa digeser)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EdTool.values().forEach { t -> ToolBtn(t, selected = t == EdTool.TRIM && trimOn) { onTool(t) } }
        }
    }

    when (dialog) {
        1 -> ChoiceDialog(
            items = listOf("Biasa" to Enhancer.NORMAL.toDouble(), "Lebih bagus" to Enhancer.STRONG.toDouble()),
            note = "Mengurangi bintik (noise) dan mempertajam gambar, diproses di HP tanpa internet. Butuh beberapa menit.",
            onDismiss = { dialog = 0 },
        ) { lvl ->
            dialog = 0
            val c = cur
            runOp("Video dijernihkan") { Enhancer.enhance(ctx, c, lvl.toInt(), temp = true) { p -> pct = p } }
        }
        2 -> ChoiceDialog(
            items = listOf("0.5×" to 0.5, "2×" to 2.0, "3×" to 3.0),
            note = "Hasilnya tanpa suara.",
            onDismiss = { dialog = 0 },
        ) { f ->
            dialog = 0
            val c = cur
            runOp("Kecepatan diubah") { VideoTools.speed(ctx, c, f, temp = true) }
        }
        3 -> AlertDialog(
            onDismissRequest = { dialog = 0 },
            containerColor = EdPanel,
            title = { Text("Buang hasil edit?", color = Color.White) },
            confirmButton = { TextButton(onClick = { dialog = 0; onClose() }) { Text("Buang", color = Accent) } },
            dismissButton = { TextButton(onClick = { dialog = 0 }) { Text("Lanjut edit", color = EdMut) } },
        )
    }

    if (busy) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = EdPanel,
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp), color = Accent, strokeWidth = 3.dp)
                    Spacer(Modifier.width(16.dp))
                    Text(if (pct >= 0) "Memproses… $pct%" else "Memproses…", color = Color.White)
                }
            },
            confirmButton = {},
        )
    }
}
