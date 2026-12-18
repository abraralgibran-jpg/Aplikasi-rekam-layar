package id.rekamlayar.app

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer

/**
 * Tambah audio ke video, semuanya di dalam aplikasi (API bawaan Android).
 * Suara asli video diganti. File AAC/M4A langsung disalin; format lain (MP3, WAV, OGG, dll)
 * diubah dulu ke AAC. Audio dipotong sesuai panjang video.
 */
object AudioTools {
    fun addAudio(ctx: Context, video: Uri, audio: Uri, temp: Boolean = false): Uri =
        VideoTools.make(ctx, Kind.VIDEO, temp) { out ->
            val tmp = File(ctx.cacheDir, "audio_" + System.nanoTime() + ".m4a")
            try {
                val dur = VideoTools.durationUs(ctx, video).let { if (it <= 0L) Long.MAX_VALUE else it }
                val source = if (isAac(ctx, audio)) audio else {
                    transcodeToAac(ctx, audio, dur, tmp)
                    Uri.fromFile(tmp)
                }
                muxVideoAudio(ctx, video, source, out, dur)
            } finally {
                runCatching { tmp.delete() }
            }
        }

    private fun isAac(ctx: Context, src: Uri): Boolean {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, src, null)
            for (i in 0 until ex.trackCount) {
                val m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("audio/")) return m == MediaFormat.MIMETYPE_AUDIO_AAC
            }
            throw IllegalStateException("File ini tidak berisi audio")
        } finally {
            runCatching { ex.release() }
        }
    }

    private fun muxVideoAudio(ctx: Context, video: Uri, audio: Uri, out: Uri, durUs: Long) {
        val vx = MediaExtractor()
        val ax = MediaExtractor()
        val pfd = ctx.contentResolver.openFileDescriptor(out, "rw")
            ?: throw IllegalStateException("Gagal membuka file")
        val mux = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            vx.setDataSource(ctx, video, null)
            ax.setDataSource(ctx, audio, null)
            var vIdx = -1
            var aIdx = -1
            for (i in 0 until vx.trackCount) {
                val m = vx.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("video/")) { vIdx = i; break }
            }
            for (i in 0 until ax.trackCount) {
                val m = ax.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("audio/")) { aIdx = i; break }
            }
            if (vIdx < 0) throw IllegalStateException("Video tidak bisa diproses")
            if (aIdx < 0) throw IllegalStateException("File ini tidak berisi audio")
            vx.selectTrack(vIdx)
            ax.selectTrack(aIdx)
            val vOut = mux.addTrack(vx.getTrackFormat(vIdx))
            val aOut = mux.addTrack(ax.getTrackFormat(aIdx))
            mux.setOrientationHint(VideoTools.rotationOf(ctx, video))
            mux.start()
            started = true
            copySamples(vx, vOut, mux, Long.MAX_VALUE)
            copySamples(ax, aOut, mux, durUs)
        } finally {
            runCatching { if (started) mux.stop() }
            runCatching { mux.release() }
            runCatching { vx.release() }
            runCatching { ax.release() }
            runCatching { pfd.close() }
        }
    }

    private fun copySamples(ex: MediaExtractor, track: Int, mux: MediaMuxer, endUs: Long) {
        val buf = ByteBuffer.allocate(1 shl 20)
        val info = MediaCodec.BufferInfo()
        while (true) {
            val n = ex.readSampleData(buf, 0)
            if (n < 0) break
            val t = ex.sampleTime
            if (t > endUs) break
            info.set(0, n, t, ex.sampleFlags)
            mux.writeSampleData(track, buf, info)
            ex.advance()
        }
    }

    /** Dekode audio apa pun ke PCM, lalu encode ke AAC dalam file M4A sementara. */
    private fun transcodeToAac(ctx: Context, src: Uri, maxUs: Long, outFile: File) {
        val ex = MediaExtractor()
        var dec: MediaCodec? = null
        var sink: AacSink? = null
        try {
            ex.setDataSource(ctx, src, null)
            var idx = -1
            for (i in 0 until ex.trackCount) {
                val m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                if (m.startsWith("audio/")) { idx = i; break }
            }
            if (idx < 0) throw IllegalStateException("File ini tidak berisi audio")
            ex.selectTrack(idx)
            val fmt = ex.getTrackFormat(idx)
            val d = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME) ?: throw IllegalStateException("Format audio tidak dikenal"))
            dec = d
            d.configure(fmt, null, null, 0)
            d.start()
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val info = MediaCodec.BufferInfo()
            var pcm = ByteArray(1 shl 16)
            var inDone = false
            var outDone = false
            while (!outDone) {
                if (!inDone) {
                    val ii = d.dequeueInputBuffer(5000)
                    if (ii >= 0) {
                        val b = d.getInputBuffer(ii) ?: throw IllegalStateException("Decoder audio bermasalah")
                        val n = ex.readSampleData(b, 0)
                        if (n < 0 || ex.sampleTime > maxUs) {
                            d.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            d.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val oi = d.dequeueOutputBuffer(info, 5000)
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = d.outputFormat
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (oi >= 0) {
                    if (info.size > 0) {
                        val s = sink ?: AacSink(outFile, rate, ch).also { sink = it }
                        val ob = d.getOutputBuffer(oi) ?: throw IllegalStateException("Decoder audio bermasalah")
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        if (pcm.size < info.size) pcm = ByteArray(info.size)
                        ob.get(pcm, 0, info.size)
                        s.feed(pcm, info.size)
                    }
                    d.releaseOutputBuffer(oi, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                }
            }
            val s = sink ?: throw IllegalStateException("Audio tidak bisa dibaca")
            s.finish()
        } finally {
            runCatching { dec?.stop() }
            runCatching { dec?.release() }
            runCatching { ex.release() }
            runCatching { sink?.close() }
        }
    }
}

/** Encoder AAC (PCM 16-bit masuk) yang menulis ke file M4A. */
private class AacSink(file: File, private val rate: Int, private val ch: Int) {
    private val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val mux = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var started = false
    private var eos = false
    private var samples = 0L

    init {
        val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, ch)
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        f.setInteger(MediaFormat.KEY_BIT_RATE, if (ch == 1) 96_000 else 160_000)
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 shl 16)
        enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
    }

    private fun nowUs(): Long = samples * 1_000_000L / rate

    fun feed(pcm: ByteArray, len: Int) {
        val frame = 2 * ch
        var off = 0
        while (len - off >= frame) {
            val ii = enc.dequeueInputBuffer(10_000)
            if (ii < 0) { drain(); continue }
            val ib = enc.getInputBuffer(ii) ?: throw IllegalStateException("Encoder audio bermasalah")
            ib.clear()
            var n = minOf(ib.remaining(), len - off)
            n -= n % frame
            if (n <= 0) {
                enc.queueInputBuffer(ii, 0, 0, nowUs(), 0)
                break
            }
            ib.put(pcm, off, n)
            enc.queueInputBuffer(ii, 0, n, nowUs(), 0)
            samples += (n / frame).toLong()
            off += n
            drain()
        }
    }

    private fun drain() {
        while (true) {
            val oi = enc.dequeueOutputBuffer(info, 0)
            if (oi == MediaCodec.INFO_TRY_AGAIN_LATER) break
            if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = mux.addTrack(enc.outputFormat)
                mux.start()
                started = true
                continue
            }
            if (oi < 0) break
            val ob = enc.getOutputBuffer(oi) ?: break
            if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
            if (info.size > 0 && started) {
                ob.position(info.offset)
                ob.limit(info.offset + info.size)
                mux.writeSampleData(track, ob, info)
            }
            enc.releaseOutputBuffer(oi, false)
            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) { eos = true; break }
        }
    }

    fun finish() {
        while (true) {
            val ii = enc.dequeueInputBuffer(10_000)
            if (ii >= 0) {
                enc.queueInputBuffer(ii, 0, 0, nowUs(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                break
            }
            drain()
        }
        var guard = 0
        while (!eos && guard++ < 2000) {
            drain()
            if (!eos) Thread.sleep(5)
        }
    }

    fun close() {
        runCatching { enc.stop() }
        runCatching { enc.release() }
        runCatching { if (started) mux.stop() }
        runCatching { mux.release() }
    }
}
