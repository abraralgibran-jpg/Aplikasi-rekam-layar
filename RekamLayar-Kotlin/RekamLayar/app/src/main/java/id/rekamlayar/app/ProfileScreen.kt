package id.rekamlayar.app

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun Statistik(angka: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(pal.card).padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(angka, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = pal.fg)
        Text(label, fontSize = 13.sp, color = pal.mut)
    }
}

@Composable
private fun BarisInfo(judul: String, nilai: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(judul, Modifier.weight(1f), fontSize = 16.sp, color = pal.fg)
        Text(nilai, fontSize = 15.sp, color = pal.mut)
    }
}

/** Tab Profil: nama (bisa diubah), statistik rekaman, penyimpanan, dan pengaturan perekaman saat ini. */
@Composable
fun ProfileScreen(p: Prefs, refresh: Int) {
    val ctx = LocalContext.current
    var all by remember { mutableStateOf(emptyMap<Kind, List<Item>>()) }
    var ubah by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        all = withContext(Dispatchers.IO) { Kind.values().associateWith { MediaRepo.list(ctx, it) } }
    }
    val video = all[Kind.VIDEO].orEmpty()
    val total = all.values.sumOf { l -> l.sumOf { it.size } }
    val durasi = video.sumOf { it.durMs } / 1000
    val nama = p.name.ifBlank { "Pengguna" }
    val cfg = p.cfg(ctx)
    val st = remember { storage() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text("Profil", Modifier.padding(top = 20.dp, bottom = 16.dp), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = pal.fg)

        Cardy {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(88.dp).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Color(0xFFFF8A63), Accent))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(nama.first().uppercaseChar().toString(), fontSize = 38.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Spacer(Modifier.height(12.dp))
                Text(nama, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = pal.fg)
                Text("Pembuat konten", fontSize = 14.sp, color = pal.mut)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Ubah nama",
                    Modifier.clip(CircleShape).background(pal.gray).clickable { ubah = true }
                        .padding(horizontal = 20.dp, vertical = 9.dp),
                    fontSize = 14.sp, color = pal.fg,
                )
            }
        }

        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Statistik(video.size.toString(), "Video", Modifier.weight(1f))
            Statistik(all[Kind.IMAGE].orEmpty().size.toString(), "Gambar", Modifier.weight(1f))
            Statistik(all[Kind.AUDIO].orEmpty().size.toString(), "Audio", Modifier.weight(1f))
        }

        Cardy(Modifier.padding(top = 14.dp)) {
            BarisInfo("Total durasi video", hms(durasi))
            BarisInfo("Ruang dipakai rekaman", sizeText(total))
            BarisInfo("Penyimpanan kosong", gb(st.first) + " dari " + gb(st.second))
        }

        Text("Pengaturan perekaman", Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp), fontSize = 15.sp, color = pal.mut)
        Cardy {
            BarisInfo("Resolusi", p.qualityLabel + " · " + cfg.h.coerceAtLeast(cfg.w).toString() + "×" + minOf(cfg.w, cfg.h))
            BarisInfo("FPS", cfg.fps.toString())
            BarisInfo("Suara", p.audioLabel)
            BarisInfo("Format", p.codecLabel)
            BarisInfo("Posisi layar", p.orientLabel)
        }

        Text(
            "Rekam Layar 1.1", Modifier.fillMaxWidth().padding(top = 22.dp), fontSize = 13.sp, color = pal.mut,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(LocalNavInset.current))
    }

    if (ubah) {
        var teks by remember { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { ubah = false },
            containerColor = pal.card,
            title = { Text("Nama profil", color = pal.fg) },
            text = {
                OutlinedTextField(
                    value = teks, onValueChange = { if (it.length <= 24) teks = it },
                    singleLine = true, placeholder = { Text("Nama kamu") },
                )
            },
            confirmButton = { TextButton(onClick = { p.saveName(teks); ubah = false }) { Text("Simpan", color = Accent) } },
            dismissButton = { TextButton(onClick = { ubah = false }) { Text("Batal", color = pal.mut) } },
        )
    }
}
