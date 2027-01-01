package id.rekamlayar.app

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
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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

/** Kartu pop-up: judul dan tombol tutup, garis, lalu isi. */
@Composable
private fun InfoCard(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(shape).background(pal.card).border(1.dp, pal.line, shape)) {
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

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    Text(
        text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(10.dp),
        color = pal.mut, textAlign = TextAlign.Center, textDecoration = TextDecoration.Underline,
    )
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

    if (i.newsText.isNotBlank() && !newsClosed && store.getString("news", "") != news) {
        val done = {
            store.edit().putString("news", news).apply()
            newsClosed = true
        }
        InfoCard(i.newsTitle.ifBlank { "Pengumuman" }, { newsClosed = true }) {
            InfoBox { Text(i.newsText, color = pal.fg, fontSize = 14.sp) }
            BigButton("Mengerti") { done() }
        }
    } else if (i.channelUrl.startsWith("https://") && !channelClosed &&
        store.getString("followed", "") != i.channelUrl
    ) {
        // tidak ditampilkan lagi untuk saluran yang sama setelah "Ikuti" atau "Sudah ikuti"
        val done = {
            store.edit().putString("followed", i.channelUrl).apply()
            channelClosed = true
        }
        InfoCard(i.channelTitle, { channelClosed = true }) {
            InfoBox { Text(i.channelText, color = pal.fg, fontSize = 14.sp) }
            BigButton("Ikuti saluran") {
                done()
                openLink(ctx, i.channelUrl)
            }
            LinkText("Sudah ikuti") { done() }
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
        BigButton(if (busy) "Mengunduh $percent%" else "Unduh & pasang$size", !busy) { start() }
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
