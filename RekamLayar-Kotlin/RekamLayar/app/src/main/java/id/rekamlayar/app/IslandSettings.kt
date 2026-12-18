package id.rekamlayar.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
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
            "Pil simpel: REC dengan titik kuning saat siap, REC dan detik saat merekam. Ketuk pil untuk membuka semua menu. Saat merekam, rekaman dijeda dulu supaya panel tidak ikut terekam.",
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
