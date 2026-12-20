package id.rekamlayar.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(refresh: Int, toast: (String) -> Unit, onPlay: (Item) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(0) }
    var all by remember { mutableStateOf(emptyMap<Kind, List<Item>>()) }
    var bump by remember { mutableIntStateOf(0) }
    var pick by remember { mutableStateOf<String?>(null) } // edit | trim | audio
    var trim by remember { mutableStateOf<Item?>(null) }
    var renaming by remember { mutableStateOf<Item?>(null) }
    var ask by remember { mutableStateOf<Item?>(null) }
    val kinds = listOf(Kind.VIDEO, Kind.IMAGE, Kind.AUDIO)
    val names = listOf("video", "gambar", "audio")

    LaunchedEffect(refresh, bump) {
        all = withContext(Dispatchers.IO) { Kind.values().associateWith { MediaRepo.list(ctx, it) } }
    }
    val delLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { bump++ }
    val shown = all[kinds[tab]].orEmpty()
    val vids = all[Kind.VIDEO].orEmpty()

    // ketuk item: video & audio diputar, gambar dibuka, semuanya di dalam aplikasi
    fun play(m: Item) = onPlay(m)

    fun delete(m: Item) {
        try {
            MediaRepo.delete(ctx, m.uri)
            bump++
        } catch (e: SecurityException) {
            // file bukan milik instalasi ini (mis. setelah install ulang): minta izin hapus ke sistem
            if (Build.VERSION.SDK_INT >= 30) {
                val sender = MediaStore.createDeleteRequest(ctx.contentResolver, listOf(m.uri)).intentSender
                delLauncher.launch(IntentSenderRequest.Builder(sender).build())
            } else {
                toast("Tidak bisa menghapus file ini")
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            "Video", Modifier.padding(top = 20.dp, bottom = 8.dp),
            fontSize = 28.sp, fontWeight = FontWeight.Bold, color = pal.fg,
        )
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            listOf("Video", "Gambar", "Audio").forEachIndexed { i, t ->
                Column(
                    Modifier
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { tab = i }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        t, fontSize = 19.sp,
                        fontWeight = if (i == tab) FontWeight.Bold else FontWeight.Medium,
                        color = if (i == tab) pal.fg else pal.mut,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.width(26.dp).height(3.dp).clip(CircleShape)
                            .background(if (i == tab) Accent else Color.Transparent),
                    )
                }
            }
        }
        if (shown.isEmpty()) {
            Text(
                "Belum ada ${names[tab]}.", Modifier.fillMaxWidth().padding(vertical = 56.dp),
                color = pal.mut, textAlign = TextAlign.Center,
            )
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = LocalNavInset.current)) {
                shown.groupBy { dayText(it.sec) }.forEach { (day, list) ->
                    item(key = "h$day") {
                        Text(
                            day, Modifier.padding(top = 20.dp, bottom = 10.dp),
                            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = pal.fg,
                        )
                    }
                    items(list, key = { it.uri.toString() }) { m ->
                        ItemRow(m, onPlay = { play(m) }, onTrim = { trim = m }, onRename = { renaming = m }, onDelete = { ask = m })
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

    pick?.let { mode ->
        PickDialog(
            title = when (mode) {
                "trim" -> "Pangkas video"
                "audio" -> "Ambil audio dari video"
                else -> "Edit video"
            },
            list = vids,
            onDismiss = { pick = null },
        ) { m ->
            pick = null
            when (mode) {
                "trim" -> { trim = m }
                "audio" -> {
                    scope.launch {
                        toast("Memproses…")
                        val r = withContext(Dispatchers.IO) { runCatching { VideoTools.extractAudio(ctx, m.uri) } }
                        toast(if (r.isSuccess) "Audio tersimpan di tab Audio" else (r.exceptionOrNull()?.message ?: "Gagal"))
                        bump++
                    }
                }
                else -> toast("Buka tab Edit untuk mengolah video")
            }
        }
    }

    trim?.let { m ->
        TrimDialog(m, onDismiss = { trim = null }) { msg -> trim = null; toast(msg); bump++ }
    }

    ask?.let { m ->
        AlertDialog(
            onDismissRequest = { ask = null },
            containerColor = pal.card,
            title = { Text("Hapus file?", color = pal.fg) },
            text = { Text(m.name, color = pal.mut) },
            confirmButton = { TextButton(onClick = { ask = null; delete(m) }) { Text("Hapus", color = Accent) } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Batal", color = pal.mut) } },
        )
    }
}

@Composable
fun QuickCard(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier
            .shadow(2.dp, RoundedCornerShape(20.dp), clip = false)
            .clip(RoundedCornerShape(20.dp))
            .background(pal.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .widthIn(min = 92.dp, max = 150.dp),
    ) {
        Icon(icon, null, Modifier.size(28.dp), tint = pal.fg)
        Spacer(Modifier.height(12.dp))
        Text(label, fontSize = 14.sp, color = pal.fg)
    }
}

@Composable
fun ItemRow(m: Item, onPlay: () -> Unit, onTrim: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(bottom = 14.dp)) {
        Thumb(m)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                m.name.substringBeforeLast('.'), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                color = pal.fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(metaText(m), fontSize = 13.5.sp, lineHeight = 20.sp, color = pal.mut)
        }
        Column(
            Modifier.height(82.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.MoreVert, "Menu", tint = pal.mut)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (m.kind == Kind.IMAGE) "Buka" else "Putar") },
                        onClick = { menu = false; onPlay() },
                    )
                    if (m.kind == Kind.VIDEO) {
                        DropdownMenuItem(text = { Text("Pangkas") }, onClick = { menu = false; onTrim() })
                    }
                    DropdownMenuItem(text = { Text("Ganti nama") }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text("Bagikan") }, onClick = { menu = false; shareItem(ctx, m) })
                    DropdownMenuItem(text = { Text("Hapus") }, onClick = { menu = false; onDelete() })
                }
            }
            Row {
                if (m.kind == Kind.VIDEO) {
                    IconButton(onClick = onTrim, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Outlined.ContentCut, "Pangkas", tint = pal.fg)
                    }
                }
                IconButton(onClick = { shareItem(ctx, m) }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.Share, "Bagikan", tint = pal.fg)
                }
            }
        }
    }
}

