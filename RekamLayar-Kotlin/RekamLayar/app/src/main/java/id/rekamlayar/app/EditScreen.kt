package id.rekamlayar.app

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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

@Composable
private fun AlatKartu(icon: ImageVector, judul: String, ket: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .shadow(2.dp, RoundedCornerShape(22.dp), clip = false)
            .clip(RoundedCornerShape(22.dp))
            .background(pal.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(Accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(24.dp), tint = Accent) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(judul, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = pal.fg)
            Text(ket, fontSize = 13.sp, color = pal.mut)
        }
        Icon(Icons.Filled.ChevronRight, null, tint = pal.mut)
    }
}

/** Tab Edit: pangkas video, ambil audio (M4A), buka di aplikasi editor lain. */
@Composable
fun EditScreen(refresh: Int, toast: (String) -> Unit, onPlay: (Item) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var vids by remember { mutableStateOf(emptyList<Item>()) }
    var bump by remember { mutableStateOf(0) }
    var pick by remember { mutableStateOf<String?>(null) } // trim | audio | edit
    var trim by remember { mutableStateOf<Item?>(null) }
    var chosen by remember { mutableStateOf<Item?>(null) }

    LaunchedEffect(refresh, bump) {
        vids = withContext(Dispatchers.IO) { MediaRepo.list(ctx, Kind.VIDEO) }
    }

    fun run(mode: String, m: Item) {
        when (mode) {
            "trim" -> trim = m
            "audio" -> scope.launch {
                toast("Memproses…")
                val r = withContext(Dispatchers.IO) { runCatching { VideoTools.extractAudio(ctx, m.uri) } }
                toast(if (r.isSuccess) "Audio tersimpan di Koleksi" else (r.exceptionOrNull()?.message ?: "Gagal"))
                bump++
            }
            else -> {
                val i = Intent(Intent.ACTION_EDIT).setDataAndType(m.uri, "video/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                runCatching { ctx.startActivity(Intent.createChooser(i, "Edit dengan")) }
                    .onFailure { toast("Tidak ada aplikasi editor video") }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    ) {
        Text("Edit", Modifier.padding(top = 20.dp, bottom = 4.dp), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = pal.fg)
        Text(
            "Pilih alat, lalu pilih video yang mau diolah.",
            Modifier.padding(start = 2.dp, bottom = 16.dp), color = pal.mut, fontSize = 14.sp,
        )
        AlatKartu(Icons.Outlined.ContentCut, "Pangkas Video", "Potong awal dan akhir tanpa mengurangi kualitas") { pick = "trim" }
        AlatKartu(Icons.Outlined.Audiotrack, "Video ke Audio (M4A)", "Ambil suara dari video jadi file audio") { pick = "audio" }
        AlatKartu(Icons.Outlined.Edit, "Edit di Aplikasi Lain", "Buka video di aplikasi editor pilihanmu") { pick = "edit" }

        Text(
            "Video terbaru", Modifier.padding(top = 16.dp, bottom = 8.dp),
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = pal.fg,
        )
        if (vids.isEmpty()) {
            Text(
                "Belum ada video. Tekan tombol + untuk merekam.",
                Modifier.fillMaxWidth().padding(vertical = 24.dp), color = pal.mut,
            )
        } else {
            vids.take(8).forEach { m ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { chosen = m }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumb(m)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            m.name.substringBeforeLast('.'), fontSize = 16.sp, color = pal.fg,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(metaText(m), fontSize = 13.sp, color = pal.mut)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = pal.mut)
                }
            }
        }
        Spacer(Modifier.height(LocalNavInset.current))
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
            run(mode, m)
        }
    }

    chosen?.let { m ->
        AlertDialog(
            onDismissRequest = { chosen = null },
            containerColor = pal.card,
            title = { Text(m.name.substringBeforeLast('.'), color = pal.fg, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    listOf(
                        "Putar" to "play", "Pangkas" to "trim", "Ambil audio (M4A)" to "audio", "Edit di aplikasi lain" to "edit",
                    ).forEach { (label, mode) ->
                        Text(
                            label,
                            Modifier.fillMaxWidth().clickable {
                                chosen = null
                                if (mode == "play") onPlay(m) else run(mode, m)
                            }.padding(vertical = 12.dp),
                            fontSize = 16.sp, color = pal.fg,
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { chosen = null }) { Text("Batal", color = pal.mut) } },
        )
    }

    trim?.let { m ->
        TrimDialog(m, onDismiss = { trim = null }) { msg -> trim = null; toast(msg); bump++ }
    }
}
