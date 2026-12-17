package id.rekamlayar.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Sheet dari bawah: "q" kualitas, "a" sumber audio, "c" format video, "o" orientasi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickSheet(kind: String, p: Prefs, onClose: () -> Unit, onCustom: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = pal.sheet) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp)) {
            when (kind) {
                "q" -> {
                    Text("Pilih Kualitas", Modifier.padding(bottom = 8.dp), fontSize = 15.sp, color = pal.fg)
                    PRESETS.forEach { pr ->
                        OptLine(pr.label, pr.spec, pr.note, p.quality == pr.key) { p.saveQuality(pr.key); onClose() }
                    }
                    OptLine("Mode Kustom", null, null, p.quality == "custom", onTune = onCustom) {
                        p.saveQuality("custom"); onClose()
                    }
                    Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(1.dp).background(pal.line))
                    Text(
                        "Tips: Pilihan berkualitas lebih tinggi akan menghasilkan ukuran file yang lebih besar.",
                        Modifier.padding(top = 14.dp), fontSize = 14.sp, color = pal.mut,
                    )
                }
                "a" -> {
                    Text("Sumber Audio", Modifier.padding(bottom = 8.dp), fontSize = 15.sp, color = pal.fg)
                    AUDIO_OPTS.forEach { o ->
                        OptLine(o.second, null, null, p.audio == o.first) { p.saveAudio(o.first); onClose() }
                    }
                    Text(
                        "Audio Perangkat butuh Android 10+. Pemutar tertentu (mis. aplikasi yang memblokir perekaman) bisa menghasilkan video tanpa suara.",
                        Modifier.padding(top = 10.dp), fontSize = 13.sp, color = pal.mut,
                    )
                }
                "c" -> {
                    Text("Format Video", Modifier.padding(bottom = 8.dp), fontSize = 15.sp, color = pal.fg)
                    CODEC_OPTS.forEach { o ->
                        OptLine(
                            o.second, null,
                            if (o.first) "Ukuran file ±40% lebih kecil dengan ketajaman sama. Dipakai otomatis hanya kalau HP punya encoder HEVC hardware." else null,
                            p.hevc == o.first,
                        ) { p.saveHevc(o.first); onClose() }
                    }
                    Text(
                        "HEVC diputar di semua HP Android 10+. Kalau videonya mau dibuka di PC lama atau aplikasi yang tidak mengenal HEVC, pilih H.264.",
                        Modifier.padding(top = 10.dp), fontSize = 13.sp, color = pal.mut,
                    )
                }
                "ic" -> {
                    val cc = p.islandColorCustom
                    var r by remember { mutableFloatStateOf(((cc shr 16) and 255).toFloat()) }
                    var g by remember { mutableFloatStateOf(((cc shr 8) and 255).toFloat()) }
                    var bl by remember { mutableFloatStateOf((cc and 255).toFloat()) }
                    val argb = (0xFF shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or bl.toInt()
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("Warna Pulau", Modifier.padding(bottom = 8.dp), fontSize = 15.sp, color = pal.fg)
                        ISLAND_COLOR.forEach { c ->
                            Row(
                                Modifier.fillMaxWidth().clickable { p.saveIslandColor(c.first); onClose() }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(30.dp).clip(CircleShape).background(Color(c.third)))
                                Spacer(Modifier.width(14.dp))
                                Text(c.second, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = pal.fg)
                                Box(Modifier.size(22.dp).clip(CircleShape).background(if (p.islandColor == c.first) Accent else pal.line))
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().clickable { p.saveIslandColorCustom(argb); onClose() }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(30.dp).clip(CircleShape).background(Color(argb)))
                            Spacer(Modifier.width(14.dp))
                            Text("Kustom", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = pal.fg)
                            Box(Modifier.size(22.dp).clip(CircleShape).background(if (p.islandColor == "custom") Accent else pal.line))
                        }
                        Text("Merah ${r.toInt()}", Modifier.padding(top = 4.dp), fontSize = 13.sp, color = pal.mut)
                        Slider(value = r, onValueChange = { r = it }, onValueChangeFinished = { p.saveIslandColorCustom(argb) }, valueRange = 0f..255f, colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),)
                        Text("Hijau ${g.toInt()}", fontSize = 13.sp, color = pal.mut)
                        Slider(value = g, onValueChange = { g = it }, onValueChangeFinished = { p.saveIslandColorCustom(argb) }, valueRange = 0f..255f, colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),)
                        Text("Biru ${bl.toInt()}", fontSize = 13.sp, color = pal.mut)
                        Slider(value = bl, onValueChange = { bl = it }, onValueChangeFinished = { p.saveIslandColorCustom(argb) }, valueRange = 0f..255f, colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),)
                        Text(
                            "Berlaku untuk pil dan panel. Teks otomatis hitam di warna terang dan putih di warna gelap.",
                            Modifier.padding(top = 6.dp), fontSize = 13.sp, color = pal.mut,
                        )
                    }
                }
                "ip" -> {
                    var x by remember { mutableFloatStateOf(p.islandX.toFloat()) }
                    Text("Posisi Pulau", Modifier.padding(bottom = 8.dp), fontSize = 15.sp, color = pal.fg)
                    ISLAND_POS.forEach { o -> OptLine(o.second, null, null, p.islandPos == o.first) { p.saveIslandPos(o.first); onClose() } }
                    Text("Geser Horizontal: ${x.toInt()} dp", Modifier.padding(top = 14.dp), fontSize = 15.sp, color = pal.fg)
                    Slider(value = x, onValueChange = { x = it }, onValueChangeFinished = { p.saveIslandX(x.toInt()) }, valueRange = -200f..200f, colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),)
                    Text(
                        "Kustom: geser pil ke kiri atau kanan dari sisi yang dipilih. Ketinggian diatur lewat Jarak dari Atas.",
                        Modifier.padding(top = 6.dp), fontSize = 13.sp, color = pal.mut,
                    )
                }
                "is" -> {
                    var c by remember { mutableFloatStateOf(p.islandScaleCustom.toFloat()) }
                    Text("Ukuran Pulau", Modifier.padding(bottom = 8.dp), fontSize = 15.sp, color = pal.fg)
                    ISLAND_SIZE.forEach { o -> OptLine(o.second, null, null, p.islandSize == o.first) { p.saveIslandSize(o.first); onClose() } }
                    Text("Kustom: ${c.toInt()}%", Modifier.padding(top = 14.dp), fontSize = 15.sp, color = if (p.islandSize == "custom") Accent else pal.fg)
                    Slider(value = c, onValueChange = { c = it }, onValueChangeFinished = { p.saveIslandScaleCustom(c.toInt()) }, valueRange = 60f..160f, colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),)
                    Text(
                        "Berlaku untuk pil dan panel. Geser slider untuk memakai ukuran sendiri.",
                        Modifier.padding(top = 6.dp), fontSize = 13.sp, color = pal.mut,
                    )
                }
                "ia" -> {
                    Text("Transparansi Pil REC", Modifier.padding(bottom = 8.dp), fontSize = 15.sp, color = pal.fg)
                    ISLAND_ALPHA.forEach { a -> OptLine("$a%", null, null, p.islandAlpha == a) { p.saveIslandAlpha(a); onClose() } }
                    Text(
                        "Hanya untuk pil REC saat tidak merekam. Saat merekam, pulau selalu tidak terlihat.",
                        Modifier.padding(top = 10.dp), fontSize = 13.sp, color = pal.mut,
                    )
                }
                "it" -> {
                    var v by remember { mutableFloatStateOf(p.islandTop.toFloat()) }
                    Text("Jarak dari Atas: ${v.toInt()} dp", Modifier.padding(bottom = 8.dp), fontSize = 15.sp, color = pal.fg)
                    Slider(
                        value = v, onValueChange = { v = it }, onValueChangeFinished = { p.saveIslandTop(v.toInt()) },
                        valueRange = 0f..400f,
                        colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),
                    )
                    Text(
                        "Turunkan pulau kalau menutupi kamera depan atau bilah status. Pil REC memasang ulang setelah slider dilepas.",
                        Modifier.padding(top = 10.dp), fontSize = 13.sp, color = pal.mut,
                    )
                }
                else -> {
                    Text("Orientasi", Modifier.padding(bottom = 8.dp), fontSize = 15.sp, color = pal.fg)
                    ORIENT_OPTS.forEach { o ->
                        OptLine(o.second, null, null, p.orient == o.first) { p.saveOrient(o.first); onClose() }
                    }
                    Text(
                        "Pilih Potret atau Lanskap sesuai posisi layar saat merekam. Kalau tidak sesuai, video punya bar hitam di sisinya. Adaptif mengikuti posisi layar saat rekaman dimulai.",
                        Modifier.padding(top = 10.dp), fontSize = 13.sp, color = pal.mut,
                    )
                }
            }
        }
    }
}

