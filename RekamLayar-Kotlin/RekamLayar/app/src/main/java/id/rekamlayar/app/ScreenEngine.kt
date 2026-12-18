package id.rekamlayar.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Mesin perekam: layar -> encoder H.264, suara (audio perangkat dan/atau mikrofon) -> encoder AAC,
 * keduanya ditulis ke satu file MP4 lewat MediaMuxer.
 * Audio perangkat memakai AudioPlaybackCapture (Android 10+).
 */
class ScreenEngine(
    private val ctx: Context,
    private val proj: MediaProjection,
    private val pfd: ParcelFileDescriptor,
    private val w: Int,
    private val h: Int,
    private val dpi: Int,
    private val fps: Int,
    private val bitrate: Int,
    private val audioMode: String, // none | mic | device | both
    private val preferHevc: Boolean = true,
) {
    private companion object {
        const val SR = 44100
        const val TAG = "ScreenEngine"
    }

    private val lock = Any()

    @Volatile private var running = false
    @Volatile private var started = false
    @Volatile var hasFrames = false
        private set

    /** Jeda: frame video dan suara dibuang selama true, lalu durasi dipotong supaya hasilnya menyambung mulus. */
    @Volatile var paused = false
        private set
    @Volatile private var pausedTotalUs = 0L
    @Volatile private var needKey = false // setelah lanjut, tunggu keyframe supaya gambar tidak rusak
    private var pauseStartUs = 0L

    private var pending = 1 // jumlah track yang belum didaftarkan ke muxer
    private var audioDropped = false
    private var vTrack = -1
    private var aTrack = -1
    private var baseUs = 0L
    private var lastA = -1L

    private var muxer: MediaMuxer? = null
    private var vEnc: MediaCodec? = null
    private var aEnc: MediaCodec? = null
    private var vd: VirtualDisplay? = null
    @Volatile var devMuted = false // dibisukan dari panel pulau
    @Volatile var micMuted = false
    val hasDev: Boolean get() = dev != null
    val hasMic: Boolean get() = mic != null
    private var mic: AudioRecord? = null
    private var dev: AudioRecord? = null
    private var vThread: Thread? = null
    private var aThread: Thread? = null
    private var outW = w // ukuran akhir setelah disesuaikan dengan encoder
    private var outH = h
    private var codecName = ""
    @Volatile private var vFrames = 0L
    @Volatile private var vBytes = 0L
    @Volatile private var vLastT = 0L

    /** Ringkasan hasil rekaman (ukuran, codec, fps dan bitrate nyata) untuk dicek setelah berhenti. */
    fun stats(): String {
        val sec = vLastT / 1_000_000.0
        if (vFrames < 2 || sec <= 0.0) return ""
        return "%dx%d · %s · %.0f fps · %.1f Mbps".format(
            java.util.Locale.US, outW, outH, codecName, vFrames / sec, vBytes * 8 / sec / 1_000_000.0,
        )
    }

    fun start() {
        baseUs = System.nanoTime() / 1000
        muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val withAudio = setupAudio()
        pending = if (withAudio) 2 else 1

        val (enc, surface) = buildVideoEncoder()
        enc.start()
        vEnc = enc
        vd = proj.createVirtualDisplay(
            "RekamLayar", outW, outH, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null,
        )
        running = true
        vThread = Thread({ videoLoop(enc) }, "rec-video").also { it.start() }
        if (withAudio) aThread = Thread({ audioLoop() }, "rec-audio").also { it.start() }
    }

    fun pause() {
        if (!running || paused) return
        pauseStartUs = System.nanoTime() / 1000
        paused = true
    }

    fun resume() {
        if (!running || !paused) return
        pausedTotalUs += System.nanoTime() / 1000 - pauseStartUs
        needKey = true
        runCatching {
            vEnc?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
        }
        paused = false
    }

    fun stop() {
        running = false
        runCatching { vd?.release() }
        runCatching { vEnc?.signalEndOfInputStream() }
        runCatching { vThread?.join(4000) }
        runCatching { aThread?.join(4000) }
        synchronized(lock) {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
        }
        runCatching { vEnc?.stop() }
        runCatching { vEnc?.release() }
        runCatching { aEnc?.stop() }
        runCatching { aEnc?.release() }
        runCatching { dev?.stop() }
        runCatching { dev?.release() }
        runCatching { mic?.stop() }
        runCatching { mic?.release() }
        runCatching { pfd.close() }
    }

    // ---------------------------------------------------------------- video encoder

    /**
     * Membuat encoder video dengan efisiensi setinggi yang didukung HP:
     * - HEVC (H.265) bila ada encoder hardware-nya: kualitas sama dengan H.264 pada ±60% bitrate (file jauh lebih kecil);
     *   kalau tidak ada / gagal, otomatis jatuh ke H.264 High dengan bitrate penuh.
     * - Mode VBR: adegan diam (UI, teks) memakai sedikit bit, adegan bergerak boleh naik sampai batas bitrate,
     *   jadi tidak ada blok/bintik (noise) tanpa memboroskan ukuran.
     * - Warna BT.709 (standar HD) dan frame rate encoder dibatasi sesuai pilihan supaya bitrate tidak habis oleh layar 90/120 Hz.
     * Resolusi tidak pernah diturunkan; hanya disesuaikan ke kelipatan yang diminta encoder bila perlu.
     */
    private fun buildVideoEncoder(): Pair<MediaCodec, Surface> {
        val avc = MediaFormat.MIMETYPE_VIDEO_AVC
        val hevc = MediaFormat.MIMETYPE_VIDEO_HEVC
        val attempts = ArrayList<Pair<String, Boolean>>()
        if (preferHevc) attempts += hevc to true
        attempts += avc to true
        attempts += avc to false

        var last: Exception? = null
        for ((mime, full) in attempts) {
            val enc = try {
                MediaCodec.createEncoderByType(mime)
            } catch (e: Exception) {
                Log.w(TAG, "encoder $mime tidak ada", e)
                last = e
                continue
            }
            try {
                val isHevc = mime == hevc
                // HEVC software terlalu lambat untuk rekam real-time -> hanya pakai yang hardware
                if (isHevc && !enc.codecInfo.isHardwareAccelerated) throw IllegalStateException("HEVC hardware tidak tersedia")
                val caps = enc.codecInfo.getCapabilitiesForType(mime)
                val vc = caps.videoCapabilities
                val size = fit(vc, w, h)
                val target = bitrate // HEVC pun diberi bitrate penuh: lebih bersih, tanpa blok/bintik
                val br = target.coerceIn(vc.bitrateRange.lower, vc.bitrateRange.upper)
                val fr = runCatching {
                    min(fps.toDouble(), vc.getSupportedFrameRatesFor(size.first, size.second).upper).toInt()
                }.getOrDefault(fps)
                val wantProfile = if (isHevc) MediaCodecInfo.CodecProfileLevel.HEVCProfileMain
                else MediaCodecInfo.CodecProfileLevel.AVCProfileHigh
                val profileOk = caps.profileLevels.any { it.profile == wantProfile }
                val vbrOk = runCatching {
                    caps.encoderCapabilities.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                }.getOrDefault(false)
                val fmt = MediaFormat.createVideoFormat(mime, size.first, size.second).apply {
                    setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                    setInteger(MediaFormat.KEY_BIT_RATE, br)
                    setInteger(MediaFormat.KEY_FRAME_RATE, fr)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1) // keyframe tiap 1 dtk: gambar cepat pulih, tidak "kotor" setelah adegan bergerak
                    // layar diam tetap menghasilkan frame sesuai fps (frame ulang hampir tanpa bit di VBR):
                    // irama frame tetap rata, bukan 2 fps saat layar diam
                    setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 1_000_000L / max(1, fr))
                    if (full) {
                        if (profileOk) setInteger(MediaFormat.KEY_PROFILE, wantProfile)
                        if (vbrOk) setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                        setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                        setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                        setFloat("max-fps-to-encoder", fr.toFloat())
                        // minta encoder berjalan pada kecepatan fps penuh dan berprioritas realtime (tidak dibatasi hemat daya)
                        setInteger(MediaFormat.KEY_OPERATING_RATE, fr)
                        setInteger(MediaFormat.KEY_PRIORITY, 0)
                    }
                }
                enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                val surface = enc.createInputSurface()
                outW = size.first
                outH = size.second
                codecName = if (isHevc) "HEVC" else "H.264"
                Log.i(TAG, "encoder: $mime ${size.first}x${size.second} ${br / 1000}kbps ${fr}fps vbr=${vbrOk && full}")
                return enc to surface
            } catch (e: Exception) {
                Log.w(TAG, "encoder video ($mime, lengkap=$full) gagal", e)
                last = e
                runCatching { enc.release() }
            }
        }
        throw last ?: IllegalStateException("Encoder video gagal")
    }

    /** Pakai ukuran persis kalau didukung; kalau tidak, bulatkan ke kelipatan terdekat yang diminta encoder. */
    private fun fit(vc: MediaCodecInfo.VideoCapabilities, w0: Int, h0: Int): Pair<Int, Int> {
        if (runCatching { vc.isSizeSupported(w0, h0) }.getOrDefault(true)) return w0 to h0
        val aw = max(1, vc.widthAlignment)
        val ah = max(1, vc.heightAlignment)
        val rw = ((w0 + aw / 2) / aw * aw).coerceIn(vc.supportedWidths.lower, vc.supportedWidths.upper)
        val rh = ((h0 + ah / 2) / ah * ah).coerceIn(vc.supportedHeights.lower, vc.supportedHeights.upper)
        return rw to rh
    }

    // ---------------------------------------------------------------- audio setup

    @Suppress("MissingPermission")
    private fun setupAudio(): Boolean {
        if (audioMode == "none") return false
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        val bufBytes = 64 * 1024
        if (audioMode == "device" || audioMode == "both") {
            try {
                val pc = AudioPlaybackCaptureConfiguration.Builder(proj)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                val af = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SR)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .build()
                val r = AudioRecord.Builder()
                    .setAudioFormat(af)
                    .setBufferSizeInBytes(bufBytes)
                    .setAudioPlaybackCaptureConfig(pc)
                    .build()
                if (r.state == AudioRecord.STATE_INITIALIZED) dev = r else r.release()
            } catch (e: Exception) {
                Log.w(TAG, "audio perangkat tidak bisa dipakai", e)
            }
        }
        if (audioMode == "mic" || audioMode == "both") {
            try {
                val r = AudioRecord(
                    MediaRecorder.AudioSource.MIC, SR,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufBytes,
                )
                if (r.state == AudioRecord.STATE_INITIALIZED) mic = r else r.release()
            } catch (e: Exception) {
                Log.w(TAG, "mikrofon tidak bisa dipakai", e)
            }
        }
        if (dev == null && mic == null) return false
        return try {
            val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SR, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            aEnc = enc
            true
        } catch (e: Exception) {
            Log.w(TAG, "encoder AAC gagal", e)
            false
        }
    }

    // ---------------------------------------------------------------- muxer

    private fun addTrack(f: MediaFormat, audio: Boolean) {
        synchronized(lock) {
            val idx = muxer!!.addTrack(f)
            if (audio) aTrack = idx else vTrack = idx
            pending--
            if (pending == 0) { muxer!!.start(); started = true }
        }
        while (!started && running) Thread.sleep(5)
    }

    private fun dropAudio() {
        synchronized(lock) {
            if (audioDropped || aTrack >= 0) return
            audioDropped = true
            pending--
            if (pending == 0) { muxer!!.start(); started = true }
        }
    }

    // ---------------------------------------------------------------- video

    private fun videoLoop(enc: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        var shift = -1L
        var last = -1L
        try {
            while (true) {
                val i = enc.dequeueOutputBuffer(info, 10_000)
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    addTrack(enc.outputFormat, false)
                } else if (i >= 0) {
                    val buf = enc.getOutputBuffer(i)
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    val keyFrame = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                    val drop = paused || (needKey && !keyFrame)
                    if (info.size > 0 && buf != null && started && !drop) {
                        needKey = false
                        if (shift < 0) {
                            // jam encoder sama dengan nanoTime di hampir semua perangkat; kalau beda jauh, pakai frame pertama
                            shift = if (abs(info.presentationTimeUs - baseUs) < 5_000_000L) baseUs else info.presentationTimeUs
                        }
                        var t = info.presentationTimeUs - shift - pausedTotalUs
                        if (t <= last) t = last + 1
                        last = t
                        info.presentationTimeUs = t
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        synchronized(lock) { muxer?.writeSampleData(vTrack, buf, info) }
                        hasFrames = true
                        vFrames++
                        vBytes += info.size
                        vLastT = t
                    }
                    enc.releaseOutputBuffer(i, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            Log.i(TAG, "hasil: " + stats())
        } catch (e: Exception) {
            Log.e(TAG, "videoLoop", e)
        }
    }

    // ---------------------------------------------------------------- audio

    private fun audioLoop() {
        val enc = aEnc ?: return
        val info = MediaCodec.BufferInfo()
        val n = 1024 // frame per potongan
        val devBuf = ShortArray(n * 2)
        val micBuf = ShortArray(n)
        val pcm = ShortArray(n * 2)
        var frames = 0L
        var t0 = -1L
        try {
            dev?.startRecording()
            mic?.startRecording()
            while (running) {
                val okD = dev?.let { readFull(it, devBuf) } ?: false
                val okM = mic?.let { readFull(it, micBuf) } ?: false
                if (!okD && !okM) {
                    if (running) Thread.sleep(10)
                    continue
                }
                if (paused) continue // data suara dibaca lalu dibuang selama jeda
                val useD = okD && !devMuted // sumber yang dibisukan tetap dibaca (dibuang) supaya tidak menumpuk
                val useM = okM && !micMuted
                for (k in 0 until n) {
                    val m = if (useM) micBuf[k].toInt() else 0
                    val l = (if (useD) devBuf[2 * k].toInt() else 0) + m
                    val r = (if (useD) devBuf[2 * k + 1].toInt() else 0) + m
                    pcm[2 * k] = l.coerceIn(-32768, 32767).toShort()
                    pcm[2 * k + 1] = r.coerceIn(-32768, 32767).toShort()
                }
                if (t0 < 0) t0 = max(0L, System.nanoTime() / 1000 - baseUs - pausedTotalUs - n * 1_000_000L / SR)
                queue(enc, info, pcm, n, t0 + frames * 1_000_000L / SR, false)
                frames += n
            }
            queue(enc, info, pcm, 0, max(0L, t0) + frames * 1_000_000L / SR, true)
            var spins = 0
            while (!drain(enc, info) && spins++ < 300) Thread.sleep(10)
        } catch (e: Exception) {
            Log.e(TAG, "audioLoop", e)
            dropAudio()
        }
    }

    private fun readFull(r: AudioRecord, buf: ShortArray): Boolean {
        var off = 0
        while (off < buf.size && running) {
            val got = r.read(buf, off, buf.size - off)
            if (got < 0) return false
            off += got
        }
        return off == buf.size
    }

    private fun queue(enc: MediaCodec, info: MediaCodec.BufferInfo, pcm: ShortArray, frames: Int, pts: Long, eos: Boolean) {
        var tries = 0
        while (tries++ < 500) {
            val i = enc.dequeueInputBuffer(10_000)
            if (i >= 0) {
                val b = enc.getInputBuffer(i) ?: return
                b.clear()
                if (frames > 0) {
                    b.order(ByteOrder.LITTLE_ENDIAN)
                    b.asShortBuffer().put(pcm, 0, frames * 2)
                }
                enc.queueInputBuffer(i, 0, frames * 4, pts, if (eos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                return
            }
            drain(enc, info) // kosongkan output supaya input kembali tersedia
        }
    }

    /** Menulis semua output AAC yang siap. Mengembalikan true kalau sudah mencapai akhir stream. */
    private fun drain(enc: MediaCodec, info: MediaCodec.BufferInfo): Boolean {
        while (true) {
            val o = enc.dequeueOutputBuffer(info, 0)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                addTrack(enc.outputFormat, true)
            } else if (o >= 0) {
                val b = enc.getOutputBuffer(o)
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                if (info.size > 0 && b != null && started) {
                    var t = info.presentationTimeUs
                    if (t <= lastA) t = lastA + 1
                    lastA = t
                    info.presentationTimeUs = t
                    b.position(info.offset)
                    b.limit(info.offset + info.size)
                    synchronized(lock) { muxer?.writeSampleData(aTrack, b, info) }
                }
                enc.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
            } else {
                return false
            }
        }
    }
}
