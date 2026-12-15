package id.rekamlayar.app

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

/**
 * Pemutar video layar penuh di dalam aplikasi (VideoView bawaan Android, tanpa library tambahan).
 * Ketuk layar untuk menampilkan/menyembunyikan kontrol. Tombol Back atau X menutup pemutar.
 */
@Composable
fun PlayerScreen(m: Item, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    var failed by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var pos by remember { mutableIntStateOf(0) }
    var dur by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var showBar by remember { mutableStateOf(true) }

    val v = remember(m.uri) {
        VideoView(ctx).apply {
            setVideoURI(m.uri)
            setOnPreparedListener { it.start() }
            setOnErrorListener { _, _, _ -> failed = true; true }
        }
    }

    BackHandler(onBack = onClose)

    // layar penuh: sembunyikan status bar dan tombol navigasi selama memutar
    DisposableEffect(v) {
        val win = (view.context as? Activity)?.window
        val ctl = win?.let { WindowCompat.getInsetsController(it, view) }
        ctl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctl?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            v.stopPlayback()
            ctl?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // perbarui posisi tiap 250 ms
    LaunchedEffect(v) {
        while (true) {
            if (!dragging) pos = v.currentPosition
            dur = v.duration.coerceAtLeast(0)
            playing = v.isPlaying
            delay(250)
        }
    }
    // kontrol hilang sendiri setelah 3 detik saat video berjalan
    LaunchedEffect(showBar, playing, dragging) {
        if (showBar && playing && !dragging) {
            delay(3000)
            showBar = false
        }
    }

    fun toggle() {
        if (v.isPlaying) {
            v.pause()
            playing = false
        } else {
            v.start()
            playing = true
            showBar = true
        }
    }

    val scrim = Color(0x99000000)
    val range = maxOf(dur, 1)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { c ->
                FrameLayout(c).apply {
                    addView(
                        v,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            Gravity.CENTER,
                        ),
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        // lapisan transparan penangkap ketukan (VideoView tidak meneruskan ketukan ke Compose)
        Box(
            Modifier.fillMaxSize().clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { showBar = !showBar },
        )
        if (failed) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Video tidak bisa diputar di dalam aplikasi", color = Color.White)
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier.clip(CircleShape).background(Accent)
                        .clickable { openItem(ctx, m) }
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                ) { Text("Buka dengan aplikasi lain", color = Color.White, fontWeight = FontWeight.SemiBold) }
            }
        }
        if (showBar) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth().background(scrim)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Tutup", tint = Color.White) }
                    Text(
                        m.name.substringBeforeLast('.'),
                        color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                Box(
                    Modifier.align(Alignment.Center).size(72.dp).clip(CircleShape)
                        .background(scrim).clickable { toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (playing) "Jeda" else "Putar",
                        Modifier.size(40.dp), tint = Color.White,
                    )
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(scrim)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Slider(
                        value = pos.coerceIn(0, range).toFloat(),
                        onValueChange = { dragging = true; pos = it.toInt() },
                        onValueChangeFinished = { v.seekTo(pos); dragging = false },
                        valueRange = 0f..range.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Accent, activeTrackColor = Accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                        ),
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(mmss(pos / 1000), color = Color.White, fontSize = 13.sp)
                        Spacer(Modifier.weight(1f))
                        Text(mmss(dur / 1000), color = Color.White, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
