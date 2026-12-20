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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private val EdBg = Color(0xFF0F0F12)
private val EdPanel = Color(0xFF1C1C22)
private val EdMut = Color(0xFF9A9AA5)

/** Alat di dalam editor (hanya ikon, seperti editor video pada umumnya). */
private enum class EdTool(val icon: ImageVector, val desc: String) {
    TRIM(Icons.Outlined.ContentCut, "Pangkas"),
    FILTER(Icons.Outlined.Palette, "Filter warna"),
    ENHANCE(Icons.Outlined.AutoAwesome, "Jernihkan"),
    TEXT(Icons.Outlined.TextFields, "Teks"),
    STICKER(Icons.Outlined.EmojiEmotions, "Stiker dan emoji"),
    IMAGE(Icons.Outlined.Image, "Gambar atau logo"),
    RATIO(Icons.Outlined.AspectRatio, "Rasio"),
    JOIN(Icons.Outlined.VideoLibrary, "Gabung video"),
    MUSIC(Icons.Outlined.MusicNote, "Musik latar"),
    ADD_AUDIO(Icons.Outlined.LibraryMusic, "Ganti suara"),
    MUTE(Icons.Outlined.VolumeOff, "Hapus suara"),
    SPEED(Icons.Outlined.Speed, "Kecepatan"),
    ROTATE(Icons.Outlined.RotateRight, "Putar 90°"),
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
                // baris-baris berisi maksimal 3 pilihan
                items.chunked(3).forEach { row ->
                    Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (label, value) ->
                            Box(
                                Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(16.dp))
                                    .background(Accent.copy(alpha = 0.18f)).clickable { onPick(value) },
                                contentAlignment = Alignment.Center,
                            ) { Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Accent) }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (note.isNotEmpty()) Text(note, Modifier.padding(top = 2.dp), fontSize = 12.sp, color = EdMut)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = EdMut) } },
    )
}

/** Dialog teks lama (tidak dipakai lagi; teks sekarang berupa lapisan bebas posisi). */
@Composable
private fun TextDialog(onDismiss: () -> Unit, onApply: (String, Int, Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    var pos by remember { mutableStateOf(2) }
    var col by remember { mutableStateOf(0) }
    val colors = listOf(0xFFFFFFFF.toInt(), 0xFFFFD60A.toInt(), 0xFFFF453A.toInt(), 0xFF64D2FF.toInt())
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = EdPanel,
        title = { Icon(Icons.Outlined.TextFields, "Teks", tint = Accent) },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = false, maxLines = 3,
                    placeholder = { Text("Tulis teks…", color = EdMut) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        focusedBorderColor = Accent, unfocusedBorderColor = EdMut, cursorColor = Accent,
                    ),
                )
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Atas", "Tengah", "Bawah").forEachIndexed { i, label ->
                        Box(
                            Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (pos == i) Accent else Accent.copy(alpha = 0.16f)).clickable { pos = i },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (pos == i) Color.White else Accent)
                        }
                    }
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    colors.forEachIndexed { i, c ->
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(Color(c)).clickable { col = i },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (col == i) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = Color.Black)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onApply(text.trim(), pos, colors[col]) }) {
                Text("Terapkan", color = Accent)
            }
        },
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

/** Garis waktu geser ala CapCut: gambar bergeser, penanda putih tetap di tengah. */
@Composable
private fun ScrollTimeline(scroll: ScrollState, frames: List<Bitmap>, durMs: Long, pxPerMs: Float) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().height(64.dp)) {
        val half = maxWidth / 2
        val contentW = with(density) { (durMs * pxPerMs).toDp() }
        Row(Modifier.fillMaxSize().horizontalScroll(scroll)) {
            Spacer(Modifier.width(half))
            Row(Modifier.width(contentW).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(EdPanel)) {
                frames.forEach { b ->
                    Image(b.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                }
            }
            Spacer(Modifier.width(half))
        }
        Box(
            Modifier.align(Alignment.Center).fillMaxHeight().width(3.dp)
                .clip(RoundedCornerShape(2.dp)).background(Color.White),
        )
    }
}

