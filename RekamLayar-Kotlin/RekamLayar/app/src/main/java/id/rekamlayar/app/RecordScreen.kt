package id.rekamlayar.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun RecordScreen(
    p: Prefs,
    rs: RecorderBus.State,
    onOpen: (String) -> Unit,
    onBall: (Boolean) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onShot: () -> Unit,
    onSoon: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(Accent),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(9.dp).clip(CircleShape).background(Color.White)) }
            Spacer(Modifier.width(8.dp))
            Text("Rekam Layar", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = pal.fg)
            Spacer(Modifier.weight(1f))
            StorageChip()
        }

        Cardy(Modifier.padding(bottom = 14.dp)) {
            Row(
                Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RoundIcon(Icons.Outlined.Brush, "Coret di layar") { onSoon("Coret di layar") }
                RoundIcon(Icons.Outlined.Videocam, "Kamera") { onSoon("Kamera") }
                RoundIcon(Icons.Outlined.PhotoCamera, "Tangkapan layar") { onShot() }
                Box(Modifier.width(1.dp).height(34.dp).background(pal.line))
                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(26.dp))
                        .background(pal.gray)
                        .padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Bola Mengambang", Modifier.weight(1f), fontSize = 13.5.sp, lineHeight = 16.sp, color = pal.fg)
                    MiniSwitch(p.ball, onBall)
                }
            }
        }

        Cardy {
            OptRow(Icons.Outlined.Tune, "Kualitas", p.qualityLabel) { onOpen("q") }
            Box(Modifier.padding(start = 66.dp).fillMaxWidth().height(1.dp).background(pal.line))
            OptRow(Icons.Outlined.Mic, "Rekam Audio", p.audioLabel) { onOpen("a") }
        }

        Spacer(Modifier.weight(1f))

        val bg = if (rs.recording) pal.fg else Accent
        val fg = if (rs.recording) pal.bg else Color.White
        Box(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .height(58.dp)
                .clip(CircleShape)
                .background(bg)
                .clickable { if (rs.recording) onStop() else onStart() },
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(26.dp)
                        .border(3.dp, fg, CircleShape)
                        .padding(5.dp)
                        .background(if (rs.recording) Accent else fg, CircleShape),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    if (rs.recording) "Berhenti · " + mmss(rs.seconds) else "Mulai Perekaman",
                    fontSize = 19.sp, fontWeight = FontWeight.Bold, color = fg,
                )
            }
        }
    }
}

@Composable
fun StorageChip() {
    val st = remember { storage() }
    val free = st.first
    val total = st.second
    val used = total - free
    val track = pal.mut.copy(alpha = 0.25f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(18.dp)) {
            val sw = 3.dp.toPx()
            val tl = Offset(sw / 2, sw / 2)
            val sz = Size(size.width - sw, size.height - sw)
            drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(sw))
            drawArc(Accent, -90f, 360f * used / total, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Spacer(Modifier.width(6.dp))
        Text(gb(used) + "/" + gb(total), fontSize = 13.sp, color = pal.mut)
    }
}
