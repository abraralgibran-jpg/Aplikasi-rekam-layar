package id.rekamlayar.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Alat edit bawaan aplikasi (semuanya di dalam aplikasi, tanpa aplikasi lain). */
private enum class EditTool(val icon: ImageVector, val desc: String) {
    ENHANCE(Icons.Outlined.AutoAwesome, "Jernihkan"),
    TRIM(Icons.Outlined.ContentCut, "Pangkas"),
    ADD_AUDIO(Icons.Outlined.LibraryMusic, "Tambah audio"),
    AUDIO(Icons.Outlined.Audiotrack, "Ambil audio"),
    MUTE(Icons.Outlined.VolumeOff, "Hapus suara"),
    ROTATE(Icons.Outlined.RotateRight, "Putar 90°"),
    SPEED(Icons.Outlined.Speed, "Kecepatan"),
    FRAME(Icons.Outlined.PhotoCamera, "Ambil gambar"),
}

private class Act(val icon: ImageVector, val desc: String, val go: () -> Unit)

/** Kotak ikon besar (tanpa tulisan), gaya seperti navbar. */
@Composable
private fun IconTile(icon: ImageVector, desc: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .aspectRatio(1f)
            .shadow(2.dp, RoundedCornerShape(24.dp), clip = false)
            .clip(RoundedCornerShape(24.dp))
            .background(pal.card)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(54.dp).clip(CircleShape).background(Accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, desc, Modifier.size(27.dp), tint = Accent) }
    }
}

@Composable
private fun RoundBtn(icon: ImageVector, desc: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(60.dp).clip(RoundedCornerShape(20.dp))
            .background(Accent.copy(alpha = 0.12f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, Modifier.size(26.dp), tint = Accent) }
}

@Composable
private fun FrameDialog(m: Item, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    val dur = m.durMs.coerceAtLeast(1000L).toFloat()
    var pos by remember { mutableStateOf(0f) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pal.card,
        title = { Icon(Icons.Outlined.PhotoCamera, "Ambil gambar", tint = Accent) },
        text = {
            Column {
                Text(
                    mmss((pos / 1000).toInt()) + " / " + mmss((dur / 1000).toInt()),
                    fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = pal.fg,
                )
                Slider(
                    value = pos, onValueChange = { pos = it }, valueRange = 0f..dur,
                    colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),
                )
                Text("Gambar PNG disimpan di tab Gambar.", fontSize = 12.sp, color = pal.mut)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(pos.toLong()) }) { Text("Simpan", color = Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = pal.mut) } },
    )
}

@Composable
private fun EnhanceDialog(onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pal.card,
        title = { Icon(Icons.Outlined.AutoAwesome, "Jernihkan", tint = Accent) },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(Enhancer.NORMAL to "Biasa", Enhancer.STRONG to "Lebih bagus").forEach { (lvl, label) ->
                        Box(
                            Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(16.dp))
                                .background(Accent.copy(alpha = 0.14f)).clickable { onPick(lvl) },
                            contentAlignment = Alignment.Center,
                        ) { Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Accent) }
                    }
                }
                Text(
                    "Mengurangi bintik (noise) dan mempertajam gambar, diproses di HP tanpa internet. " +
                        "Video diproses ulang, jadi butuh beberapa menit. Suara tetap.",
                    Modifier.padding(top = 12.dp), fontSize = 12.sp, color = pal.mut,
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = pal.mut) } },
    )
}

@Composable
private fun SpeedDialog(onDismiss: () -> Unit, onPick: (Double) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pal.card,
        title = { Icon(Icons.Outlined.Speed, "Kecepatan", tint = Accent) },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(0.5 to "0.5×", 2.0 to "2×", 3.0 to "3×").forEach { (f, label) ->
                        Box(
                            Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(16.dp))
                                .background(Accent.copy(alpha = 0.14f)).clickable { onPick(f) },
                            contentAlignment = Alignment.Center,
                        ) { Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Accent) }
                    }
                }
                Text("Hasilnya tanpa suara.", Modifier.padding(top = 12.dp), fontSize = 12.sp, color = pal.mut)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = pal.mut) } },
    )
}