/**
 * Editor video layar penuh: pratinjau, garis waktu geser, dan alat berupa ikon di bawah.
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
    var trimOn by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pct by remember { mutableStateOf(-1) }
    // 1 jernihkan, 2 kecepatan, 3 buang hasil edit, 4 filter, 5 rasio, 7 teks baru, 8 emoji, 9 ubah teks
    var dialog by remember { mutableStateOf(0) }
    val layers = remember { mutableStateListOf<Layer>() }
    var selId by remember { mutableStateOf<Int?>(null) }
    var nextId by remember { mutableStateOf(1) }
    var vidSize by remember { mutableStateOf(1080 to 1920) }

    val scroll = rememberScrollState()
    val dragged by scroll.interactionSource.collectIsDraggedAsState()
    val pxPerMs = with(LocalDensity.current) { 56.dp.toPx() } / 1000f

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
        layers.clear()
        selId = null
        scroll.scrollTo(0)
        vidSize = withContext(Dispatchers.IO) { MediaEngine.videoSize(ctx, cur) }
    }
    // posisi saat memutar mengikuti pemutar
    LaunchedEffect(v) {
        while (true) {
            if (v.isPlaying) pos = v.currentPosition.toFloat()
            playing = v.isPlaying
            delay(100)
        }
    }
    // garis waktu ikut bergeser saat memutar
    LaunchedEffect(playing, v) {
        while (playing) {
            scroll.scrollTo((v.currentPosition * pxPerMs).roundToInt())
            delay(16)
        }
    }
    // menyentuh garis waktu = jeda lalu geser untuk mencari posisi
    LaunchedEffect(dragged) { if (dragged && v.isPlaying) v.pause() }
    LaunchedEffect(v) {
        snapshotFlow { scroll.value }.collect { sv ->
            val t = sv / pxPerMs
            if (!v.isPlaying && abs(t - pos) > 40f) {
                pos = t.coerceIn(0f, durMs.toFloat())
                v.seekTo(pos.toInt())
            }
        }
    }
    val nFrames = ((durMs / 1000.0 * 56.0 / 48.0).toInt() + 1).coerceIn(4, 120)
    val frames by produceState<List<Bitmap>>(emptyList(), cur, nFrames) {
        value = withContext(Dispatchers.IO) { filmstrip(ctx, cur, nFrames) }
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

    // untuk alat Media3 (fungsi suspend, bekerja sendiri di thread utama)
    fun runOpS(ok: String?, body: suspend () -> Uri) {
        scope.launch {
            pct = -1
            busy = true
            val r = runCatching { body() }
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
            runOp("Suara diganti") { AudioTools.addAudio(ctx, c, uri, temp = true) }
        }
    }
    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val c = stack.last()
            val d = durMs
            runOpS("Musik latar dipasang") { MediaEngine.music(ctx, c, uri, d) { p -> pct = p } }
        }
    }
    val joinPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val c = stack.last()
            runOpS("Video digabung") { MediaEngine.join(ctx, c, uri) { p -> pct = p } }
        }
    }

    fun addLayer(kind: Int, text: String, bmp: Bitmap?) {
        v.pause()
        val id = nextId
        nextId = id + 1
        layers.add(Layer(id = id, kind = kind, text = text, bmp = bmp, startMs = 0L, endMs = durMs))
        selId = id
    }

    fun changeLayer(l: Layer) {
        val i = layers.indexOfFirst { it.id == l.id }
        if (i >= 0) layers[i] = l
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val b = withContext(Dispatchers.IO) { loadBitmap(ctx, uri, 1024) }
                if (b == null) toast("Gambar tidak bisa dibuka") else addLayer(L_IMAGE, "", b)
            }
        }
    }

    fun toggle() {
        if (v.isPlaying) {
            v.pause()
            return
        }
        if (pos >= durMs - 100) {
            v.seekTo(0)
            pos = 0f
        }
        v.start()
    }

    // pangkas ala CapCut: hapus bagian sebelum / sesudah penanda putih
    fun cut(before: Boolean) {
        val p = pos.toLong()
        if (p < 300L || durMs - p < 300L) {
            toast("Geser penanda putih ke bagian tengah video dulu")
            return
        }
        v.pause()
        val c = cur
        if (before) runOp("Bagian awal dihapus") { VideoTools.trim(ctx, c, p, Long.MAX_VALUE, temp = true) }
        else runOp("Bagian akhir dihapus") { VideoTools.trim(ctx, c, 0L, p, temp = true) }
    }

    fun onTool(t: EdTool) {
        v.pause()
        val c = cur
        trimOn = t == EdTool.TRIM && !trimOn
        when (t) {
            EdTool.TRIM -> Unit
            EdTool.FILTER -> dialog = 4
            EdTool.ENHANCE -> dialog = 1
            EdTool.TEXT -> dialog = 7
            EdTool.STICKER -> dialog = 8
            EdTool.IMAGE -> imagePicker.launch(arrayOf("image/*"))
            EdTool.RATIO -> dialog = 5
            EdTool.JOIN -> joinPicker.launch(arrayOf("video/*"))
            EdTool.MUSIC -> musicPicker.launch(arrayOf("audio/*"))
            EdTool.ADD_AUDIO -> audioPicker.launch(arrayOf("audio/*"))
            EdTool.MUTE -> runOp("Suara dihapus") { VideoTools.mute(ctx, c, temp = true) }
            EdTool.SPEED -> dialog = 2
            EdTool.ROTATE -> runOp(null) { VideoTools.rotate(ctx, c, 90, temp = true) }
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
            val r = withContext(Dispatchers.IO) { runCatching { VideoTools.saveCopy(ctx, c, m.name.substringBeforeLast('.') + " (edit)") } }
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
        if (layers.isNotEmpty()) {
            layers.clear()
            selId = null
            return
        }
        if (stack.size > 1) dialog = 3 else onClose()
    }
    BackHandler(onBack = { close() })

    val edited = stack.size > 1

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
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp))) {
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
            val bw = constraints.maxWidth.toFloat()
            val bh = constraints.maxHeight.toFloat()
            val ar = vidSize.first.toFloat() / vidSize.second
            val rw = if (bw / bh > ar) bh * ar else bw
            val rh = if (bw / bh > ar) bh else bw / ar
            val dens = LocalDensity.current
            if (layers.isNotEmpty()) {
                LayerCanvas(
                    layers = layers, selId = selId, posMs = pos, rectW = rw, rectH = rh,
                    onSelect = { selId = it }, onChange = { changeLayer(it) },
                    modifier = Modifier.align(Alignment.Center).size(with(dens) { rw.toDp() }, with(dens) { rh.toDp() }),
                )
            }
            if (!playing && layers.isEmpty()) {
                Box(
                    Modifier.align(Alignment.Center).size(64.dp).clip(CircleShape).background(Color(0x66000000)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.PlayArrow, "Putar", Modifier.size(36.dp), tint = Color.White) }
            }
        }

        // waktu + putar/jeda
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(mmss((pos / 1000f).toInt()), fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(" / " + mmss((durMs / 1000L).toInt()), fontSize = 13.sp, color = EdMut)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(EdPanel).clickable { toggle() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    if (playing) "Jeda" else "Putar", Modifier.size(24.dp), tint = Color.White,
                )
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(72.dp))
        }

        ScrollTimeline(scroll, frames, durMs, pxPerMs)

        // panel lapisan (teks, stiker, gambar)
        if (layers.isNotEmpty()) {
            LayerPanel(
                layers = layers, selId = selId, durMs = durMs, posMs = pos,
                onSelect = { selId = it }, onChange = { changeLayer(it) },
                onDelete = { id ->
                    layers.removeAll { it.id == id }
                    selId = layers.lastOrNull()?.id
                },
                onAddText = { dialog = 7 }, onAddEmoji = { dialog = 8 },
                onAddImage = { imagePicker.launch(arrayOf("image/*")) },
                onEditText = { dialog = 9 },
                onApply = {
                    val c = cur
                    val ls = layers.toList()
                    runOpS("Lapisan diterapkan") { MediaEngine.overlays(ctx, c, ls) { p -> pct = p } }
                },
                onCancel = {
                    layers.clear()
                    selId = null
                },
            )
        }

        // panel pangkas: hapus sebelum / sesudah penanda putih
        if (trimOn && layers.isEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf("Hapus sebelum" to true, "Hapus sesudah" to false).forEach { (label, before) ->
                    Row(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp)).background(EdPanel)
                            .clickable { cut(before) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            if (before) Icons.Outlined.SkipPrevious else Icons.Outlined.SkipNext,
                            null, Modifier.size(20.dp), tint = Accent,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(label, fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // alat (ikon saja, bisa digeser); disembunyikan saat mengatur lapisan
        if (layers.isEmpty()) Row(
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
        4 -> ChoiceDialog(
            items = MediaEngine.lookLabels.mapIndexed { i, s -> s to i.toDouble() },
            note = "Warna diterapkan ke seluruh video.",
            onDismiss = { dialog = 0 },
        ) { i ->
            dialog = 0
            val c = cur
            runOpS("Filter diterapkan") { MediaEngine.filter(ctx, c, i.toInt()) { p -> pct = p } }
        }
        5 -> ChoiceDialog(
            items = MediaEngine.ratioLabels.mapIndexed { i, s -> s to i.toDouble() },
            note = "Gambar dipenuhkan ke rasio baru, bagian berlebih dipotong.",
            onDismiss = { dialog = 0 },
        ) { i ->
            dialog = 0
            val c = cur
            runOpS("Rasio diubah") { MediaEngine.ratio(ctx, c, i.toInt()) { p -> pct = p } }
        }
        7 -> TextInputDialog("Teks", "", { dialog = 0 }) { t ->
            dialog = 0
            addLayer(L_TEXT, t, null)
        }
        8 -> EmojiDialog({ dialog = 0 }) { e ->
            dialog = 0
            addLayer(L_EMOJI, e, null)
        }
        9 -> layers.firstOrNull { it.id == selId }?.let { sl ->
            TextInputDialog("Ubah teks", sl.text, { dialog = 0 }) { t ->
                dialog = 0
                changeLayer(sl.copy(text = t))
            }
        }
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
