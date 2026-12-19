package id.rekamlayar.app

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Satu halaman untuk semua pengaturan Dynamic Island: tampilan, perilaku, dan saklar utama. */
@Composable
fun IslandSettingsScreen(p: Prefs, onBack: () -> Unit, onBall: (Boolean) -> Unit, onOpen: (String) -> Unit) {
    val s = p.islandScale
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Kembali", tint = pal.fg) }
            Text("Dynamic Island", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = pal.fg)
        }

        // pratinjau: pil mengikuti posisi, jarak, ukuran, warna, dan transparansi yang dipilih
        Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(24.dp)).background(pal.fg.copy(alpha = 0.07f))) {
            Box(
                Modifier
                    .align(
                        when (p.islandPos) {
                            "left" -> Alignment.TopStart
                            "right" -> Alignment.TopEnd
                            else -> Alignment.TopCenter
                        },
                    )
                    .offset(x = (p.islandX / 4).dp)
                    .padding(top = (6 + p.islandTop / 8).dp, start = 14.dp, end = 14.dp)
                    .size(width = (100 * s).dp, height = (26 * s).dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(p.islandColorInt).copy(alpha = p.islandAlpha / 100f)),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "REC", fontSize = (11 * s).sp, fontWeight = FontWeight.Bold,
                        color = if (lumaOf(p.islandColorInt) > 0.6f) Color.Black else Color.White,
                    )
                    Box(
                        Modifier.padding(start = 5.dp).size((7 * s).dp).clip(RoundedCornerShape(50))
                            .background(Color(0xFFFFC107)),
                    )
                }
            }
        }

        Text("Gaya", Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp), fontSize = 15.sp, color = pal.mut)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StyleCard(
                title = "Simpel", sub = "Judul besar dan 4 tombol utama", selected = p.islandStyle == 0,
                modifier = Modifier.weight(1f), onClick = { p.saveIslandStyle(0) },
            ) { SimplePreview() }
            StyleCard(
                title = "Lengkap", sub = "Semua alat dan info", selected = p.islandStyle == 1,
                modifier = Modifier.weight(1f), onClick = { p.saveIslandStyle(1) },
            ) { FullPreview() }
        }

        SwitchRow("Aktifkan Dynamic Island", "Pil di layar untuk mulai, jeda, dan simpan rekaman", p.ball) { onBall(it) }

        Text("Tampilan", Modifier.padding(start = 4.dp, top = 20.dp, bottom = 6.dp), fontSize = 15.sp, color = pal.mut)
        SetRow(Icons.Outlined.OpenWith, "Posisi", p.islandPosLabel) { onOpen("ip") }
        SetRow(Icons.Outlined.VerticalAlignTop, "Jarak dari Atas", "${p.islandTop} dp") { onOpen("it") }
        SetRow(Icons.Outlined.AspectRatio, "Ukuran", p.islandSizeLabel) { onOpen("is") }
        SetRow(Icons.Outlined.Palette, "Warna", p.islandColorLabel) { onOpen("ic") }
        SetRow(Icons.Outlined.Opacity, "Transparansi Pil REC", "${p.islandAlpha}%") { onOpen("ia") }

        Text("Perilaku", Modifier.padding(start = 4.dp, top = 20.dp, bottom = 6.dp), fontSize = 15.sp, color = pal.mut)
        SwitchRow("Tampilkan Saat Merekam", "Pil ikut terlihat dan ikut terekam di video", p.islandShowRec) { p.saveIslandShowRec(it) }
        SwitchRow("Tampilkan Saat Tidak Merekam", "Ketuk pil untuk Mulai Rekam, Tangkapan Layar, dan lainnya", p.islandIdle) { p.saveIslandIdle(it) }
        SwitchRow("Animasi Gerak", "Panel tumbuh dari pil dengan gerakan membal", p.islandAnim) { p.saveIslandAnim(it) }

        SetRow(Icons.Outlined.RestartAlt, "Atur Ulang Tampilan", "") { p.resetIsland() }

        Text(
            "Pil: REC dengan titik kuning saat siap; titik merah, waktu, ikon mic dan kamera saat merekam. Ketuk pil untuk membuka menu, ketuk baris atas menu untuk menutupnya. Saat merekam, rekaman dijeda dulu supaya menu tidak ikut terekam.",
            Modifier.padding(start = 4.dp, top = 16.dp, bottom = 120.dp), fontSize = 13.sp, color = pal.mut,
        )
    }
}

@Composable
private fun SwitchRow(title: String, sub: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(horizontal = 4.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 17.sp, color = pal.fg)
            if (sub != null) Text(sub, fontSize = 13.sp, color = pal.mut)
        }
        Switch(
            checked = on, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White),
        )
    }
}

@Composable
private fun StyleCard(
    title: String, sub: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit,
    preview: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(pal.fg.copy(alpha = 0.06f))
            .border(2.dp, if (selected) Accent else Color.Transparent, shape)
            .clickable(onClick = onClick).padding(12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black)) { preview() }
        Text(title, Modifier.padding(top = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = pal.fg)
        Text(sub, fontSize = 12.sp, color = pal.mut)
    }
}

@Composable
private fun SimplePreview() {
    Column(Modifier.padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFFA000)))
            Text("  00:03", fontSize = 9.sp, color = Color(0xFFB0B0B8))
        }
        Text("Rekam Layar", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(0xFF5A1D1A, 0xFF3A3A3A, 0xFF3A3A3A, 0xFF3A3A3A).forEach {
                Box(Modifier.size(20.dp).clip(CircleShape).background(Color(it)))
            }
        }
    }
}

@Composable
private fun FullPreview() {
    Column(Modifier.padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFFA000)))
            Text("  PAUSED   00:03", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFA000))
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(6) { Box(Modifier.size(18.dp).clip(CircleShape).background(Color(0xFF3A3A3A))) }
        }
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(1.dp).background(Color(0x33FFFFFF)))
        Text("12G  1080p  60 FPS", Modifier.padding(top = 4.dp), fontSize = 8.sp, color = Color(0xFF9A9AA5))
    }
}
