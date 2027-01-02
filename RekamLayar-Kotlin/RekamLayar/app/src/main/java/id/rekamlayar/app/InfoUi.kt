package id.rekamlayar.app

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.animateFloatAsState
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun toast(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()

private fun openLink(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { toast(ctx, "Tautan tidak bisa dibuka") }
}

// Ukuran pop-up: di tengah layar, tidak lebih lebar dari ini, dan selalu berjarak dari tepi.
private val PopupMaxWidth = 320.dp
private val PopupMargin = 24.dp
private val PopupProperties = DialogProperties(usePlatformDefaultWidth = false)

private fun Modifier.popupFrame() = padding(PopupMargin).widthIn(max = PopupMaxWidth).fillMaxWidth()

/** Kartu pop-up: judul dan tombol tutup, garis, lalu isi. */
@Composable
private fun InfoCard(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = onClose, properties = PopupProperties) {
        Column(Modifier.popupFrame().clip(shape).background(pal.card).border(1.dp, pal.line, shape)) {
            Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = pal.fg)
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Tutup", tint = pal.fg) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

/** Kotak isi berbingkai di dalam kartu. */
@Composable
private fun InfoBox(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(pal.bg).border(1.dp, pal.line, shape)
            .heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (enabled) Accent else pal.gray)
            .clickable(enabled = enabled, onClick = onClick).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (enabled) Color.White else pal.mut)
    }
}

/** Tombol unduh bergaya sama dengan BigButton; loading mengisi tombolnya. [percent] -1 = belum mengunduh. */
@Composable
private fun DownloadButton(percent: Int, label: String, onClick: () -> Unit) {
    val busy = percent >= 0
    val fill by animateFloatAsState(if (busy) percent / 100f else 0f, label = "unduh")
    Box(
        Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(16.dp))
            .background(if (busy) Accent.copy(alpha = 0.45f) else Accent).clickable(enabled = !busy, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(fill).background(Accent))
        val text = when {
            percent >= 100 -> "Memasang\u2026"
            busy -> "Mengunduh $percent%"
            else -> label
        }
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    Text(
        text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(10.dp),
        color = pal.mut, textAlign = TextAlign.Center, textDecoration = TextDecoration.Underline,
    )
}

private val Blue = Color(0xFF3A62CF)
private val Night = Color(0xFF17203A)
private val Soft = Color(0xFF5F6580)
private val Tint = Color(0xFFE3ECFD)

/** Kartu putih sesuai foto referensi: ikon besar dengan percikan di kiri, judul di kanan. */
@Composable
private fun PhotoCard(icon: ImageVector, tilt: Float, title: String, subtitle: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = PopupProperties) {
        Box(Modifier.popupFrame().clip(RoundedCornerShape(28.dp)).background(Color.White)) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(116.dp, 124.dp)) {
                        Box(Modifier.offset((-24).dp, 0.dp).size(124.dp).clip(CircleShape).background(Tint))
                        Icon(icon, null, Modifier.align(Alignment.Center).size(74.dp).rotate(tilt), tint = Blue)
                        listOf(Triple(88, 18, -60f), Triple(96, 32, -32f), Triple(99, 48, 0f)).forEach { (x, y, angle) ->
                            Box(Modifier.offset(x.dp, y.dp).size(15.dp, 5.dp).rotate(angle).clip(CircleShape).background(Blue.copy(alpha = 0.75f)))
                        }
                    }
                    Column(Modifier.weight(1f).padding(top = 40.dp, end = 16.dp, bottom = 8.dp)) {
                        Text(title, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = Night)
                        if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(top = 6.dp), fontSize = 13.sp, color = Soft)
                    }
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(Tint))
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
            }
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd)) { Icon(Icons.Outlined.Close, "Tutup", tint = Night) }
        }
    }
}

@Composable
private fun BlueButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Blue).clickable(onClick = onClick).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White) }
}

@Composable
private fun Feature(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Blue)
        }
        Text(text, fontSize = 14.sp, color = Night)
    }
}

/** Pop-up saat aplikasi dibuka, satu per satu: versi baru, pengumuman, lalu ajakan ikuti saluran. */
@Composable
fun InfoPopups() {
    val ctx = LocalContext.current
    val store = remember { ctx.getSharedPreferences("info", Context.MODE_PRIVATE) }
    var update by remember { mutableStateOf<Update?>(null) }
    var info by remember { mutableStateOf<Info?>(null) }
    var updateClosed by rememberSaveable { mutableStateOf(false) }
    var newsClosed by rememberSaveable { mutableStateOf(false) }
    var channelClosed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val found = withContext(Dispatchers.IO) {
            Pair(runCatching { Updater.newVersion(ctx) }.getOrNull(), Updater.info())
        }
        update = found.first
        info = found.second
    }

    val u = update
    if (u != null && !updateClosed && store.getString("skip", "") != u.name) {
        UpdateDialog(u) { updateClosed = true }
        return
    }
    val i = info ?: return
    val news = i.newsTitle + "\n" + i.newsText

    // dihitung per hari; pesan baru atau hari baru mulai dari nol lagi
    val today = LocalDate.now().toString()
    val shown = if (store.getString("newsDay", "") == today && store.getString("news", "") == news) {
        store.getInt("newsCount", 0)
    } else {
        0
    }

    if (i.newsText.isNotBlank() && !newsClosed && shown < i.newsPerDay) {
        val done = {
            store.edit().putString("news", news).putString("newsDay", today).putInt("newsCount", shown + 1).apply()
            newsClosed = true
        }
        PhotoCard(Icons.Filled.Info, 0f, i.newsTitle.ifBlank { "Informasi" }, "", { done() }) {
            Text(i.newsText, color = Soft, fontSize = 15.sp)
            BlueButton("Mengerti  \u2192") { done() }
        }
    } else if (i.channelUrl.startsWith("https://") && !channelClosed &&
        store.getString("followed", "") != i.channelUrl
    ) {
        // tidak ditampilkan lagi untuk saluran yang sama setelah "Ikuti" atau "Sudah ikuti"
        val done = {
            store.edit().putString("followed", i.channelUrl).apply()
            channelClosed = true
        }
        PhotoCard(Icons.Filled.Campaign, -18f, i.channelTitle, i.channelText, { channelClosed = true }) {
            Feature(Icons.Filled.Bolt, "Update fitur terbaru lebih cepat")
            Feature(Icons.Filled.Campaign, "Pengumuman penting langsung ke HP kamu")
            Feature(Icons.Filled.Star, "Tetap terhubung dengan pengembang")
            BlueButton("Gabung Saluran Sekarang  \u2192") {
                done()
                openLink(ctx, i.channelUrl)
            }
            Text(
                "Nanti Saja", Modifier.fillMaxWidth().clickable { channelClosed = true }.padding(8.dp),
                color = Soft, textAlign = TextAlign.Center, textDecoration = TextDecoration.Underline,
            )
        }
    }
}

