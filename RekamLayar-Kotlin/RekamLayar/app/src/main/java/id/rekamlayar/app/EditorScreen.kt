@file:OptIn(UnstableApi::class)

package id.rekamlayar.app

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.SurfaceView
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
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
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

/** Alat di dalam editor (hanya ikon). Semua alat hanya mengubah pengaturan; render sekali saat Simpan. */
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
private fun ToolBtn(t: EdTool, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(50.dp).clip(CircleShape).background(if (active) Accent else EdPanel).clickable(onClick = onClick),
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

/** Garis waktu geser ala CapCut: gambar bergeser, penanda putih tetap di tengah, bagian terpangkas digelapkan. */
@Composable
private fun ScrollTimeline(
    scroll: ScrollState, frames: List<Bitmap>, durMs: Long, pxPerMs: Float, trimS: Long, trimE: Long,
) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().height(64.dp)) {
        val half = maxWidth / 2
        val contentW = with(density) { (durMs * pxPerMs).toDp() }
        val leftW = with(density) { (trimS * pxPerMs).toDp() }
        val rightW = with(density) { ((durMs - trimE).coerceAtLeast(0L) * pxPerMs).toDp() }
        Row(Modifier.fillMaxSize().horizontalScroll(scroll)) {
            Spacer(Modifier.width(half))
            Box(Modifier.width(contentW).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(EdPanel)) {
                Row(Modifier.fillMaxSize()) {
                    frames.forEach { b ->
                        Image(b.asImageBitmap(), null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                    }
                }
                Box(Modifier.width(leftW).fillMaxHeight().background(Color(0xB3000000)))
                Box(Modifier.align(Alignment.CenterEnd).width(rightW).fillMaxHeight().background(Color(0xB3000000)))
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
 * Editor video layar penuh yang tidak merusak: semua alat hanya mengubah [EditState] dan langsung terlihat
 * di pratinjau (ExoPlayer + efek GPU). Render berat terjadi SEKALI saat Simpan, dengan progres di layar.
 */
@Composable
fun EditorScreen(m: Item, toast: (String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val src = m.uri

    val history = remember { mutableStateListOf(EditState()) }
    val st = history.last()
    val stNow by rememberUpdatedState(st)
    val edited = st != EditState()

    var durMs by remember { mutableStateOf(m.durMs.coerceAtLeast(1L)) }
    var pos by remember { mutableStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var trimOn by remember { mutableStateOf(false) }
    var layerPanel by remember { mutableStateOf(false) }
    var selId by remember { mutableStateOf<Int?>(null) }
    var nextId by remember { mutableStateOf(1) }
    var vidSize by remember { mutableStateOf(1080 to 1920) }
    var busy by remember { mutableStateOf(false) }
    var pct by remember { mutableStateOf(-1) }
    // 1 jernihkan, 2 kecepatan, 3 buang hasil edit, 4 filter, 5 rasio, 7 teks baru, 8 emoji, 9 ubah teks
    var dialog by remember { mutableStateOf(0) }

    fun push(n: EditState) { history.add(n) }
    fun replaceTop(n: EditState) { history[history.lastIndex] = n }
    fun undo() { if (history.size > 1) history.removeAt(history.lastIndex) }

    val scroll = rememberScrollState()
    val dragged by scroll.interactionSource.collectIsDraggedAsState()
    val pxPerMs = with(LocalDensity.current) { 56.dp.toPx() } / 1000f

    // ---------------- pemutar pratinjau
    val surface = remember { SurfaceView(ctx) }
    val player = remember {
        ExoPlayer.Builder(ctx).build().apply { setSeekParameters(SeekParameters.CLOSEST_SYNC) }
    }
    val music = remember { ExoPlayer.Builder(ctx).build().apply { repeatMode = Player.REPEAT_MODE_ONE } }
    DisposableEffect(Unit) {
        player.setVideoSurfaceView(surface)
        val l = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    var w = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt()
                    var h = videoSize.height
                    if (videoSize.unappliedRotationDegrees == 90 || videoSize.unappliedRotationDegrees == 270) {
                        val t = w; w = h; h = t
                    }
                    vidSize = w to h
                }
            }
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            player.release()
            music.release()
        }
    }
    // efek warna/rotasi/rasio dipasang langsung di pratinjau (GPU), tanpa render
    LaunchedEffect(st.rot, st.ratio, st.look) {
        val p = player.currentPosition
        val was = player.isPlaying
        player.setVideoEffects(MediaEngine.previewEffects(st.rot, st.ratio, st.look))
        player.setMediaItem(MediaItem.fromUri(src), p)
        player.prepare()
        player.playWhenReady = was
    }
    LaunchedEffect(st.speed, st.mute, st.audioMode) {
        player.setPlaybackSpeed(st.speed)
        player.volume = if (st.mute || st.speed != 1f || st.audioMode == 2) 0f else 1f
    }
    LaunchedEffect(st.audio) {
        val a = st.audio
        if (a != null) {
            music.setMediaItem(MediaItem.fromUri(a))
            music.prepare()
        } else {
            music.stop()
            music.clearMediaItems()
        }
    }
    LaunchedEffect(Unit) {
        val d = withContext(Dispatchers.IO) { VideoTools.durationUs(ctx, src) / 1000L }
        if (d > 0) durMs = d
        vidSize = withContext(Dispatchers.IO) { MediaEngine.videoSize(ctx, src) }
    }

    fun pausePlayback() {
        player.pause()
        music.pause()
    }

    fun togglePlay() {
        if (player.isPlaying) {
            pausePlayback()
            return
        }
        val s = stNow
        val end = s.endOr(durMs)
        if (pos < s.trimStart || pos >= end - 100) {
            pos = s.trimStart.toFloat()
            player.seekTo(s.trimStart)
        }
        player.play()
        if (s.audio != null) {
            music.seekTo(((pos - s.trimStart) / s.speed).toLong())
            music.play()
        }
    }

    // posisi saat memutar mengikuti pemutar, berhenti di akhir pangkas
    LaunchedEffect(Unit) {
        while (true) {
            val s = stNow
            val p = player.currentPosition
            if (player.isPlaying) {
                pos = p.toFloat()
                if (p >= s.endOr(durMs)) {
                    pausePlayback()
                    player.seekTo(s.endOr(durMs))
                }
            }
            playing = player.isPlaying
            delay(100)
        }
    }
    // garis waktu ikut bergeser saat memutar
    LaunchedEffect(playing) {
        while (playing) {
            scroll.scrollTo((player.currentPosition * pxPerMs).roundToInt())
            delay(16)
        }
    }
    LaunchedEffect(dragged) { if (dragged && player.isPlaying) pausePlayback() }
    LaunchedEffect(Unit) {
        snapshotFlow { scroll.value }.collect { sv ->
            val t = sv / pxPerMs
            if (!player.isPlaying && abs(t - pos) > 40f) {
                pos = t.coerceIn(0f, durMs.toFloat())
                player.seekTo(pos.toLong())
            }
        }
    }
    val nFrames = ((durMs / 1000.0 * 56.0 / 48.0).toInt() + 1).coerceIn(4, 120)
    val frames by produceState<List<Bitmap>>(emptyList(), nFrames) {
        value = withContext(Dispatchers.IO) { filmstrip(ctx, src, nFrames) }
    }

    // ---------------- lapisan
    fun addLayer(kind: Int, text: String, bmp: Bitmap?) {
        pausePlayback()
        val id = nextId
        nextId = id + 1
        push(st.copy(layers = st.layers + Layer(id = id, kind = kind, text = text, bmp = bmp, startMs = 0L, endMs = durMs)))
        selId = id
        layerPanel = true
        trimOn = false
    }

    fun changeLayer(l: Layer) {
        replaceTop(st.copy(layers = st.layers.map { if (it.id == l.id) l else it }))
    }

    // ---------------- pemilih berkas
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val b = withContext(Dispatchers.IO) { loadBitmap(ctx, uri, 1024) }
                if (b == null) toast("Gambar tidak bisa dibuka") else addLayer(L_IMAGE, "", b)
            }
        }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) push(stNow.copy(audio = uri, audioMode = 2))
    }
    val musicPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) push(stNow.copy(audio = uri, audioMode = 1))
    }
    val joinPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) push(stNow.copy(join = uri))
    }

    // ---------------- simpan ke Koleksi (satu kali render)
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

    fun save() {
        val s = st
        scope.launch {
            pausePlayback()
            pct = 0
            busy = true
            var tmp: Uri? = null
            val r = runCatching {
                val t = MediaEngine.exportAll(ctx, src, s, durMs) { p -> pct = p }
                tmp = t
                withContext(Dispatchers.IO) { VideoTools.saveCopy(ctx, t, m.name.substringBeforeLast('.') + " (edit)") }
            }
            tmp?.let { t -> if (t != src) t.path?.let { runCatching { File(it).delete() } } }
            busy = false
            pct = -1
            if (r.isSuccess) {
                RecorderBus.changes.value += 1
                toast("Video tersimpan di Koleksi")
                onClose()
            } else {
                toast(r.exceptionOrNull()?.message ?: "Gagal menyimpan")
            }
        }
    }

    fun onTool(t: EdTool) {
        pausePlayback()
        trimOn = t == EdTool.TRIM && !trimOn
        if (t != EdTool.TEXT && t != EdTool.STICKER && t != EdTool.IMAGE) layerPanel = false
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
            EdTool.MUTE -> push(st.copy(mute = !st.mute))
            EdTool.SPEED -> dialog = 2
            EdTool.ROTATE -> push(st.copy(rot = (st.rot + 90) % 360))
            EdTool.FRAME -> {
                val ms = pos.toLong()
                runSave("Gambar tersimpan di Koleksi") { VideoTools.frame(ctx, src, ms) }
            }
            EdTool.AUDIO -> runSave("Audio tersimpan di Koleksi") { VideoTools.extractAudio(ctx, src) }
        }
    }

    fun active(t: EdTool): Boolean = when (t) {
        EdTool.TRIM -> trimOn
        EdTool.FILTER -> st.look >= 0
        EdTool.ENHANCE -> st.enhance > 0
        EdTool.TEXT, EdTool.STICKER, EdTool.IMAGE -> layerPanel
        EdTool.RATIO -> st.ratio >= 0
        EdTool.JOIN -> st.join != null
        EdTool.MUSIC -> st.audioMode == 1
        EdTool.ADD_AUDIO -> st.audioMode == 2
        EdTool.MUTE -> st.mute
        EdTool.SPEED -> st.speed != 1f
        EdTool.ROTATE -> st.rot != 0
        EdTool.FRAME, EdTool.AUDIO -> false
    }

    fun close() {
        if (layerPanel) {
            layerPanel = false
            return
        }
        if (edited) dialog = 3 else onClose()
    }
    BackHandler(onBack = { close() })

    // ---------------- tampilan
    Column(Modifier.fillMaxSize().background(EdBg).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { close() }) { Icon(Icons.Outlined.Close, "Tutup", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { undo() }, enabled = history.size > 1) {
                Text("↶", fontSize = 26.sp, color = if (history.size > 1) Color.White else EdMut)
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
            val bw = constraints.maxWidth.toFloat()
            val bh = constraints.maxHeight.toFloat()
            val ar = vidSize.first.toFloat() / vidSize.second
            val rw = if (bw / bh > ar) bh * ar else bw
            val rh = if (bw / bh > ar) bh else bw / ar
            val dens = LocalDensity.current
            val rectMod = Modifier.align(Alignment.Center).size(with(dens) { rw.toDp() }, with(dens) { rh.toDp() })
            AndroidView(factory = { surface }, modifier = rectMod)
            Box(
                rectMod.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { togglePlay() },
            )
            if (st.layers.isNotEmpty()) {
                LayerCanvas(
                    layers = st.layers, selId = selId, posMs = pos, rectW = rw, rectH = rh,
                    onSelect = { selId = it; layerPanel = true },
                    onChange = { changeLayer(it) },
                    modifier = rectMod,
                )
            }
            if (!playing) {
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
                Modifier.size(42.dp).clip(CircleShape).background(EdPanel).clickable { togglePlay() },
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

        ScrollTimeline(scroll, frames, durMs, pxPerMs, st.trimStart, st.endOr(durMs))

        // pengaturan yang aktif (ketuk untuk menghapus)
        val chips = buildList<Pair<String, () -> Unit>> {
            if (st.trimStart > 0L || st.trimEnd in 0 until durMs) add("Pangkas" to { push(st.copy(trimStart = 0L, trimEnd = -1L)) })
            if (st.look >= 0) add("Filter ${MediaEngine.lookLabels[st.look]}" to { push(st.copy(look = -1)) })
            if (st.enhance > 0) add("Jernihkan (saat Simpan)" to { push(st.copy(enhance = 0)) })
            if (st.ratio >= 0) add("Rasio ${MediaEngine.ratioLabels[st.ratio]}" to { push(st.copy(ratio = -1)) })
            if (st.join != null) add("Gabung video (saat Simpan)" to { push(st.copy(join = null)) })
            if (st.audioMode == 1) add("Musik latar" to { push(st.copy(audio = null, audioMode = 0)) })
            if (st.audioMode == 2) add("Suara diganti" to { push(st.copy(audio = null, audioMode = 0)) })
            if (st.mute) add("Tanpa suara" to { push(st.copy(mute = false)) })
            if (st.speed != 1f) add("Kecepatan ${st.speed}×" to { push(st.copy(speed = 1f)) })
            if (st.rot != 0) add("Putar ${st.rot}°" to { push(st.copy(rot = 0)) })
        }
        if (chips.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chips.forEach { (label, remove) ->
                    Text(
                        "$label  ✕", fontSize = 12.sp, color = Color.White, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(EdPanel)
                            .clickable(onClick = remove).padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }

        if (layerPanel) {
            LayerPanel(
                layers = st.layers, selId = selId, durMs = durMs, posMs = pos,
                onSelect = { selId = it }, onChange = { changeLayer(it) },
                onDelete = { id ->
                    val rest = st.layers.filter { it.id != id }
                    push(st.copy(layers = rest))
                    selId = rest.lastOrNull()?.id
                },
                onAddText = { dialog = 7 }, onAddEmoji = { dialog = 8 },
                onAddImage = { imagePicker.launch(arrayOf("image/*")) },
                onEditText = { dialog = 9 },
                onApply = { layerPanel = false },
                onCancel = { layerPanel = false },
            )
        }

        if (trimOn && !layerPanel) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("Mulai di penanda" to 0, "Akhir di penanda" to 1).forEach { (label, which) ->
                    Text(
                        label, fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(EdPanel)
                            .clickable {
                                val p = pos.toLong()
                                val end = st.endOr(durMs)
                                if (which == 0) {
                                    if (p < end - 300L) push(st.copy(trimStart = p)) else toast("Geser penanda lebih ke kiri")
                                } else {
                                    if (p > st.trimStart + 300L) push(st.copy(trimEnd = p)) else toast("Geser penanda lebih ke kanan")
                                }
                            }
                            .padding(vertical = 12.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }

        // alat (ikon saja, bisa digeser)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EdTool.values().forEach { t -> ToolBtn(t, active = active(t)) { onTool(t) } }
        }
    }

    when (dialog) {
        1 -> ChoiceDialog(
            items = listOf("Mati" to 0.0, "Biasa" to 1.0, "Lebih bagus" to 2.0),
            note = "Mengurangi bintik dan mempertajam gambar. Diterapkan saat Simpan, jadi Simpan terasa lebih lama.",
            onDismiss = { dialog = 0 },
        ) { v ->
            dialog = 0
            push(st.copy(enhance = v.toInt()))
        }
        2 -> ChoiceDialog(
            items = listOf("0.5×" to 0.5, "Normal" to 1.0, "2×" to 2.0, "3×" to 3.0),
            note = "Hasilnya tanpa suara.",
            onDismiss = { dialog = 0 },
        ) { v ->
            dialog = 0
            push(st.copy(speed = v.toFloat()))
        }
        3 -> AlertDialog(
            onDismissRequest = { dialog = 0 },
            containerColor = EdPanel,
            title = { Text("Buang hasil edit?", color = Color.White) },
            confirmButton = { TextButton(onClick = { dialog = 0; onClose() }) { Text("Buang", color = Accent) } },
            dismissButton = { TextButton(onClick = { dialog = 0 }) { Text("Lanjut edit", color = EdMut) } },
        )
        4 -> ChoiceDialog(
            items = listOf("Asli" to -1.0) + MediaEngine.lookLabels.mapIndexed { i, s -> s to i.toDouble() },
            note = "Langsung terlihat di pratinjau.",
            onDismiss = { dialog = 0 },
        ) { v ->
            dialog = 0
            push(st.copy(look = v.toInt()))
        }
        5 -> ChoiceDialog(
            items = listOf("Asli" to -1.0) + MediaEngine.ratioLabels.mapIndexed { i, s -> s to i.toDouble() },
            note = "Gambar dipenuhkan ke rasio baru, bagian berlebih dipotong.",
            onDismiss = { dialog = 0 },
        ) { v ->
            dialog = 0
            push(st.copy(ratio = v.toInt()))
        }
        7 -> TextInputDialog("Teks", "", { dialog = 0 }) { t ->
            dialog = 0
            addLayer(L_TEXT, t, null)
        }
        8 -> EmojiDialog({ dialog = 0 }) { e ->
            dialog = 0
            addLayer(L_EMOJI, e, null)
        }
        9 -> st.layers.firstOrNull { it.id == selId }?.let { sl ->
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