/** Tab Edit: deretan ikon alat + video terbaru. Semua alat berjalan di dalam aplikasi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(refresh: Int, toast: (String) -> Unit, onPlay: (Item) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var vids by remember { mutableStateOf(emptyList<Item>()) }
    var bump by remember { mutableStateOf(0) }
    var pick by remember { mutableStateOf<EditTool?>(null) }
    var chosen by remember { mutableStateOf<Item?>(null) }
    var trim by remember { mutableStateOf<Item?>(null) }
    var speed by remember { mutableStateOf<Item?>(null) }
    var frame by remember { mutableStateOf<Item?>(null) }
    var enhance by remember { mutableStateOf<Item?>(null) }
    var audioFor by remember { mutableStateOf<Item?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pct by remember { mutableStateOf(-1) }

    LaunchedEffect(refresh, bump) {
        vids = withContext(Dispatchers.IO) { MediaRepo.list(ctx, Kind.VIDEO) }
    }

    fun job(ok: String, body: () -> Unit) {
        scope.launch {
            pct = -1
            busy = true
            val r = withContext(Dispatchers.IO) { runCatching { body() } }
            busy = false
            pct = -1
            toast(if (r.isSuccess) ok else (r.exceptionOrNull()?.message ?: "Gagal"))
            bump++
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val v = audioFor
        audioFor = null
        if (uri != null && v != null) {
            job("Video dengan audio baru tersimpan") { AudioTools.addAudio(ctx, v.uri, uri) }
        }
    }

    fun doTool(t: EditTool, m: Item) {
        when (t) {
            EditTool.ENHANCE -> enhance = m
            EditTool.ADD_AUDIO -> {
                audioFor = m
                audioPicker.launch(arrayOf("audio/*"))
            }
            EditTool.TRIM -> trim = m
            EditTool.AUDIO -> job("Audio tersimpan di Koleksi") { VideoTools.extractAudio(ctx, m.uri) }
            EditTool.MUTE -> job("Video tanpa suara tersimpan") { VideoTools.mute(ctx, m.uri) }
            EditTool.ROTATE -> job("Video diputar dan tersimpan") { VideoTools.rotate(ctx, m.uri, 90) }
            EditTool.SPEED -> speed = m
            EditTool.FRAME -> frame = m
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    ) {
        Text(
            "Edit", Modifier.padding(top = 20.dp, bottom = 16.dp),
            fontSize = 28.sp, fontWeight = FontWeight.Bold, color = pal.fg,
        )
        EditTool.values().toList().chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t -> IconTile(t.icon, t.desc, Modifier.weight(1f)) { pick = t } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(1.dp).background(pal.line))
        if (vids.isEmpty()) {
            Text(
                "Belum ada video. Tekan tombol + untuk merekam.",
                Modifier.fillMaxWidth().padding(vertical = 24.dp), color = pal.mut,
            )
        } else {
            vids.take(9).chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { m -> VideoCell(m, Modifier.weight(1f)) { chosen = m } }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(LocalNavInset.current))
    }

    // pilih alat -> pilih video
    pick?.let { t ->
        PickDialog(title = t.desc, list = vids, onDismiss = { pick = null }, icon = t.icon) { m ->
            pick = null
            doTool(t, m)
        }
    }

    // ketuk video terbaru -> deretan ikon aksi
    chosen?.let { m ->
        ModalBottomSheet(onDismissRequest = { chosen = null }, containerColor = pal.sheet) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Thumb(m)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            m.name.substringBeforeLast('.'), fontSize = 16.sp, color = pal.fg,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(metaText(m), fontSize = 13.sp, color = pal.mut)
                    }
                }
                Spacer(Modifier.height(18.dp))
                val acts = listOf(Act(Icons.Outlined.PlayArrow, "Putar") { chosen = null; onPlay(m) }) +
                    EditTool.values().map { t -> Act(t.icon, t.desc) { chosen = null; doTool(t, m) } }
                acts.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { a -> RoundBtn(a.icon, a.desc, Modifier.weight(1f)) { a.go() } }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    trim?.let { m ->
        TrimDialog(m, onDismiss = { trim = null }) { msg -> trim = null; toast(msg); bump++ }
    }

    enhance?.let { m ->
        EnhanceDialog(onDismiss = { enhance = null }) { lvl ->
            enhance = null
            job("Video jernih tersimpan") { Enhancer.enhance(ctx, m.uri, lvl) { p -> pct = p } }
        }
    }

    speed?.let { m ->
        SpeedDialog(onDismiss = { speed = null }) { f ->
            speed = null
            job("Video tersimpan") { VideoTools.speed(ctx, m.uri, f) }
        }
    }

    frame?.let { m ->
        FrameDialog(m, onDismiss = { frame = null }) { ms ->
            frame = null
            job("Gambar tersimpan di tab Gambar") { VideoTools.frame(ctx, m.uri, ms) }
        }
    }

    if (busy) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = pal.card,
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp), color = Accent, strokeWidth = 3.dp)
                    Spacer(Modifier.width(16.dp))
                    Text(if (pct >= 0) "Memproses… $pct%" else "Memproses…", color = pal.fg)
                }
            },
            confirmButton = {},
        )
    }
}
