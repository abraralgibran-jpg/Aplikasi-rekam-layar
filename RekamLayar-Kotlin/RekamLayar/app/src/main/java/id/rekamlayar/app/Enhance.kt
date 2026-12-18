package id.rekamlayar.app

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.Looper
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Jernihkan video langsung di HP (tanpa internet, tanpa AI): tiap frame dilewatkan ke filter GPU
 * yang meredam bintik (noise) di area datar dan mempertajam tepi yang nyata, lalu di-encode ulang
 * (H.264). Suara disalin apa adanya. Ini tidak menambah detail baru seperti AI upscaler.
 */
object Enhancer {
    const val NORMAL = 1
    const val STRONG = 2

    fun enhance(ctx: Context, src: Uri, level: Int, temp: Boolean = false, onProgress: (Int) -> Unit): Uri =
        VideoTools.make(ctx, Kind.VIDEO, temp) { out -> process(ctx, src, out, level, onProgress) }

    private fun process(ctx: Context, src: Uri, out: Uri, level: Int, onProgress: (Int) -> Unit) {
        val ex = MediaExtractor()
        val ax = MediaExtractor()
        val pfd = ctx.contentResolver.openFileDescriptor(out, "rw")
            ?: throw IllegalStateException("Gagal membuka file")
        val mux = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxStarted = false
        var dec: MediaCodec? = null
        var enc: MediaCodec? = null
        var encSurface: Surface? = null
        var gl: GlPipe? = null
        try {
            ex.setDataSource(ctx, src, null)
            var vIdx = -1
            var aIdx = -1
            for (i in 0 until ex.trackCount) {
                val m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                if (vIdx < 0 && m.startsWith("video/")) vIdx = i
                if (aIdx < 0 && m.startsWith("audio/")) aIdx = i
            }
            if (vIdx < 0) throw IllegalStateException("Video tidak bisa diproses")
            val vf = ex.getTrackFormat(vIdx)
            val vMime = vf.getString(MediaFormat.KEY_MIME) ?: throw IllegalStateException("Format video tidak dikenal")
            val w = vf.getInteger(MediaFormat.KEY_WIDTH) and 1.inv()
            val h = vf.getInteger(MediaFormat.KEY_HEIGHT) and 1.inv()
            val rot = if (vf.containsKey(MediaFormat.KEY_ROTATION)) vf.getInteger(MediaFormat.KEY_ROTATION) else 0
            val durUs = if (vf.containsKey(MediaFormat.KEY_DURATION)) vf.getLong(MediaFormat.KEY_DURATION) else 0L
            val fps = runCatching { vf.getInteger(MediaFormat.KEY_FRAME_RATE) }
                .getOrElse { runCatching { vf.getFloat(MediaFormat.KEY_FRAME_RATE).toInt() }.getOrDefault(30) }
                .coerceIn(15, 60)
            // putaran dipasang lewat penanda di file hasil, jadi decoder jangan memutar sendiri
            vf.setInteger(MediaFormat.KEY_ROTATION, 0)
            ex.selectTrack(vIdx)

            val bpp = if (level == Enhancer.STRONG) 0.16 else 0.13
            val bitrate = (w.toLong() * h * fps * bpp).toLong().coerceIn(3_000_000L, 40_000_000L).toInt()
            val e = createEncoder(w, h, fps, bitrate)
            enc = e
            val es = e.createInputSurface()
            encSurface = es
            e.start()

            val g = GlPipe(w, h, es, level)
            gl = g
            val d = MediaCodec.createDecoderByType(vMime)
            dec = d
            d.configure(vf, g.surface, null, 0)
            d.start()

            mux.setOrientationHint(rot)
            var aOut = -1
            if (aIdx >= 0) {
                ax.setDataSource(ctx, src, null)
                aOut = runCatching { mux.addTrack(ax.getTrackFormat(aIdx)) }.getOrDefault(-1)
            }

            val info = MediaCodec.BufferInfo()
            val einfo = MediaCodec.BufferInfo()
            var inDone = false
            var decDone = false
            var encDone = false
            var vOut = -1
            var lastPct = -1
            while (!encDone) {
                if (!inDone) {
                    val ii = d.dequeueInputBuffer(2000)
                    if (ii >= 0) {
                        val b = d.getInputBuffer(ii) ?: throw IllegalStateException("Decoder bermasalah")
                        val n = ex.readSampleData(b, 0)
                        if (n < 0) {
                            d.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            d.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                if (!decDone) {
                    val oi = d.dequeueOutputBuffer(info, 2000)
                    if (oi >= 0) {
                        val render = info.size > 0
                        d.releaseOutputBuffer(oi, render)
                        if (render) g.drawFrame(info.presentationTimeUs)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            decDone = true
                            e.signalEndOfInputStream()
                        }
                    }
                }
                while (true) {
                    val ei = e.dequeueOutputBuffer(einfo, if (decDone) 10_000L else 0L)
                    if (ei == MediaCodec.INFO_TRY_AGAIN_LATER) break
                    if (ei == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        vOut = mux.addTrack(e.outputFormat)
                        mux.start()
                        muxStarted = true
                        continue
                    }
                    if (ei < 0) break
                    val eb = e.getOutputBuffer(ei) ?: throw IllegalStateException("Encoder bermasalah")
                    if ((einfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) einfo.size = 0
                    if (einfo.size > 0 && muxStarted) {
                        eb.position(einfo.offset)
                        eb.limit(einfo.offset + einfo.size)
                        mux.writeSampleData(vOut, eb, einfo)
                        if (durUs > 0) {
                            val pct = (einfo.presentationTimeUs * 100 / durUs).toInt().coerceIn(0, 99)
                            if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                        }
                    }
                    e.releaseOutputBuffer(ei, false)
                    if ((einfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) { encDone = true; break }
                }
            }
            if (!muxStarted) throw IllegalStateException("Tidak ada gambar yang berhasil diproses")
            if (aOut >= 0) {
                ax.selectTrack(aIdx)
                val buf = ByteBuffer.allocate(1 shl 20)
                val ai = MediaCodec.BufferInfo()
                while (true) {
                    val n = ax.readSampleData(buf, 0)
                    if (n < 0) break
                    ai.set(0, n, ax.sampleTime, ax.sampleFlags)
                    mux.writeSampleData(aOut, buf, ai)
                    ax.advance()
                }
            }
            onProgress(100)
        } finally {
            runCatching { dec?.stop() }
            runCatching { dec?.release() }
            runCatching { enc?.stop() }
            runCatching { enc?.release() }
            runCatching { gl?.release() }
            runCatching { encSurface?.release() }
            runCatching { if (muxStarted) mux.stop() }
            runCatching { mux.release() }
            runCatching { ex.release() }
            runCatching { ax.release() }
            runCatching { pfd.close() }
        }
    }

    private fun createEncoder(w: Int, h: Int, fps: Int, bitrate: Int): MediaCodec {
        var last: Exception? = null
        for (high in listOf(true, false)) {
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            try {
                val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h)
                f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                f.setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                f.setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                if (high) f.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                return c
            } catch (ex: Exception) {
                last = ex
                runCatching { c.release() }
            }
        }
        throw IllegalStateException("Encoder tidak mendukung ukuran video ini: " + (last?.message ?: ""))
    }
}

private const val VERTEX_SRC = """
attribute vec4 aPos;
attribute vec2 aTex;
uniform mat4 uST;
varying vec2 vTex;
void main() {
    gl_Position = aPos;
    vTex = (uST * vec4(aTex, 0.0, 1.0)).xy;
}
"""

// Filter satu langkah: area datar (selisih kecil = bintik) diratakan, tepi nyata (selisih besar) dipertajam.
private const val FRAGMENT_SRC = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
varying vec2 vTex;
uniform samplerExternalOES sTex;
uniform vec2 uTexel;
uniform float uSharp;
uniform float uDen;
void main() {
    vec3 c = texture2D(sTex, vTex).rgb;
    vec3 a = texture2D(sTex, vTex + vec2(uTexel.x, 0.0)).rgb;
    vec3 b = texture2D(sTex, vTex - vec2(uTexel.x, 0.0)).rgb;
    vec3 d = texture2D(sTex, vTex + vec2(0.0, uTexel.y)).rgb;
    vec3 e = texture2D(sTex, vTex - vec2(0.0, uTexel.y)).rgb;
    vec3 avg = (a + b + d + e) * 0.25;
    vec3 det = c - avg;
    float mag = length(det);
    float noise = 1.0 - smoothstep(0.015, 0.09, mag);
    vec3 o = c - det * (uDen * noise) + det * (uSharp * (1.0 - noise));
    gl_FragColor = vec4(clamp(o, 0.0, 1.0), 1.0);
}
"""

private fun floatBuf(a: FloatArray): FloatBuffer =
    ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(a)
        position(0)
    }

private fun compileShader(type: Int, src: String): Int {
    val s = GLES20.glCreateShader(type)
    GLES20.glShaderSource(s, src)
    GLES20.glCompileShader(s)
    val ok = IntArray(1)
    GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
    if (ok[0] == 0) {
        val log = GLES20.glGetShaderInfoLog(s)
        GLES20.glDeleteShader(s)
        throw IllegalStateException("Filter GPU gagal dibuat: $log")
    }
    return s
}

/** EGL + SurfaceTexture: decoder menggambar ke sini, filter jalan di GPU, hasil masuk ke Surface encoder. */
private class GlPipe(private val w: Int, private val h: Int, encSurface: Surface, level: Int) {
    private var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglCtx: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurf: EGLSurface = EGL14.EGL_NO_SURFACE
    private val frames = Semaphore(0)
    private val stm = FloatArray(16)
    private val posBuf = floatBuf(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val texBuf = floatBuf(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
    private val sharp = if (level == Enhancer.STRONG) 1.1f else 0.6f
    private val den = if (level == Enhancer.STRONG) 0.85f else 0.5f
    private val prog: Int
    private val tex: Int
    private val aPos: Int
    private val aTex: Int
    private val uST: Int
    private val uTexel: Int
    private val uSharp: Int
    private val uDen: Int
    private val st: SurfaceTexture
    val surface: Surface

    init {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2)
        EGL14.eglInitialize(dpy, ver, 0, ver, 1)
        val attrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142, 1, // EGL_RECORDABLE_ANDROID
            EGL14.EGL_NONE,
        )
        val cfgs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        EGL14.eglChooseConfig(dpy, attrs, 0, cfgs, 0, 1, num, 0)
        if (num[0] <= 0) throw IllegalStateException("EGL tidak didukung perangkat ini")
        eglCtx = EGL14.eglCreateContext(
            dpy, cfgs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
        )
        eglSurf = EGL14.eglCreateWindowSurface(dpy, cfgs[0], encSurface, intArrayOf(EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(dpy, eglSurf, eglSurf, eglCtx)

        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SRC)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SRC)
        prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        aPos = GLES20.glGetAttribLocation(prog, "aPos")
        aTex = GLES20.glGetAttribLocation(prog, "aTex")
        uST = GLES20.glGetUniformLocation(prog, "uST")
        uTexel = GLES20.glGetUniformLocation(prog, "uTexel")
        uSharp = GLES20.glGetUniformLocation(prog, "uSharp")
        uDen = GLES20.glGetUniformLocation(prog, "uDen")

        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        tex = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        st = SurfaceTexture(tex)
        st.setOnFrameAvailableListener({ frames.release() }, Handler(Looper.getMainLooper()))
        surface = Surface(st)
    }

    fun drawFrame(ptsUs: Long) {
        if (!frames.tryAcquire(3, TimeUnit.SECONDS)) throw IllegalStateException("Decoder tidak mengirim gambar")
        st.updateTexImage()
        st.getTransformMatrix(stm)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(prog)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glUniformMatrix4fv(uST, 1, false, stm, 0)
        GLES20.glUniform2f(uTexel, 1f / w, 1f / h)
        GLES20.glUniform1f(uSharp, sharp)
        GLES20.glUniform1f(uDen, den)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, posBuf)
        GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, texBuf)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        EGLExt.eglPresentationTimeANDROID(dpy, eglSurf, ptsUs * 1000L)
        EGL14.eglSwapBuffers(dpy, eglSurf)
    }

    fun release() {
        runCatching { surface.release() }
        runCatching { st.release() }
        if (dpy != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(dpy, eglSurf)
            EGL14.eglDestroyContext(dpy, eglCtx)
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(dpy)
        }
    }
}