private fun dateText(iso: String): String = runCatching {
    LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("id")))
}.getOrDefault(iso)

@Composable
private fun UpdateDialog(u: Update, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { ctx.getSharedPreferences("info", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var percent by remember { mutableStateOf(-1) } // -1 = tidak sedang mengunduh
    var note by remember { mutableStateOf("") }
    var skip by remember { mutableStateOf(store.getString("skip", "") == u.name) }
    val busy = percent >= 0

    fun start() {
        if (RecorderBus.state.value.recording) {
            note = "Selesaikan rekaman dulu."
            return
        }
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            note = "Izinkan pemasangan dari Reko, lalu ketuk Unduh lagi."
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)),
                )
            }
            return
        }
        percent = 0
        note = ""
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { Updater.install(ctx.applicationContext, u.apk) { percent = it } }.isSuccess
            }
            percent = -1
            note = if (ok) "Unduhan selesai. Lanjutkan di jendela pemasangan." else "Gagal mengunduh. Cek internet lalu coba lagi."
        }
    }

    InfoCard("Pembaruan Tersedia", { if (!busy) onClose() }) {
        InfoBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("v" + u.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = pal.fg)
                Text(
                    "Terbaru",
                    Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(pal.gray)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = pal.fg,
                )
                Text(dateText(u.date), Modifier.weight(1f), fontSize = 12.sp, color = pal.mut, textAlign = TextAlign.End)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(pal.line))
            val strong = pal.fg
            u.notes.split(';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
                val cut = line.indexOf(':').let { if (it in 1..30) it + 1 else 0 } // "Judul: isi"
                Text(
                    buildAnnotatedString {
                        append("•  ")
                        withStyle(SpanStyle(color = strong, fontWeight = FontWeight.Bold)) { append(line.substring(0, cut)) }
                        append(line.substring(cut))
                    },
                    fontSize = 14.sp, color = pal.mut,
                )
            }
        }
        if (note.isNotEmpty()) Text(note, fontSize = 13.sp, color = pal.mut)
        val size = if (u.size > 0) " (" + String.format(Locale.US, "%.1f MB", u.size / 1e6) + ")" else ""
        DownloadButton(percent, "Unduh & pasang$size") { start() }
        LinkText("Buka di GitHub") {
            openLink(ctx, "https://github.com/abraralgibran-jpg/Aplikasi-rekam-layar/releases/tag/" + u.name)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = skip,
                onCheckedChange = {
                    skip = it
                    store.edit().putString("skip", if (it) u.name else "").apply()
                },
            )
            Text("Jangan tampilkan lagi versi ini", fontSize = 14.sp, color = pal.fg)
        }
    }
}

/** Bagian "Info" di halaman Pengaturan. */
@Composable
fun InfoSection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf(Info()) }
    var found by remember { mutableStateOf<Update?>(null) }
    var checking by remember { mutableStateOf(false) }
    val version = remember { Updater.versionName(ctx) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { Updater.info() }
        if (loaded != null) info = loaded
    }

    Text("Info", Modifier.padding(start = 4.dp, top = 4.dp, bottom = 6.dp), fontSize = 15.sp, color = pal.mut)
    SetRow(Icons.Outlined.SystemUpdate, "Cek Pembaruan", if (checking) "Memeriksa…" else "v$version") {
        if (!checking) {
            checking = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { Updater.newVersion(ctx) } }
                checking = false
                found = result.getOrNull()
                if (result.isFailure) toast(ctx, "Tidak bisa memeriksa. Cek internet.")
                else if (found == null) toast(ctx, "Sudah versi terbaru")
            }
        }
    }
    if (info.channelUrl.startsWith("https://")) {
        SetRow(Icons.Outlined.Campaign, "Saluran WhatsApp") { openLink(ctx, info.channelUrl) }
    }
    info.links.forEach { link ->
        SetRow(Icons.Outlined.Link, link.name) { openLink(ctx, link.url) }
    }
    found?.let { u -> UpdateDialog(u) { found = null } }
}
