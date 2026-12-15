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
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlin.math.abs

/**
 * Bola mengambang.
 * - Saat merekam: bola TRANSPARAN penuh (tidak ikut terekam), tapi tetap bisa diketuk di tempatnya.
 * - Ketuk bola: rekaman otomatis dijeda, bola muncul, dan menu tampil: Lanjut/Jeda, Berhenti, Simpan.
 * - Berhenti menanyakan dulu: Simpan, Buang, atau Batal (kembali ke menu).
 * - Selama jeda tidak ada frame yang direkam, jadi bola dan menu tidak akan muncul di video.
 * Butuh izin "tampil di atas aplikasi lain".
 */
class Ball(
    private val ctx: Context,
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
    private val onSave: () -> Unit,
    private val onDiscard: () -> Unit,
) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val d = ctx.resources.displayMetrics.density
    private val size = (40 * d).toInt()
    private val v = TextView(ctx).apply {
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        textSize = 9f
        text = "●\n00:00"
        alpha = 0f // tersembunyi: tidak terekam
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
    private var paused = false
    private var menu: View? = null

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
                        hideMenu()
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) tapped()
            }
            true
        }
        shown = runCatching { wm.addView(v, lp) }.isSuccess
    }

    private fun tapped() {
        if (!paused) onPause() // jeda dulu, baru tampilkan apa pun di layar
        paused = true          // menu harus langsung menampilkan "Lanjut"
        showMenu()
    }

    /** Dipanggil servis saat status jeda berubah (dari bola, tombol notifikasi, dll). */
    fun setPaused(p: Boolean, secs: Int) {
        paused = p
        if (p) {
            v.text = "II\n" + mmss(secs)
            v.alpha = 0.92f
        } else {
            hideMenu()
            v.alpha = 0f
        }
    }

    fun setTime(secs: Int) {
        if (!paused) v.text = "●\n" + mmss(secs)
    }

    private fun showMenu(confirm: Boolean = false) {
        hideMenu()
        fun item(icon: String, label: String, click: () -> Unit) = TextView(ctx).apply {
            text = "$icon\n$label"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 11f
            setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
            setOnClickListener { click() }
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding((6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 26 * d
                setColor(0xF2262626.toInt())
            }
            if (!confirm) {
                if (paused) addView(item("►", "Lanjut") { hideMenu(); onResume() })
                else addView(item("II", "Jeda") { onPause() })
                addView(item("■", "Berhenti") { showMenu(confirm = true) })
                addView(item("✓", "Simpan") { hideMenu(); onSave() })
            } else {
                addView(item("✓", "Simpan") { hideMenu(); onSave() })
                addView(item("✕", "Buang") { hideMenu(); onDiscard() })
                addView(item("←", "Batal") { showMenu() })
            }
        }
        // ketuk di luar menu = tutup menu (rekaman tetap dijeda)
        row.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_OUTSIDE) hideMenu()
            false
        }
        val screenW = ctx.resources.displayMetrics.widthPixels
        val menuW = (250 * d).toInt()
        val mp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val right = lp.x + size + (8 * d).toInt()
            x = if (right + menuW <= screenW) right else (lp.x - menuW - (8 * d).toInt()).coerceAtLeast(0)
            y = lp.y - (4 * d).toInt()
        }
        if (runCatching { wm.addView(row, mp) }.isSuccess) menu = row
    }

    fun hideMenu() {
        menu?.let { runCatching { wm.removeView(it) } }
        menu = null
    }

    fun hide() {
        hideMenu()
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
