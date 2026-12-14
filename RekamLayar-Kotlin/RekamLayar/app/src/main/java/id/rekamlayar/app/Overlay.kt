package id.rekamlayar.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlin.math.abs

/** Bola mengambang: tampil selama merekam, bisa digeser, ketuk untuk berhenti. Butuh izin "tampil di atas aplikasi lain". */
class Ball(private val ctx: Context, private val onTap: () -> Unit) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val d = ctx.resources.displayMetrics.density
    private val v = TextView(ctx).apply {
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        textSize = 11f
        text = "● 00:00"
        alpha = 0.85f
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFFF4512B.toInt())
        }
    }
    private val lp = WindowManager.LayoutParams(
        (56 * d).toInt(), (56 * d).toInt(),
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = (12 * d).toInt()
        y = (200 * d).toInt()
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
                        runCatching { wm.updateViewLayout(v, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) onTap()
            }
            true
        }
        shown = runCatching { wm.addView(v, lp) }.isSuccess
    }

    fun setText(s: String) { v.text = s }

    fun hide() {
        if (shown) runCatching { wm.removeView(v) }
        shown = false
    }
}

/** Notifikasi permanen berisi tombol "Mulai Rekam" dan "Tangkapan Layar" (menu Panel Notifikasi). */
object QuickPanel {
    private const val ID = 21
    private const val CH = "panel"

    @SuppressLint("MissingPermission")
    fun show(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(
            NotificationChannelCompat.Builder(CH, NotificationManagerCompat.IMPORTANCE_LOW).setName("Panel kontrol").build(),
        )
        fun act(mode: String, rc: Int) = PendingIntent.getActivity(
            ctx, rc,
            Intent(ctx, CaptureActivity::class.java).putExtra("mode", mode).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_rec)
            .setContentTitle("Rekam Layar")
            .setContentText("Siap merekam")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Mulai Rekam", act("rec", 1))
            .addAction(0, "Tangkapan Layar", act("shot", 2))
            .build()
        nm.notify(ID, n)
    }

    fun hide(ctx: Context) {
        NotificationManagerCompat.from(ctx).cancel(ID)
    }

    fun refresh(ctx: Context) {
        if (Prefs(ctx).notif) show(ctx)
    }
}
