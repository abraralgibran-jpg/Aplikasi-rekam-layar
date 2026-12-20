package id.rekamlayar.app

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

enum class Kind(val uri: Uri, val dir: String, val ext: String, val mime: String) {
    VIDEO(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Movies/RekamLayar", "mp4", "video/mp4"),
    IMAGE(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Pictures/RekamLayar", "png", "image/png"),
    AUDIO(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "Music/RekamLayar", "m4a", "audio/mp4"),
}

data class Item(
    val kind: Kind, val uri: Uri, val name: String,
    val durMs: Long, val size: Long, val w: Int, val h: Int, val sec: Long,
)

/** Semua file disimpan lewat MediaStore (tanpa izin penyimpanan, Android 10+). */
object MediaRepo {
    private const val REL = MediaStore.MediaColumns.RELATIVE_PATH

    fun list(ctx: Context, k: Kind): List<Item> {
        val cols = mutableListOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED,
        )
        if (k != Kind.AUDIO) { cols += MediaStore.MediaColumns.WIDTH; cols += MediaStore.MediaColumns.HEIGHT }
        if (k != Kind.IMAGE) cols += MediaStore.MediaColumns.DURATION
        val out = ArrayList<Item>()
        ctx.contentResolver.query(
            k.uri, cols.toTypedArray(), "$REL LIKE ?", arrayOf(k.dir + "%"),
            "${MediaStore.MediaColumns.DATE_ADDED} DESC, ${MediaStore.MediaColumns._ID} DESC",
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val iDate = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val iW = c.getColumnIndex(MediaStore.MediaColumns.WIDTH)
            val iH = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
            val iDur = c.getColumnIndex(MediaStore.MediaColumns.DURATION)
            while (c.moveToNext()) {
                out += Item(
                    k, ContentUris.withAppendedId(k.uri, c.getLong(iId)), c.getString(iName) ?: "?",
                    if (iDur >= 0) c.getLong(iDur) else 0L, c.getLong(iSize),
                    if (iW >= 0) c.getInt(iW) else 0, if (iH >= 0) c.getInt(iH) else 0, c.getLong(iDate),
                )
            }
        }
        return out
    }

    /** Bersihkan nama dari karakter yang tidak boleh dipakai di nama file. */
    fun cleanName(s: String?): String =
        (s ?: "").replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), " ").replace(Regex(" +"), " ").trim().trim('.').take(60)

    /** Nama file unik untuk [base] di folder aplikasi: "nama.mp4", lalu "nama (2).mp4", dst. */
    private fun uniqueName(ctx: Context, k: Kind, base: String): String {
        val taken = HashSet<String>()
        ctx.contentResolver.query(
            k.uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            "$REL LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf(k.dir + "%", "$base%"), null,
        )?.use { c -> while (c.moveToNext()) taken += c.getString(0) ?: "" }
        var n = 1
        var cand = base + "." + k.ext
        while (cand in taken) {
            n++
            cand = base + " (" + n + ")." + k.ext
        }
        return cand
    }

    /** Ganti nama file (tanpa ekstensi). Mengembalikan nama baru, atau null kalau gagal. */
    fun rename(ctx: Context, k: Kind, uri: Uri, newBase: String): String? {
        val base = cleanName(newBase)
        if (base.isEmpty()) return null
        val name = uniqueName(ctx, k, base)
        val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }
        return runCatching { if (ctx.contentResolver.update(uri, v, null, null) > 0) name else null }.getOrNull()
    }

    /**
     * Buat entri baru, status pending sampai selesai. Tanpa [custom]: 20261107_02 (tanggal + nomor urut).
     * Dengan [custom]: memakai nama itu ("nama (2)" kalau sudah ada).
     */
    fun create(ctx: Context, k: Kind, custom: String? = null): Uri? {
        val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        var n = 1
        val base = cleanName(custom)
        if (base.isEmpty()) {
            ctx.contentResolver.query(
                k.uri, arrayOf(MediaStore.MediaColumns._ID),
                "$REL LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
                arrayOf(k.dir + "%", "$day%"), null,
            )?.use { n = it.count + 1 }
        }
        val name = if (base.isNotEmpty()) uniqueName(ctx, k, base) else day + "_" + "%02d".format(n) + "." + k.ext
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, k.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, k.dir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return ctx.contentResolver.insert(k.uri, v)
    }

    fun publish(ctx: Context, uri: Uri) {
        val v = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        ctx.contentResolver.update(uri, v, null, null)
    }

    fun delete(ctx: Context, uri: Uri): Boolean = ctx.contentResolver.delete(uri, null, null) > 0
}

/**
 * Semua alat edit bekerja di dalam aplikasi, memakai API bawaan Android (tanpa pihak ketiga).
 * Pangkas, ambil audio, hapus suara, dan putar tidak encode ulang (cepat, kualitas tetap).
 * Kecepatan mengubah penanda waktu frame (hasil tanpa suara). Ambil gambar menyimpan satu frame ke PNG.
 */
object VideoTools {
    fun trim(ctx: Context, src: Uri, startMs: Long, endMs: Long, temp: Boolean = false): Uri =
        make(ctx, Kind.VIDEO, temp) { out -> remux(ctx, src, out, startMs, endMs, video = true) }

    fun extractAudio(ctx: Context, src: Uri): Uri =
        make(ctx, Kind.AUDIO) { out -> remux(ctx, src, out, 0L, Long.MAX_VALUE, video = false) }

    fun mute(ctx: Context, src: Uri, temp: Boolean = false): Uri =
        make(ctx, Kind.VIDEO, temp) { out -> remux(ctx, src, out, 0L, Long.MAX_VALUE, video = true, audio = false) }

