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
import android.view.WindowManager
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
    private var ball: IdleBall? = null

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
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        hideBall()
        super.onDestroy()
    }

    private fun showBall() {
        if (ball != null) return
        ball = IdleBall(this) { onBallTap() }.also { it.show() }
    }

    private fun hideBall() {
        ball?.hide()
        ball = null
    }

    private fun onBallTap() {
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
            .createNotificationChannel(NotificationChannel(CH, "Bola mengambang", NotificationManager.IMPORTANCE_LOW))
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
            .setContentTitle("Bola mengambang aktif")
            .setContentText("Ketuk bola REC untuk mulai merekam")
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

/** Bola REC (terlihat). Bisa digeser; posisinya dibagikan ke bola rekaman lewat RecorderBus. */
class IdleBall(private val ctx: Context, private val onTap: () -> Unit) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val d = ctx.resources.displayMetrics.density
    private val size = (44 * d).toInt()
    private val v = TextView(ctx).apply {
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        textSize = 10f
        typeface = Typeface.DEFAULT_BOLD
        text = "REC"
        alpha = 0.9f
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFFF4512B.toInt())
        }
    }
    private val lp = WindowManager.LayoutParams(
        size, size,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = if (RecorderBus.ballX >= 0) RecorderBus.ballX else (12 * d).toInt()
        y = if (RecorderBus.ballY >= 0) RecorderBus.ballY else (200 * d).toInt()
    }
    private var shown = false

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        var moved = false
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx
                    val dy = e.rawY - sy
                    if (abs(dx) > 8 * d || abs(dy) > 8 * d) moved = true
                    if (moved) {
                        lp.x = ox + dx.toInt()
                        lp.y = oy + dy.toInt()
                        RecorderBus.ballX = lp.x
                        RecorderBus.ballY = lp.y
                        runCatching { wm.updateViewLayout(v, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) onTap()
            }
            true
        }
        shown = runCatching { wm.addView(v, lp) }.isSuccess
    }

    fun hide() {
        if (shown) runCatching { wm.removeView(v) }
        shown = false
    }
}
