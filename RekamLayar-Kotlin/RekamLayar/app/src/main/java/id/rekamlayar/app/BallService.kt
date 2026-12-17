package id.rekamlayar.app

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Bola REC yang tampil di atas aplikasi lain saat TIDAK merekam. Ketuk = mulai merekam.
 * Bola langsung dihapus saat diketuk dan selama merekam (supaya tidak pernah masuk ke video);
 * selama merekam, bola transparan milik RecorderService yang mengambil alih (jeda/lanjut/simpan).
 * Setelah rekaman selesai, bola REC muncul lagi di tempat yang sama.
 */
class BallService : Service() {
    companion object {
        private const val ACTION_SHOW = "id.rekamlayar.BALL_SHOW"
        private const val ACTION_HIDE = "id.rekamlayar.BALL_HIDE"
        private const val CH = "ball"
        private const val NID = 12

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, BallService::class.java).setAction(ACTION_SHOW))
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, BallService::class.java).setAction(ACTION_HIDE))
        }

        /** Dipanggil saat aplikasi dibuka: nyalakan lagi bola kalau pengaturannya aktif dan izinnya ada. */
        fun sync(ctx: Context) {
            if (Prefs(ctx).ball && android.provider.Settings.canDrawOverlays(ctx)) start(ctx)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var ball: IdleIsland? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action == ACTION_HIDE) {
            Prefs(this).saveBall(false)
            shutdown()
            return START_NOT_STICKY
        }
        startFg()
        if (!android.provider.Settings.canDrawOverlays(this)) {
            shutdown()
            return START_NOT_STICKY
        }
        if (job == null) {
            job = scope.launch {
                // bola terlihat hanya kalau tidak sedang merekam dan tidak sedang menunggu izin rekam
                combine(RecorderBus.state, RecorderBus.ballHold) { s, hold -> !s.recording && !hold }
                    .distinctUntilChanged()
                    .collect { visible -> if (visible) showBall() else hideBall() }
            }
            // pengaturan tampilan pulau berubah: pasang ulang pil REC yang sedang terlihat
            scope.launch {
                RecorderBus.saved.collect { sv ->
                    if (sv != null) {
                        if (ball == null) ball = IdleIsland(this@BallService) { onBallAction(it) }.also { it.show() }
                        ball?.showSaved(sv)
                        RecorderBus.saved.value = null
                    }
                }
            }
            scope.launch {
                RecorderBus.islandChanged.drop(1).collect {
                    hideBall()
                    if (!RecorderBus.state.value.recording && !RecorderBus.ballHold.value) showBall()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        hideBall()
        super.onDestroy()
    }

    private fun showBall() {
        if (ball != null || !Prefs(this).islandIdle) return
        ball = IdleIsland(this) { onBallAction(it) }.also { it.show() }
    }

    private fun hideBall() {
        ball?.hide()
        ball = null
    }

    /** Aksi dari panel pil saat tidak merekam. */
    private fun onBallAction(a: String) {
        when (a) {
            "rec" -> startRec()
            "shot" -> {
                RecorderBus.ballHold.value = true // pil dan panel hilang dulu supaya tidak masuk tangkapan
                try {
                    startActivity(
                        Intent(this, CaptureActivity::class.java).putExtra("mode", "shot").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (e: Exception) {
                    RecorderBus.ballHold.value = false
                    Toast.makeText(this, "Gagal mengambil tangkapan layar", Toast.LENGTH_LONG).show()
                }
            }
            "cam" -> toggleCam()
            "summaryEnd" -> if (!Prefs(this).islandIdle) hideBall()
            "open" -> startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "off" -> {
                Prefs(this).saveBall(false)
                Toast.makeText(this, "Dynamic Island dimatikan. Nyalakan lagi di Pengaturan.", Toast.LENGTH_LONG).show()
                shutdown()
            }
        }
    }

    private fun toggleCam() {
        val p = Prefs(this)
        if (p.cam) {
            p.saveCam(false)
            Toast.makeText(this, "Kamera dimatikan", Toast.LENGTH_SHORT).show()
        } else if (checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Izin kamera belum ada. Nyalakan dulu lewat tombol Kamera di menu Rekam di aplikasi.", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            p.saveCam(true)
            Toast.makeText(this, "Kamera aktif untuk rekaman berikutnya", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startRec() {
        val p = Prefs(this)
        val micOk = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (p.audio != "none" && !micOk) {
            Toast.makeText(
                this, "Izin mikrofon belum diberikan, merekam tanpa suara. Beri izin lewat tombol Mulai di aplikasi.",
                Toast.LENGTH_LONG,
            ).show()
        }
        RecorderBus.ballHold.value = true // bola langsung hilang sebelum dialog izin muncul
        try {
            startActivity(
                Intent(this, CaptureActivity::class.java).putExtra("mode", "rec").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: Exception) {
            RecorderBus.ballHold.value = false
            Toast.makeText(this, "Gagal memulai. Buka aplikasi lalu tekan Mulai Perekaman.", Toast.LENGTH_LONG).show()
        }
    }

    private fun startFg() {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CH, "Pulau mengambang", NotificationManager.IMPORTANCE_LOW))
        val off = PendingIntent.getService(
            this, 5, Intent(this, BallService::class.java).setAction(ACTION_HIDE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            this, 6, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_rec)
            .setContentTitle("Pulau mengambang aktif")
            .setContentText("Ketuk pil REC di atas layar untuk mulai merekam")
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, "Matikan", off)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST
        }
        ServiceCompat.startForeground(this, NID, n, type)
    }

    private fun shutdown() {
        job?.cancel()
        job = null
        hideBall()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}

/** Pil REC (terlihat) di tengah atas layar, gaya Dynamic Island. Ketuk = mulai merekam. */