/** Cache thumbnail di memori: gulir bolak-balik tidak memuat ulang gambar (tidak tersendat). */
object ThumbCache {
    private val c = object : android.util.LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(k: String, v: Bitmap) = v.byteCount
    }
    fun get(k: String): Bitmap? = c.get(k)
    fun put(k: String, v: Bitmap) { c.put(k, v) }
}

@Composable
fun Thumb(m: Item) {
    val ctx = LocalContext.current
    val key = m.uri.toString()
    val bmp by produceState<Bitmap?>(ThumbCache.get(key), m.uri) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(m.uri, android.util.Size(300, 300), null) }.getOrNull()
        }?.also { ThumbCache.put(key, it) }
    }
    Box(
        Modifier.size(82.dp).clip(RoundedCornerShape(14.dp)).background(pal.gray),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b != null) {
            Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else if (m.kind == Kind.AUDIO) {
            Icon(Icons.Outlined.Audiotrack, null, tint = pal.mut)
        }
        if (m.kind != Kind.IMAGE) {
            Text(
                mmss((m.durMs / 1000).toInt()),
                Modifier.align(Alignment.BottomStart).padding(6.dp, 4.dp),
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 4f)),
            )
        }
    }
}

/** Pilih video: lembar bawah berisi kotak thumbnail + durasi (tanpa daftar teks). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDialog(
    title: String, list: List<Item>, onDismiss: () -> Unit,
    icon: ImageVector? = null, onPick: (Item) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = pal.sheet) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(Modifier.padding(start = 4.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(icon, title, Modifier.size(22.dp), tint = Accent) }
                } else {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = pal.fg)
                }
            }
            if (list.isEmpty()) {
                Text("Belum ada video. Tekan tombol + untuk merekam.", Modifier.padding(vertical = 24.dp), color = pal.mut)
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.heightIn(max = 460.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    gridItems(list, key = { it.uri.toString() }) { m -> VideoCell(m) { onPick(m) } }
                }
            }
        }
    }
}

/** Thumbnail memenuhi kotak (memakai cache yang sama dengan Thumb). */
@Composable
fun ThumbBox(m: Item, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val key = m.uri.toString()
    val bmp by produceState<Bitmap?>(ThumbCache.get(key), m.uri) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { ctx.contentResolver.loadThumbnail(m.uri, android.util.Size(300, 300), null) }.getOrNull()
        }?.also { ThumbCache.put(key, it) }
    }
    Box(modifier.background(pal.gray), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** Kotak video: thumbnail + durasi di pojok kanan bawah. */
@Composable
fun VideoCell(m: Item, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.aspectRatio(0.8f).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)) {
        ThumbBox(m, Modifier.fillMaxSize())
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text(
                mmss((m.durMs / 1000).toInt()), Modifier.align(Alignment.BottomEnd),
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrimDialog(m: Item, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dur = m.durMs.coerceAtLeast(1000L).toFloat()
    var r by remember { mutableStateOf(0f..dur) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = pal.card,
        title = { Text("Pangkas Video", color = pal.fg) },
        text = {
            Column {
                Text(m.name.substringBeforeLast('.'), fontSize = 14.sp, color = pal.mut)
                Text(
                    mmss((r.start / 1000).toInt()) + " – " + mmss((r.endInclusive / 1000).toInt()),
                    Modifier.padding(top = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = pal.fg,
                )
                RangeSlider(
                    value = r, onValueChange = { r = it }, valueRange = 0f..dur,
                    colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),
                )
                Text(
                    "Dipotong tanpa encode ulang: cepat dan kualitas tetap. Titik potong bergeser ke keyframe terdekat.",
                    fontSize = 12.sp, color = pal.mut,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            runCatching { VideoTools.trim(ctx, m.uri, r.start.toLong(), r.endInclusive.toLong()) }
                        }
                        onDone(if (res.isSuccess) "Hasil pangkas tersimpan" else (res.exceptionOrNull()?.message ?: "Gagal memangkas"))
                    }
                },
            ) { Text(if (busy) "Memproses…" else "Pangkas", color = Accent) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Batal", color = pal.mut) } },
    )
}

fun metaText(m: Item): String {
    val s = sizeText(m.size)
    return when (m.kind) {
        Kind.VIDEO -> {
            val q = if (m.w > 0 && m.h > 0) {
                "${min(m.w, m.h)}P (" + (if (m.h >= m.w) "Potret" else "Lanskap") + ")"
            } else "Video"
            q + "\n" + s
        }
        Kind.IMAGE -> "${m.w}×${m.h}\n$s"
        Kind.AUDIO -> "Audio M4A\n$s"
    }
}

fun openItem(ctx: Context, m: Item) {
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(m.uri, m.kind.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }
}

fun shareItem(ctx: Context, m: Item) {
    val i = Intent(Intent.ACTION_SEND).setType(m.kind.mime)
        .putExtra(Intent.EXTRA_STREAM, m.uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { ctx.startActivity(Intent.createChooser(i, "Bagikan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Dialog ganti nama (tanpa ekstensi). */
@Composable
fun RenameDialog(initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pal.card,
        title = { Text("Ganti nama", color = pal.fg) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = pal.fg, unfocusedTextColor = pal.fg, focusedBorderColor = Accent,
                    unfocusedBorderColor = pal.mut, cursorColor = Accent,
                ),
            )
        },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onOk(text) }) { Text("Simpan", color = Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = pal.mut) } },
    )
}
