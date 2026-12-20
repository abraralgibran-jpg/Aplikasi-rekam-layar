package id.rekamlayar.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat

/** Foreground service: pegang MediaProjection, jalankan ScreenEngine, atur notifikasi dan bola mengambang. */
class RecorderService : Service() {
    companion object {
        const val ACTION_START = "id.rekamlayar.START"
        const val ACTION_STOP = "id.rekamlayar.STOP"
        const val ACTION_SHOT = "id.rekamlayar.SHOT"
        const val ACTION_PAUSE = "id.rekamlayar.PAUSE"
        const val ACTION_RESUME = "id.rekamlayar.RESUME"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val EXTRA_DELAY = "delay"
        private const val CH = "rec"
        private const val NID = 11
        private const val TAG = "RecorderService"
    }

    private val h = Handler(Looper.getMainLooper())
    private var proj: MediaProjection? = null
    private var engine: ScreenEngine? = null
    private var outUri: Uri? = null
    private var ball: Island? = null
    private var draw: DrawOverlay? = null
    private var cam: CamOverlay? = null
    private var secs = 0
    private var shooting = false
    private var finalizing = false

    private val tick = object : Runnable {
        override fun run() {
            if (engine?.paused != true) {
                secs++
                RecorderBus.state.value = RecorderBus.State(true, secs)
                ball?.setTime(secs)
            }
            h.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (i.action) {
            ACTION_START -> startRecording(i)
            ACTION_SHOT -> shoot(i)
            ACTION_STOP -> stopRecording()
            ACTION_PAUSE -> pauseRecording()
            ACTION_RESUME -> resumeRecording()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        h.removeCallbacks(tick)
        ball?.hide()
        draw?.release()
        cam?.hide()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- rekam video

    private fun startRecording(i: Intent) {
        if (engine != null || shooting) return
        val p = Prefs(this)
        val micOk = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val audio = if (micOk) p.audio else "none"
        // Android 14+: startForeground (tipe mediaProjection) harus dipanggil SEBELUM getMediaProjection
        val camOk = p.cam &&
            checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            android.provider.Settings.canDrawOverlays(this)
        startFg("Merekam layar", audio != "none", true, camOk)

        val data = IntentCompat.getParcelableExtra(i, EXTRA_DATA, Intent::class.java)
        if (data == null) {
            fail("Izin rekam layar tidak valid")
            return
        }
        var e: ScreenEngine? = null
        var uri: Uri? = null
        try {
            val mp = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(i.getIntExtra(EXTRA_CODE, 0), data)
            // Android 14+: callback wajib didaftarkan sebelum membuat VirtualDisplay
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { h.post { stopRecording() } }
            }, h)
            proj = mp

            val c = p.cfg(this)
            uri = MediaRepo.create(this, Kind.VIDEO, p.nextName) ?: throw IllegalStateException("Gagal membuat file")
            if (p.nextName.isNotEmpty()) p.saveNextName("") // nama khusus hanya untuk satu rekaman
            val pfd = contentResolver.openFileDescriptor(uri, "rw") ?: throw IllegalStateException("Gagal membuka file")
            e = ScreenEngine(this, mp, pfd, c.w, c.h, c.dpi, c.fps, c.bitrate, audio, p.hevc)
            e.start()

            engine = e
            outUri = uri
            secs = 0
            RecorderBus.state.value = RecorderBus.State(true, 0)
            h.postDelayed(tick, 1000)
            if (camOk) cam = CamOverlay(this, p).also { it.show() } // sebelum pulau, supaya pil pulau tetap di atas
            if (p.ball && android.provider.Settings.canDrawOverlays(this)) {
                ball = Island(
                    this,
                    { pauseRecording() }, { resumeRecording() }, { stopRecording() }, { stopRecording(discard = true) },
                    { AudioUi(engine?.hasDev == true, engine?.devMuted == false, engine?.hasMic == true, engine?.micMuted == false) },
                    { engine?.let { it.devMuted = !it.devMuted } },
                    { engine?.let { it.micMuted = !it.micMuted } },
                    { startDraw() },
                ).also { it.show() }
            }
            QuickPanel.hide(this)
        } catch (ex: Exception) {
            Log.e(TAG, "gagal mulai", ex)
            runCatching { e?.stop() }
            uri?.let { u -> runCatching { contentResolver.delete(u, null, null) } }
            runCatching { proj?.stop() }
            proj = null
            engine = null
            fail("Gagal merekam: " + (ex.message ?: "kualitas ini tidak didukung perangkat"))
        }
    }

    /** Coret di layar: rekaman sudah dijeda (alat tidak terekam). Coretan tetap tampil dan ikut terekam saat lanjut. */
    private fun startDraw() {
        val e = engine ?: return
        if (!e.paused) return
        ball?.busy = true
        val o = draw ?: DrawOverlay(this).also { draw = it }
        if (!o.edit { resumeRecording() }) {
            ball?.busy = false
            toast("Gagal membuka papan coret")
        }
    }

    /** Jeda: frame & suara dibuang, bola dan menu boleh tampil karena tidak ada yang direkam. */
    private fun pauseRecording() {
        val e = engine ?: return
        if (e.paused) return
        e.pause()
        ball?.setPaused(true, secs)
        RecorderBus.state.value = RecorderBus.State(true, secs, true)
        refreshNote()
    }

    /** Lanjut: bola disembunyikan dulu, rekaman baru jalan lagi setelah jeda singkat supaya bola tidak ikut terekam. */
    private fun resumeRecording() {
        val e = engine ?: return
        if (!e.paused) return
        draw?.endEdit() // bilah alat harus hilang sebelum frame direkam lagi
        ball?.busy = false
        ball?.setPaused(false, secs)
        h.postDelayed({
            if (engine === e) {
                e.resume()
                RecorderBus.state.value = RecorderBus.State(true, secs, false)
                refreshNote()
            }
        }, 350)
    }

    private fun sizeOf(u: Uri): Long = runCatching {
        contentResolver.query(u, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        } ?: 0L
    }.getOrDefault(0L)

    private fun stopRecording(discard: Boolean = false) {
        val e = engine
        if (e == null) {
            endIfIdle()
            return
        }
        engine = null
        finalizing = true
        h.removeCallbacks(tick)
        ball?.hide()
        ball = null
        draw?.release()
        draw = null
        cam?.hide()
        cam = null
        RecorderBus.state.value = RecorderBus.State(false, 0)
        val uri = outUri
        val mp = proj
        proj = null
        val dur = secs
        var info: Saved? = null
        Thread {
            e.stop()
            if (uri != null) {
                if (discard) {
                    runCatching { MediaRepo.delete(this, uri) }
                    toast("Rekaman dibuang")
                } else if (e.hasFrames) {
                    MediaRepo.publish(this, uri)
                    info = Saved(uri, dur, sizeOf(uri))
                    toast(listOf("Tersimpan di Koleksi", e.stats()).filter { it.isNotEmpty() }.joinToString("\n"))
                } else {
                    runCatching { MediaRepo.delete(this, uri) }
                    toast("Rekaman kosong, tidak disimpan")
                }
            }
            runCatching { mp?.stop() } // setelah file aman, baru lepas MediaProjection
            RecorderBus.changes.value += 1
            h.post {
                finalizing = false
                RecorderBus.ballHold.value = false
                info?.let { RecorderBus.saved.value = it } // ringkasan di Dynamic Island
                endIfIdle()
            }
        }.start()
    }

    // ---------------------------------------------------------------- tangkapan layar

    private fun shoot(i: Intent) {
        if (engine != null || shooting) return
        shooting = true
        startFg("Mengambil tangkapan layar", false, false)
        val data = IntentCompat.getParcelableExtra(i, EXTRA_DATA, Intent::class.java)
        if (data == null) {
            shooting = false
            fail("Izin tidak valid")
            return
        }
        try {
            val mp = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(i.getIntExtra(EXTRA_CODE, 0), data)
            mp.registerCallback(object : MediaProjection.Callback() {}, h)
            val dm = displayMetrics(this)
            val w = dm.widthPixels
            val ht = dm.heightPixels
            val ir = ImageReader.newInstance(w, ht, PixelFormat.RGBA_8888, 2)
            // jeda sebentar supaya layar aplikasi ini sudah tidak tampil
            h.postDelayed({
                val vd = mp.createVirtualDisplay(
                    "shot", w, ht, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, ir.surface, null, h,
                )
                ir.setOnImageAvailableListener({ r ->
                    val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                    r.setOnImageAvailableListener(null, null)
                    Thread {
                        val ok = runCatching { saveShot(img, w, ht) }.isSuccess
                        toast(if (ok) "Tangkapan layar tersimpan" else "Gagal menyimpan tangkapan")
                        runCatching { img.close() }
                        runCatching { vd.release() }
                        runCatching { ir.close() }
                        runCatching { mp.stop() }
                        h.post {
                            shooting = false
                            RecorderBus.ballHold.value = false // pil kembali setelah tangkapan selesai
                            RecorderBus.changes.value += 1
                            endIfIdle()
                        }
                    }.start()
                }, h)
            }, i.getLongExtra(EXTRA_DELAY, 600L))
        } catch (ex: Exception) {
            Log.e(TAG, "gagal tangkapan", ex)
            shooting = false
            fail("Gagal mengambil tangkapan layar")
        }
    }

    private fun saveShot(img: Image, w: Int, ht: Int) {
        val pl = img.planes[0]
        val rowPad = pl.rowStride - pl.pixelStride * w
        val full = Bitmap.createBitmap(w + rowPad / pl.pixelStride, ht, Bitmap.Config.ARGB_8888)
        full.copyPixelsFromBuffer(pl.buffer)
        val bmp = Bitmap.createBitmap(full, 0, 0, w, ht)
        val uri = MediaRepo.create(this, Kind.IMAGE) ?: throw IllegalStateException("Gagal membuat file")
        contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        MediaRepo.publish(this, uri)
    }

    // ---------------------------------------------------------------- util

    private var fgTitle = ""
    private var fgMic = false

    private fun startFg(title: String, mic: Boolean, withStop: Boolean, cam: Boolean = false) {
        fgTitle = title
        fgMic = mic
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (mic && Build.VERSION.SDK_INT >= 30) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (cam && Build.VERSION.SDK_INT >= 30) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        ServiceCompat.startForeground(this, NID, buildNote(title, withStop, false), type)
    }

    /** Perbarui notifikasi saat rekaman dijeda atau dilanjutkan. */
    private fun refreshNote() {
        val paused = engine?.paused == true
        getSystemService(NotificationManager::class.java)
            .notify(NID, buildNote(if (paused) "Rekaman dijeda" else fgTitle, true, paused))
    }

    private fun buildNote(title: String, withStop: Boolean, paused: Boolean): android.app.Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CH, "Perekaman", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun act(a: String, rc: Int) = PendingIntent.getService(
            this, rc, Intent(this, RecorderService::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_rec)
            .setContentTitle(title)
            .setOngoing(true)
            .setContentIntent(open)
        if (withStop) {
            if (paused) {
                b.addAction(0, "Lanjut", act(ACTION_RESUME, 3))
            } else {
                b.setUsesChronometer(true).setWhen(System.currentTimeMillis() - secs * 1000L)
                b.addAction(0, "Berhenti", act(ACTION_PAUSE, 4))
            }
            b.addAction(0, "Simpan", act(ACTION_STOP, 1))
        }
        return b.build()
    }

    private fun fail(msg: String) {
        toast(msg)
        RecorderBus.state.value = RecorderBus.State(false, 0)
        RecorderBus.ballHold.value = false
        endIfIdle()
    }

    private fun endIfIdle() {
        if (engine == null && !shooting && !finalizing) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            QuickPanel.refresh(this)
        }
    }

    private fun toast(m: String) {
        h.post { Toast.makeText(applicationContext, m, Toast.LENGTH_SHORT).show() }
    }
}
