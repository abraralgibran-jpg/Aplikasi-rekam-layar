@file:OptIn(UnstableApi::class)

package id.rekamlayar.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Alat edit yang butuh render ulang, memakai Media3 Transformer (pola dari EditNow):
 * rasio, filter warna, teks yang ikut terbakar, gabung klip, dan musik latar.
 * Hasil selalu file sementara di cache (cache/edit), sama seperti alat lain di editor.
 */
@SuppressLint("UnsafeOptInUsageError")
object MediaEngine {
    val ratioLabels = listOf("9:16", "1:1", "16:9", "4:5")
    private val ratioSizes = listOf(1080 to 1920, 1080 to 1080, 1920 to 1080, 1080 to 1350)
    val lookLabels = listOf("Cerah", "Hangat", "Dingin", "Hidup", "Pudar", "Hitam putih")

    private fun newOut(ctx: Context): File {
        val dir = File(ctx.cacheDir, "edit").apply { mkdirs() }
        return File(dir, "m_" + System.nanoTime() + ".mp4")
    }

    /** Jalankan Transformer di thread utama (syarat Media3), batalkan kalau coroutine dibatalkan. */
    private suspend fun run(ctx: Context, build: () -> Composition, onProgress: (Int) -> Unit): Uri =
        withContext(Dispatchers.Main) {
            val out = newOut(ctx)
            try {
                suspendCancellableCoroutine<Uri> { cont ->
                    val handler = Handler(Looper.getMainLooper())
                    val holder = ProgressHolder()
                    lateinit var transformer: Transformer
                    val poller = object : Runnable {
                        override fun run() {
                            val st = runCatching { transformer.getProgress(holder) }
                                .getOrDefault(Transformer.PROGRESS_STATE_NOT_STARTED)
                            if (st == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress.coerceIn(0, 99))
                            handler.postDelayed(this, 400)
                        }
                    }
                    val listener = object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            handler.removeCallbacks(poller)
                            if (out.exists() && out.length() > 0) cont.resume(Uri.fromFile(out))
                            else cont.resumeWithException(IllegalStateException("Hasil proses kosong"))
                        }

                        override fun onError(
                            composition: Composition, exportResult: ExportResult, exportException: ExportException,
                        ) {
                            handler.removeCallbacks(poller)
                            cont.resumeWithException(IllegalStateException(exportException.message ?: "Gagal memproses"))
                        }
                    }
                    transformer = Transformer.Builder(ctx)
                        .setVideoMimeType(MimeTypes.VIDEO_H264)
                        .addListener(listener)
                        .build()
                    cont.invokeOnCancellation {
                        handler.removeCallbacks(poller)
                        handler.post { runCatching { transformer.cancel() } }
                    }
                    transformer.start(build(), out.absolutePath)
                    handler.post(poller)
                }
            } catch (e: Exception) {
                runCatching { out.delete() }
                throw e
            }
        }

    private fun item(uri: Uri, effects: List<Effect> = emptyList()): EditedMediaItem =
        EditedMediaItem.Builder(MediaItem.fromUri(uri))
            .setEffects(Effects(emptyList(), effects))
            .build()

    private fun single(vararg items: EditedMediaItem): Composition =
        Composition.Builder(listOf(EditedMediaItemSequence.Builder().addItems(items.toList()).build())).build()

    /** Ukuran video setelah putaran (lebar, tinggi), dibulatkan genap. */
    fun videoSize(ctx: Context, uri: Uri): Pair<Int, Int> {
        val mr = MediaMetadataRetriever()
        val r = runCatching {
            mr.setDataSource(ctx, uri)
            val w = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1080
            val h = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1920
            val rot = mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) h to w else w to h
        }.getOrDefault(1080 to 1920)
        runCatching { mr.release() }
        return (r.first and 1.inv()).coerceAtLeast(2) to (r.second and 1.inv()).coerceAtLeast(2)
    }

    /** Ubah rasio video (isi penuh, bagian lebih dipotong). [index] sesuai [ratioLabels]. */
    suspend fun ratio(ctx: Context, src: Uri, index: Int, onProgress: (Int) -> Unit): Uri {
        val (w, h) = ratioSizes[index.coerceIn(0, ratioSizes.lastIndex)]
        val p = Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
        return run(ctx, { single(item(src, listOf(p))) }, onProgress)
    }

    private fun look(i: Int): List<Effect> = when (i) {
        0 -> listOf(Brightness(0.08f), Contrast(0.15f))
        1 -> listOf(RgbAdjustment.Builder().setRedScale(1.10f).setBlueScale(0.88f).build())
        2 -> listOf(RgbAdjustment.Builder().setRedScale(0.90f).setBlueScale(1.12f).build())
        3 -> listOf(HslAdjustment.Builder().adjustSaturation(35f).build(), Contrast(0.10f))
        4 -> listOf(HslAdjustment.Builder().adjustSaturation(-40f).build(), Contrast(-0.10f))
        else -> listOf(RgbFilter.createGrayscaleFilter())
    }

    /** Filter warna. [index] sesuai [lookLabels]. */
    suspend fun filter(ctx: Context, src: Uri, index: Int, onProgress: (Int) -> Unit): Uri =
        run(ctx, { single(item(src, look(index))) }, onProgress)

    /**
     * Teks yang ikut terbakar di video. [posY]: 0 atas, 1 tengah, 2 bawah. [color]: warna ARGB.
     * Ukuran huruf mengikuti sisi pendek video.
     */
    suspend fun text(
        ctx: Context, src: Uri, text: String, posY: Int, color: Int, onProgress: (Int) -> Unit,
    ): Uri {
        val (w, h) = videoSize(ctx, src)
        val sizePx = (minOf(w, h) * 0.07f).toInt().coerceAtLeast(16)
        val ss = SpannableString(text)
        ss.setSpan(ForegroundColorSpan(color), 0, ss.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        ss.setSpan(AbsoluteSizeSpan(sizePx, false), 0, ss.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        ss.setSpan(StyleSpan(Typeface.BOLD), 0, ss.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val anchorY = when (posY) {
            0 -> 0.78f
            1 -> 0f
            else -> -0.78f
        }
        val settings = OverlaySettings.Builder()
            .setBackgroundFrameAnchor(0f, anchorY)
            .setOverlayFrameAnchor(0f, 0f)
            .build()
        val overlay = TextOverlay.createStaticTextOverlay(ss, settings)
        val fx = OverlayEffect(ImmutableList.of<TextureOverlay>(overlay))
        return run(ctx, { single(item(src, listOf(fx))) }, onProgress)
    }

    /**
     * Terapkan lapisan (teks, stiker, gambar) ke video: posisi bebas, ukuran, dan waktu muncul
     * mengikuti isi [layers]. Tiap lapisan digambar jadi bitmap seukuran di video akhir.
     */
    suspend fun overlays(ctx: Context, src: Uri, layers: List<Layer>, onProgress: (Int) -> Unit): Uri {
        val (w, h) = videoSize(ctx, src)
        val short = minOf(w, h)
        val list = withContext(Dispatchers.Default) {
            layers.mapNotNull { l ->
                renderLayerBitmap(l, short)?.let { b ->
                    TimedOverlay(
                        b, l.startMs * 1000L, minOf(l.endMs, Long.MAX_VALUE / 2000L) * 1000L,
                        l.cx * 2f - 1f, 1f - l.cy * 2f,
                    )
                }
            }
        }
        if (list.isEmpty()) throw IllegalStateException("Belum ada lapisan yang bisa diterapkan")
        val fx = OverlayEffect(ImmutableList.copyOf<TextureOverlay>(list))
        return run(ctx, { single(item(src, listOf(fx))) }, onProgress)
    }

    /** Sambung [second] di belakang [first]; ukuran mengikuti klip pertama. */
    suspend fun join(ctx: Context, first: Uri, second: Uri, onProgress: (Int) -> Unit): Uri {
        val (w, h) = videoSize(ctx, first)
        val p = Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
        return run(ctx, { single(item(first, listOf(p)), item(second, listOf(p))) }, onProgress)
    }

    /** Musik latar dicampur dengan suara video; musik diulang dan dipotong sepanjang video. */
    suspend fun music(ctx: Context, src: Uri, music: Uri, durMs: Long, onProgress: (Int) -> Unit): Uri =
        run(
            ctx,
            {
                val video = EditedMediaItemSequence.Builder().addItem(item(src)).build()
                val clip = MediaItem.Builder()
                    .setUri(music)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(0)
                            .setEndPositionMs(durMs.coerceAtLeast(1000L))
                            .build(),
                    )
                    .build()
                val audio = EditedMediaItemSequence.Builder()
                    .addItem(EditedMediaItem.Builder(clip).setRemoveVideo(true).build())
                    .setIsLooping(true)
                    .build()
                Composition.Builder(listOf(video, audio)).build()
            },
            onProgress,
        )
}

/** Lapisan bitmap yang hanya terlihat antara [startUs] dan [endUs]; di luar itu dibuat transparan penuh. */
private class TimedOverlay(
    private val bmp: Bitmap, private val startUs: Long, private val endUs: Long, ax: Float, ay: Float,
) : BitmapOverlay() {
    private val on = OverlaySettings.Builder()
        .setBackgroundFrameAnchor(ax, ay)
        .setOverlayFrameAnchor(0f, 0f)
        .build()
    private val off = OverlaySettings.Builder()
        .setBackgroundFrameAnchor(ax, ay)
        .setOverlayFrameAnchor(0f, 0f)
        .setAlphaScale(0f)
        .build()

    override fun getBitmap(presentationTimeUs: Long): Bitmap = bmp

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
        if (presentationTimeUs in startUs..endUs) on else off
}
