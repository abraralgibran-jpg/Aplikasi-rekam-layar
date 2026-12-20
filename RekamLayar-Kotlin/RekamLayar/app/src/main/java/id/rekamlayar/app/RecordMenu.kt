package id.rekamlayar.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SUARA_PENDEK = mapOf(
    "device" to "Perangkat", "mic" to "Mikrofon", "both" to "Mik + Perangkat", "none" to "Tanpa suara",
)

@Composable
private fun Seksi(judul: String, info: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(judul, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = pal.fg)
        Text(info, fontSize = 13.sp, color = pal.mut)
    }
    content()
}

@Composable
private fun Pilihan(label: String, aktif: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    Text(
        label,
        Modifier
            .pressScale(src, 0.93f)
            .clip(CircleShape)
            .background(if (aktif) Accent else pal.fg.copy(alpha = 0.07f))
            .border(1.dp, if (aktif) Color.White.copy(alpha = 0.35f) else pal.fg.copy(alpha = 0.08f), CircleShape)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        fontSize = 14.sp,
        fontWeight = if (aktif) FontWeight.SemiBold else FontWeight.Normal,
        color = if (aktif) Color.White else pal.fg,
    )
}

@Composable
private fun BarisPilihan(content: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        content()
    }
}

@Composable
private fun TombolBulat(icon: ImageVector, desc: String, aktif: Boolean = false, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(44.dp)
            .pressScale(src, 0.88f)
            .clip(CircleShape)
            .background(if (aktif) Accent else pal.fg.copy(alpha = 0.07f))
            .border(1.dp, pal.fg.copy(alpha = 0.08f), CircleShape)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, Modifier.size(22.dp), tint = if (aktif) Color.White else pal.fg) }
}

/**
 * Menu yang muncul dari tombol (+): posisi layar, resolusi, FPS, suara, format, lalu mulai/berhenti merekam.
 * Semua pilihan langsung tersimpan.
 */
@Composable
fun RecordMenu(
    p: Prefs,
    rs: RecorderBus.State,
    onCustom: () -> Unit,
    onBall: (Boolean) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onShot: () -> Unit,
    onSoon: (String) -> Unit,
    onCam: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.72f).dp
    val cfg = p.cfg(ctx)
    val preset = PRESETS.firstOrNull { it.key == p.quality }
    GlassSurface(modifier.padding(horizontal = 18.dp).fillMaxWidth(), RoundedCornerShape(30.dp), 28.dp) {
        Column(Modifier.heightIn(max = maxH).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Rekam", Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = pal.fg)
                StorageChip()
            }

            OutlinedTextField(
                value = p.nextName, onValueChange = { p.saveNextName(it) }, singleLine = true,
                placeholder = { Text("Nama rekaman (opsional)", color = pal.mut) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = pal.fg, unfocusedTextColor = pal.fg, focusedBorderColor = Accent,
                    unfocusedBorderColor = pal.mut.copy(alpha = 0.5f), cursorColor = Accent,
                ),
            )

            Seksi("Posisi layar", p.orientLabel) {
                BarisPilihan { ORIENT_OPTS.forEach { o -> Pilihan(o.second, p.orient == o.first) { p.saveOrient(o.first) } } }
            }
            Seksi("Resolusi", preset?.spec ?: ("${p.cRes}P ${p.cFps}FPS")) {
                BarisPilihan {
                    PRESETS.forEach { q -> Pilihan(q.label, p.quality == q.key) { p.saveQuality(q.key) } }
                    Pilihan("Kustom", preset == null) { onCustom() }
                }
            }
            Seksi("FPS", cfg.fps.toString() + " FPS") {
                BarisPilihan { FPS_OPTS.forEach { f -> Pilihan(f.second, p.fpsOv == f.first) { p.saveFps(f.first) } } }
            }
            Seksi("Suara", SUARA_PENDEK[p.audio] ?: p.audioLabel) {
                BarisPilihan {
                    AUDIO_OPTS.forEach { a -> Pilihan(SUARA_PENDEK[a.first] ?: a.second, p.audio == a.first) { p.saveAudio(a.first) } }
                }
            }
            Seksi("Format video", p.codecLabel) {
                BarisPilihan { CODEC_OPTS.forEach { c -> Pilihan(if (c.first) "HEVC (hemat)" else "H.264", p.hevc == c.first) { p.saveHevc(c.first) } } }
            }

            Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                TombolBulat(Icons.Outlined.Brush, "Coret di layar") { onSoon("Coret di layar") }
                Spacer(Modifier.width(8.dp))
                TombolBulat(Icons.Outlined.Videocam, "Kamera", aktif = p.cam) { onCam() }
                Spacer(Modifier.width(8.dp))
                TombolBulat(Icons.Outlined.PhotoCamera, "Tangkapan layar") { onShot() }
                Spacer(Modifier.weight(1f))
                Text("Pulau Mengambang", fontSize = 13.5.sp, color = pal.fg)
                Spacer(Modifier.width(8.dp))
                MiniSwitch(p.ball, onBall)
            }

            val bg = if (rs.recording) pal.fg else Accent
            val fg = if (rs.recording) pal.bg else Color.White
            val src = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth()
                    .height(56.dp)
                    .pressScale(src, 0.97f)
                    .clip(CircleShape)
                    .background(bg)
                    .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape)
                    .clickable(interactionSource = src, indication = null) { if (rs.recording) onStop() else onStart() },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(24.dp)
                            .border(3.dp, fg, CircleShape)
                            .padding(5.dp)
                            .background(if (rs.recording) Accent else fg, CircleShape),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (rs.recording) "Berhenti · " + mmss(rs.seconds) else "Mulai Perekaman",
                        fontSize = 18.sp, fontWeight = FontWeight.Bold, color = fg,
                    )
                }
            }
        }
    }
}
