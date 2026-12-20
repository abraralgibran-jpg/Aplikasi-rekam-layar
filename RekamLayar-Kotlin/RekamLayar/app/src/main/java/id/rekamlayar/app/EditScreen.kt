package id.rekamlayar.app

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/** Info tambahan video untuk kartu: kecepatan bingkai rata-rata hasil hitung jumlah frame / durasi. */
private data class VideoMeta(val fps: Int)

private object MetaCache {
    val map = ConcurrentHashMap<String, VideoMeta>()

    fun load(ctx: Context, m: Item): VideoMeta {
        val mr = MediaMetadataRetriever()
        var fps = 0
        runCatching {
            mr.setDataSource(ctx, m.uri)
            val frames = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
            val dur = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            if (frames != null && dur != null && dur > 0) fps = (frames * 1000.0 / dur).roundToInt()
        }
        runCatching { mr.release() }
        val r = VideoMeta(fps)
        map[m.uri.toString()] = r
        return r
    }
}

private fun dayLabel(sec: Long): String {
    val d = Instant.ofEpochSecond(sec).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (d) {
        today -> "Hari ini"
        today.minusDays(1) -> "Kemarin"
        else -> d.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("id")))
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text, fontSize = 12.sp, color = pal.fg, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.14f))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
private fun EditCard(m: Item, onOpen: () -> Unit, onRename: () -> Unit) {
    val ctx = LocalContext.current
    val meta by produceState<VideoMeta?>(MetaCache.map[m.uri.toString()], m.uri) {
        if (value == null) value = withContext(Dispatchers.IO) { MetaCache.load(ctx, m) }
    }
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(24.dp))
            .background(pal.card).clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(78.dp).height(104.dp).clip(RoundedCornerShape(18.dp))) {
            ThumbBox(m, Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                m.name.substringBeforeLast('.'), fontSize = 17.sp, fontWeight = FontWeight.Bold,
                color = pal.fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(mmss((m.durMs / 1000).toInt()))
                if (m.w > 0 && m.h > 0) Pill(m.w.toString() + "×" + m.h)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(sizeText(m.size))
                val f = meta?.fps ?: 0
                if (f > 0) Pill("$f fps")
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.MoreVert, "Menu", tint = pal.mut)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; onOpen() })
                    DropdownMenuItem(text = { Text("Ganti nama") }, onClick = { menu = false; onRename() })
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(Accent).clickable(onClick = onOpen),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Edit, "Edit", Modifier.size(22.dp), tint = Color.White) }
        }
    }
}

/**
 * Tab Edit: daftar video (dikelompokkan per tanggal) dengan info ukuran, resolusi, fps, durasi.
 * Ketuk kartu atau tombol pensil untuk membuka editor. Alat edit ada di dalam editor.
 */
@Composable
fun EditScreen(refresh: Int, toast: (String) -> Unit, onEdit: (Item) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var vids by remember { mutableStateOf(emptyList<Item>()) }
    var bump by remember { mutableStateOf(0) }
    var sort by rememberSaveable { mutableStateOf(0) } // 0 terbaru, 1 terlama, 2 nama, 3 ukuran
    var renaming by remember { mutableStateOf<Item?>(null) }
    LaunchedEffect(refresh, bump) {
        vids = withContext(Dispatchers.IO) { MediaRepo.list(ctx, Kind.VIDEO) }
    }
    val sorted = remember(vids, sort) {
        when (sort) {
            1 -> vids.sortedBy { it.sec }
            2 -> vids.sortedBy { it.name.lowercase() }
            3 -> vids.sortedByDescending { it.size }
            else -> vids.sortedByDescending { it.sec }
        }
    }
    val groups = remember(sorted, sort) {
        if (sort <= 1) sorted.groupBy { dayLabel(it.sec) } else mapOf("" to sorted)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.padding(top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Edit", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = pal.fg)
            Spacer(Modifier.weight(1f))
            Text("${vids.size} video", fontSize = 14.sp, color = pal.mut)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Terbaru", "Terlama", "Nama", "Ukuran").forEachIndexed { i, label ->
                val sel = sort == i
                Text(
                    label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    color = if (sel) Color.White else pal.fg,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp))
                        .background(if (sel) Accent else pal.fg.copy(alpha = 0.08f))
                        .clickable { sort = i }.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        if (vids.isEmpty()) {
            Text(
                "Belum ada video. Tekan tombol + untuk merekam.",
                Modifier.fillMaxWidth().padding(vertical = 24.dp), color = pal.mut,
            )
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = LocalNavInset.current)) {
                groups.forEach { (day, list) ->
                    if (day.isNotEmpty()) {
                        item(key = "h$day") {
                            Text(
                                day, Modifier.padding(top = 10.dp, bottom = 8.dp),
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pal.mut,
                            )
                        }
                    }
                    items(list, key = { it.uri.toString() }) { m ->
                        EditCard(m, onOpen = { onEdit(m) }, onRename = { renaming = m })
                    }
                }
            }
        }
    }
    renaming?.let { m ->
        RenameDialog(m.name.substringBeforeLast('.'), { renaming = null }) { nm ->
            renaming = null
            scope.launch {
                val r = withContext(Dispatchers.IO) { MediaRepo.rename(ctx, m.kind, m.uri, nm) }
                toast(if (r != null) "Nama diganti" else "Gagal mengganti nama")
                bump++
            }
        }
    }
}
