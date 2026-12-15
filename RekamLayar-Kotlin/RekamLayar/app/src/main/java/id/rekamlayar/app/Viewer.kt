package id.rekamlayar.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Penampil gambar layar penuh di dalam aplikasi.
 * Cubit dua jari untuk zoom, geser untuk menggeser, ketuk dua kali untuk zoom cepat,
 * ketuk sekali untuk menampilkan/menyembunyikan bilah atas. Tombol Back atau X menutup.
 */
@Composable
fun ImageViewerScreen(m: Item, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val bmp by produceState<Bitmap?>(null, m.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, m.uri)) { dec, info, _ ->
                    // batasi sisi terpanjang ~4096 px supaya hemat memori; tetap tajam di layar HP
                    val big = max(info.size.width, info.size.height)
                    if (big > 4096) dec.setTargetSampleSize(big / 4096 + 1)
                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.onFailure { failed = true }.getOrNull()
        }
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var showBar by remember { mutableStateOf(true) }

    fun clamp(o: Offset, s: Float): Offset {
        val mx = box.width * (s - 1f) / 2f
        val my = box.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    BackHandler(onBack = onClose)

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onSizeChanged { box = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showBar = !showBar },
                    onDoubleTap = {
                        if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                    },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val s = (scale * zoom).coerceIn(1f, 6f)
                    scale = s
                    offset = if (s <= 1f) Offset.Zero else clamp(offset + pan, s)
                }
            },
    ) {
        val b = bmp
        if (b != null) {
            Image(
                b.asImageBitmap(), m.name,
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale
                    translationX = offset.x; translationY = offset.y
                },
                contentScale = ContentScale.Fit,
            )
        } else if (failed) {
            Text(
                "Gambar tidak bisa dibuka", Modifier.align(Alignment.Center).padding(24.dp),
                color = Color.White,
            )
        }
        if (showBar) {
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0x99000000))
                    .statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Tutup", tint = Color.White) }
                Text(
                    m.name.substringBeforeLast('.'), Modifier.weight(1f),
                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                )
                IconButton(onClick = { shareItem(ctx, m) }) {
                    Icon(Icons.Filled.Share, "Bagikan", tint = Color.White)
                }
            }
        }
    }
}
