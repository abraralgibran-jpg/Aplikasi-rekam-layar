package id.rekamlayar.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SettingsScreen(
    p: Prefs,
    notifOn: Boolean,
    onNotif: () -> Unit,
    onOpen: (String) -> Unit,
    onHelp: () -> Unit,
) {
    val ctx = LocalContext.current
    val free = remember { storage().first }
    val effBitrate = (p.cfg(ctx).bitrate * (if (p.hevc) 0.75 else 1.0)).toLong()
    val secs = free * 8 / (effBitrate + 128_000L)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Pengaturan", Modifier.weight(1f), fontSize = 28.sp, fontWeight = FontWeight.Bold, color = pal.fg)
            IconButton(onClick = onHelp) { Icon(Icons.Outlined.Help, "Bantuan", tint = pal.fg) }
        }
        Text(
            "Aktifkan untuk kontrol perekaman yang cepat dan mudah.",
            Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), color = pal.mut,
        )
        Cardy {
            Row(
                Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Notifications, null, tint = pal.fg)
                Spacer(Modifier.width(14.dp))
                Text("Panel Notifikasi", Modifier.weight(1f), fontSize = 16.sp, color = pal.fg)
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(if (notifOn) pal.gray else Accent)
                        .clickable(onClick = onNotif)
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                ) {
                    Text(
                        if (notifOn) "Aktif" else "Aktifkan", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = if (notifOn) pal.mut else Color.White,
                    )
                }
            }
        }

        Text("Pulau Mengambang", Modifier.padding(start = 4.dp, top = 28.dp, bottom = 6.dp), fontSize = 15.sp, color = pal.mut)
        SetRow(Icons.Outlined.OpenWith, "Posisi", p.islandPosLabel) { onOpen("ip") }
        SetRow(Icons.Outlined.VerticalAlignTop, "Jarak dari Atas", "${p.islandTop} dp") { onOpen("it") }
        SetRow(Icons.Outlined.AspectRatio, "Ukuran", p.islandSizeLabel) { onOpen("is") }
        SetRow(Icons.Outlined.Opacity, "Transparansi Pil REC", "${p.islandAlpha}%") { onOpen("ia") }

        Text("Video", Modifier.padding(start = 4.dp, top = 28.dp, bottom = 6.dp), fontSize = 15.sp, color = pal.mut)
        SetRow(Icons.Outlined.Mic, "Sumber Audio", p.audioLabel) { onOpen("a") }
        SetRow(Icons.Outlined.Tune, "Pilih Kualitas", p.qualityLabel) { onOpen("q") }
        SetRow(Icons.Outlined.Videocam, "Format Video", p.codecLabel) { onOpen("c") }
        SetRow(Icons.Outlined.ScreenRotation, "Orientasi", p.orientLabel) { onOpen("o") }
        SetRow(Icons.Outlined.Folder, "Lokasi Penyimpanan")
        Box(
            Modifier
                .padding(start = 46.dp, bottom = 24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(pal.gray)
                .padding(16.dp),
        ) {
            Text(
                "/storage/emulated/0/Movies/RekamLayar\n" + gb(free) + " tersedia   " + hms(secs) + " bisa direkam",
                fontSize = 14.sp, lineHeight = 22.sp, color = pal.mut,
            )
        }
        Spacer(Modifier.height(LocalNavInset.current))
    }
}

@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pal.card,
        title = { Text("Bantuan", color = pal.fg) },
        text = {
            Text(
                "• Tombol + di tengah: atur posisi layar, resolusi, FPS, suara, dan format, lalu tekan Mulai Perekaman. Aplikasi akan kembali ke layar utama.\n\n" +
                    "• Pulau Mengambang: pil REC di tengah atas layar. Ketuk untuk mulai merekam; pilnya langsung hilang supaya tidak terekam. Saat merekam ia tidak terlihat dan tidak ikut terekam; ketuk bagian tengah atas layar untuk menjeda, lalu atur suara perangkat/mikrofon, Lanjut, atau Berhenti (Simpan/Buang).\n\n" +
                    "• Panel Notifikasi: tombol Mulai Rekam dan Tangkapan Layar di bilah notifikasi.\n\n" +
                    "• Video: putar, bagikan, atau hapus hasil rekaman.\n\n" +
                    "• Edit: pangkas video tanpa kehilangan kualitas atau ambil audionya ke M4A.\n\n" +
                    "• Profil: ubah nama dan lihat statistik rekamanmu.",
                color = pal.fg, fontSize = 14.sp,
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Mengerti", color = Accent) } },
    )
}