    fun rotate(ctx: Context, src: Uri, deg: Int, temp: Boolean = false): Uri =
        make(ctx, Kind.VIDEO, temp) { out -> remux(ctx, src, out, 0L, Long.MAX_VALUE, video = true, rotateBy = deg) }

    fun speed(ctx: Context, src: Uri, factor: Double, temp: Boolean = false): Uri =
        make(ctx, Kind.VIDEO, temp) { out ->
            remux(ctx, src, out, 0L, Long.MAX_VALUE, video = true, audio = false, speed = factor)
        }

    fun frame(ctx: Context, src: Uri, ms: Long): Uri {
        val mr = MediaMetadataRetriever()
        try {
            mr.setDataSource(ctx, src)
            val bmp = mr.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: throw IllegalStateException("Gagal mengambil gambar dari video")
            return make(ctx, Kind.IMAGE) { out ->
                val ok = ctx.contentResolver.openOutputStream(out)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    ?: throw IllegalStateException("Gagal menyimpan gambar")
                if (!ok) throw IllegalStateException("Gagal menyimpan gambar")
            }
        } finally {
            runCatching { mr.release() }
        }
    }

    /** Arah putar (derajat) dan durasi (mikrodetik) sebuah video; dipakai alat edit lain. */
    fun rotationOf(ctx: Context, src: Uri): Int {
        val mr = MediaMetadataRetriever()
        val r = runCatching {
            mr.setDataSource(ctx, src)
            mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        }.getOrDefault(0)
        runCatching { mr.release() }
        return r
    }

    fun durationUs(ctx: Context, src: Uri): Long {
        val mr = MediaMetadataRetriever()
        val r = runCatching {
            mr.setDataSource(ctx, src)
            (mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
        }.getOrDefault(0L)
        runCatching { mr.release() }
        return r
    }

    /** Salin hasil edit sementara ([tmp]) ke Koleksi sebagai video baru. */
    fun saveCopy(ctx: Context, tmp: Uri, name: String? = null): Uri = make(ctx, Kind.VIDEO, name = name) { out ->
        val input = ctx.contentResolver.openInputStream(tmp)
            ?: throw IllegalStateException("Gagal membaca hasil edit")
        input.use { i ->
            ctx.contentResolver.openOutputStream(out)?.use { o -> i.copyTo(o) }
                ?: throw IllegalStateException("Gagal menyimpan")
        }
    }

    /**
     * Buat file keluaran baru lalu isi lewat [body]; kalau gagal file dibuang.
     * [temp] = true: file sementara di cache (untuk editor, baru masuk Koleksi saat Simpan).
     */
    fun make(ctx: Context, k: Kind, temp: Boolean = false, name: String? = null, body: (Uri) -> Unit): Uri {
        if (temp) {
            val dir = File(ctx.cacheDir, "edit").apply { mkdirs() }
            val f = File(dir, "e_" + System.nanoTime() + ".mp4")
            f.createNewFile()
            val u = Uri.fromFile(f)
            try {
                body(u)
            } catch (e: Exception) {
                runCatching { f.delete() }
                throw e
            }
            return u
        }
        val out = MediaRepo.create(ctx, k, name) ?: throw IllegalStateException("Gagal membuat file")
        try {
            body(out)
        } catch (e: Exception) {
            runCatching { MediaRepo.delete(ctx, out) }
            throw e
        }
        MediaRepo.publish(ctx, out)
        return out
    }

    private fun remux(
        ctx: Context, src: Uri, out: Uri, startMs: Long, endMs: Long, video: Boolean,
        audio: Boolean = true, rotateBy: Int = 0, speed: Double = 1.0,
    ) {
        val ex = MediaExtractor()
        val pfd = ctx.contentResolver.openFileDescriptor(out, "rw")
            ?: throw IllegalStateException("Gagal membuka file")
        val mux = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            ex.setDataSource(ctx, src, null)
            val map = HashMap<Int, Int>()
            var hasAudio = false
            var hasVideo = false
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                val isAudio = mime.startsWith("audio/")
                val isVideo = mime.startsWith("video/")
                if (isAudio && audio) hasAudio = true
                if (isVideo && video) hasVideo = true
                if ((isAudio && audio) || (isVideo && video)) {
                    ex.selectTrack(i)
                    map[i] = mux.addTrack(f)
                }
            }
            if (!video && !hasAudio) throw IllegalStateException("Video ini tidak punya suara")
            if (video && !hasVideo) throw IllegalStateException("Video tidak bisa diproses")
            if (video) {
                // pertahankan arah putar video asli, lalu tambah putaran yang diminta
                val mr = MediaMetadataRetriever()
                val cur = runCatching {
                    mr.setDataSource(ctx, src)
                    mr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                }.getOrDefault(0)
                runCatching { mr.release() }
                mux.setOrientationHint(((cur + rotateBy) % 360 + 360) % 360)
            }
            mux.start(); started = true
            if (startMs > 0) ex.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val endUs = if (endMs >= Long.MAX_VALUE / 2000) Long.MAX_VALUE else endMs * 1000
            val buf = ByteBuffer.allocate(4 shl 20)
            val info = MediaCodec.BufferInfo()
            var base = -1L
            while (true) {
                val n = ex.readSampleData(buf, 0)
                if (n < 0) break
                val t = ex.sampleTime
                if (t > endUs) break
                if (base < 0) base = t
                val ts = max(0L, ((t - base) / speed).toLong())
                info.set(0, n, ts, ex.sampleFlags)
                val track = map[ex.sampleTrackIndex] ?: break
                mux.writeSampleData(track, buf, info)
                ex.advance()
            }
        } finally {
            runCatching { if (started) mux.stop() }
            runCatching { mux.release() }
            runCatching { ex.release() }
            runCatching { pfd.close() }
        }
    }
}