@Composable
fun OptLine(
    title: String, spec: String?, note: String?, selected: Boolean,
    onTune: (() -> Unit)? = null, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = pal.fg)
                if (spec != null) {
                    Spacer(Modifier.width(6.dp))
                    Text("($spec)", fontSize = 13.5.sp, color = pal.fg)
                }
            }
            if (note != null) Text(note, Modifier.padding(top = 6.dp), fontSize = 14.sp, color = pal.mut)
        }
        if (onTune != null) {
            IconButton(onClick = onTune) { Icon(Icons.Outlined.Tune, "Atur kustom", tint = pal.fg) }
            Box(Modifier.width(1.dp).height(28.dp).background(pal.line))
            Spacer(Modifier.width(12.dp))
        }
        RadioDot(selected)
    }
}

@Composable
fun CustomDialog(p: Prefs, onDismiss: () -> Unit) {
    var res by remember { mutableIntStateOf(p.cRes) }
    var fps by remember { mutableIntStateOf(p.cFps) }
    var mb by remember { mutableFloatStateOf(p.cMbps.toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = pal.card,
        title = { Text("Mode Kustom", color = pal.fg) },
        text = {
            Column {
                Text("Resolusi (sisi pendek)", Modifier.padding(bottom = 6.dp), fontSize = 14.sp, color = pal.mut)
                Chips(listOf(360, 480, 720, 1080, 1440), res, { "${it}P" }) { res = it }
                Text("Frame rate", Modifier.padding(bottom = 6.dp), fontSize = 14.sp, color = pal.mut)
                Chips(listOf(20, 24, 30, 60), fps, { "$it FPS" }) { fps = it }
                Text("Bitrate: ${mb.toInt()} Mbps", fontSize = 14.sp, color = pal.mut)
                Slider(
                    value = mb, onValueChange = { mb = it }, valueRange = 1f..30f,
                    colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { p.setCustom(res, fps, mb.toInt()); p.saveQuality("custom"); onDismiss() }) {
                Text("Simpan", color = Accent)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = pal.mut) } },
    )
}

@Composable
fun <T> Chips(opts: List<T>, sel: T, label: (T) -> String, onPick: (T) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        opts.forEach { o ->
            val on = o == sel
            Text(
                label(o),
                Modifier.clip(CircleShape).background(if (on) Accent else pal.gray)
                    .clickable { onPick(o) }.padding(horizontal = 14.dp, vertical = 8.dp),
                fontSize = 14.sp, color = if (on) Color.White else pal.fg,
            )
        }
    }
}
