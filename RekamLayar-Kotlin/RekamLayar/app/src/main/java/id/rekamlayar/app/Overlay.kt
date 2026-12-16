package id.rekamlayar.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.widget.Toast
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

/** Status tombol suara di panel pulau. */
class AudioUi(val devAvail: Boolean, val devOn: Boolean, val micAvail: Boolean, val micOn: Boolean)

/** Teks dengan titik merah di depan, mis. "●  REC". */
fun dotText(label: String): CharSequence {
    val s = SpannableString("●  $label")
    s.setSpan(ForegroundColorSpan(0xFFFF5A4D.toInt()), 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    return s
}

/** Tampilan pulau dari pengaturan: skala ukuran, sisi layar, jarak dari atas (dp), transparansi pil REC (0..1). */
class IslandLook(val scale: Float, val pos: String, val topDp: Int, val alpha: Float) {
    val side: Int get() = when (pos) {
        "left" -> Gravity.START
        "right" -> Gravity.END
        else -> Gravity.CENTER_HORIZONTAL
    }

    /** d = kepadatan layar yang sudah dikali skala. */
    fun x(d: Float) = if (pos == "center") 0 else (12 * d).toInt()
    fun y(d: Float) = (topDp * d / scale).toInt()

    companion object {
        fun of(p: Prefs) = IslandLook(p.islandScale, p.islandPos, p.islandTop, p.islandAlpha / 100f)
    }
}

/** Pil hitam gaya Dynamic Island. */
fun pillView(ctx: Context, d: Float, text: CharSequence): TextView = TextView(ctx).apply {
    gravity = Gravity.CENTER
    setTextColor(Color.WHITE)
    textSize = 12f * d / ctx.resources.displayMetrics.density // d sudah dikali skala ukuran pulau
    typeface = Typeface.DEFAULT_BOLD
    this.text = text
    background = GradientDrawable().apply {
        cornerRadius = 100 * d
        setColor(0xFF000000.toInt())
    }
}

/** Posisi pil: tengah atas layar (di area kamera depan, menembus status bar). */
fun pillParams(d: Float, look: IslandLook): WindowManager.LayoutParams = WindowManager.LayoutParams(
    (104 * d).toInt(), (32 * d).toInt(),
    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
    PixelFormat.TRANSLUCENT,
).apply {
    gravity = Gravity.TOP or look.side
    x = look.x(d)
    y = look.y(d)
    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
}

/** Tombol bulat bergambar (suara, mikrofon, putar, jeda, stop) yang digambar langsung, tanpa file gambar. */
class GlyphView(
    ctx: Context,
    private val kind: Int,
    private val bg: Int,
    private val fg: Int,
    private val slash: Boolean,
) : View(ctx) {
    companion object {
        const val SPEAKER = 0
        const val MIC = 1
        const val PLAY = 2
        const val PAUSE = 3
        const val STOP = 4
        const val BRUSH = 5
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val s = width / 100f
        p.style = Paint.Style.FILL
        p.color = bg
        c.drawCircle(width / 2f, height / 2f, width / 2f, p)
        p.color = fg
        when (kind) {
            PAUSE -> {
                c.drawRoundRect(RectF(35 * s, 31 * s, 46 * s, 69 * s), 3 * s, 3 * s, p)
                c.drawRoundRect(RectF(54 * s, 31 * s, 65 * s, 69 * s), 3 * s, 3 * s, p)
            }
            STOP -> c.drawRoundRect(RectF(33 * s, 33 * s, 67 * s, 67 * s), 5 * s, 5 * s, p)
            BRUSH -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 11 * s
                p.strokeCap = Paint.Cap.ROUND
                c.drawLine(42 * s, 58 * s, 65 * s, 35 * s, p)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(25 * s, 76 * s)
                path.lineTo(31 * s, 58 * s)
                path.lineTo(43 * s, 70 * s)
                path.close()
                c.drawPath(path, p)
            }
            PLAY -> {
                path.reset()
                path.moveTo(40 * s, 29 * s)
                path.lineTo(40 * s, 71 * s)
                path.lineTo(74 * s, 50 * s)
                path.close()
                c.drawPath(path, p)
            }
            SPEAKER -> {
                path.reset()
                path.moveTo(26 * s, 41 * s)
                path.lineTo(37 * s, 41 * s)
                path.lineTo(51 * s, 29 * s)
                path.lineTo(51 * s, 71 * s)
                path.lineTo(37 * s, 59 * s)
                path.lineTo(26 * s, 59 * s)
                path.close()
                c.drawPath(path, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 4 * s
                p.strokeCap = Paint.Cap.ROUND
                c.drawArc(RectF(46 * s, 38 * s, 66 * s, 62 * s), -55f, 110f, false, p)
                c.drawArc(RectF(44 * s, 28 * s, 78 * s, 72 * s), -55f, 110f, false, p)
            }
            MIC -> {
                c.drawRoundRect(RectF(42 * s, 24 * s, 58 * s, 56 * s), 8 * s, 8 * s, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 4 * s
                p.strokeCap = Paint.Cap.ROUND
                c.drawArc(RectF(34 * s, 36 * s, 66 * s, 68 * s), 0f, 180f, false, p)
                c.drawLine(50 * s, 68 * s, 50 * s, 77 * s, p)
                c.drawLine(42 * s, 77 * s, 58 * s, 77 * s, p)
            }
        }
        if (slash) {
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.color = bg
            p.strokeWidth = 11 * s
            c.drawLine(29 * s, 27 * s, 71 * s, 73 * s, p)
            p.color = fg
            p.strokeWidth = 5 * s
            c.drawLine(29 * s, 27 * s, 71 * s, 73 * s, p)
        }
    }
}

/**
 * Pulau mengambang (gaya Dynamic Island) di tengah atas layar.
 * - Saat merekam: pil TRANSPARAN penuh (tidak ikut terekam), tapi tetap bisa diketuk di tempatnya.
 * - Ketuk: rekaman otomatis dijeda, pil tampil (II 01:35) dan panel terbuka: suara perangkat, mikrofon, Lanjut, Berhenti.
 * - Berhenti menanyakan dulu: Simpan, Buang, atau Batal (kembali ke panel).
 * - Selama jeda tidak ada frame yang direkam, jadi pil dan panel tidak akan muncul di video.
 * Butuh izin "tampil di atas aplikasi lain".
 */
class Island(
    private val ctx: Context,
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
    private val onSave: () -> Unit,
    private val onDiscard: () -> Unit,
    private val audio: () -> AudioUi,
    private val onDev: () -> Unit,
    private val onMic: () -> Unit,
    private val onDraw: () -> Unit = {},
) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val look = IslandLook.of(Prefs(ctx))
    private val d = ctx.resources.displayMetrics.density * look.scale
    private val v = pillView(ctx, d, dotText("00:00")).apply { alpha = 0f } // tersembunyi: tidak terekam
    private val lp = pillParams(d, look)
    private var shown = false
    private var paused = false
    private var lastSecs = 0
    private var panel: View? = null

    /** true saat papan coret terbuka: ketukan pada pil diabaikan. */
    @Volatile var busy = false

    private fun dp(x: Int) = (x * d).toInt()

    fun show() {
        v.setOnClickListener { tapped() }
        shown = runCatching { wm.addView(v, lp) }.isSuccess
    }

    private fun tapped() {
        if (busy) return
        if (!paused) onPause() // jeda dulu, baru tampilkan apa pun di layar
        paused = true          // panel harus langsung menampilkan tombol Lanjut
        showPanel()
    }

    /** Dipanggil servis saat status jeda berubah (dari pulau, tombol notifikasi, dll). */
    fun setPaused(p: Boolean, secs: Int) {
        paused = p
        lastSecs = secs
        if (p) {
            v.text = "II  " + mmss(secs)
            v.alpha = 1f
        } else {
            hidePanel()
            v.alpha = 0f
        }
    }

    fun setTime(secs: Int) {
        lastSecs = secs
        if (!paused) v.text = dotText(mmss(secs))
    }

    private fun showPanel(confirm: Boolean = false) {
        hidePanel()
        val a = audio()
        val white = Color.WHITE
        val gray = 0xFF3A3A3A.toInt()

        fun label(t: CharSequence) = TextView(ctx).apply {
            text = t
            setTextColor(white)
            textSize = 17f * look.scale
            typeface = Typeface.DEFAULT_BOLD
        }

        fun glyph(kind: Int, bg: Int, fg: Int, slash: Boolean, click: () -> Unit) = GlyphView(ctx, kind, bg, fg, slash).apply {
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(10) }
            setOnClickListener { click() }
        }

        fun button(t: String, bg: Int, click: () -> Unit) = TextView(ctx).apply {
            text = t
            gravity = Gravity.CENTER
            setTextColor(white)
            textSize = 15f * look.scale
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(12), dp(8), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = 24 * d
                setColor(bg)
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
            setOnClickListener { click() }
        }

        fun hint() {
            Toast.makeText(ctx, "Sumber ini tidak ikut direkam. Ubah di Pengaturan > Sumber Audio sebelum merekam.", Toast.LENGTH_LONG).show()
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = 30 * d
                setColor(0xF2111111.toInt())
            }
        }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            label(dotText(if (paused) "Dijeda" else "Merekam…")),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        head.addView(label(mmss(lastSecs)))
        root.addView(head)

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        if (!confirm) {
            val devOn = a.devAvail && a.devOn
            val micOn = a.micAvail && a.micOn
            row.addView(
                glyph(GlyphView.SPEAKER, if (devOn) white else gray, if (devOn) Color.BLACK else white, !devOn) {
                    if (!a.devAvail) hint() else { onDev(); showPanel() }
                },
            )
            row.addView(
                glyph(GlyphView.MIC, if (micOn) white else gray, if (micOn) Color.BLACK else white, !micOn) {
                    if (!a.micAvail) hint() else { onMic(); showPanel() }
                },
            )
            row.addView(glyph(GlyphView.BRUSH, gray, white, false) { hidePanel(); onDraw() })
            row.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
            row.addView(glyph(GlyphView.PLAY, gray, white, false) { hidePanel(); onResume() })
            row.addView(
                glyph(GlyphView.STOP, 0xFFE53935.toInt(), white, false) { showPanel(confirm = true) }
                    .apply { layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)) },
            )
        } else {
            row.addView(button("Simpan", 0xFFF4512B.toInt()) { hidePanel(); onSave() })
            row.addView(button("Buang", gray) { hidePanel(); onDiscard() })
            row.addView(button("Batal", gray) { showPanel() })
        }
        root.addView(row)

        // ketuk di luar panel = tutup panel (rekaman tetap dijeda, pil tetap terlihat)
        root.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_OUTSIDE) hidePanel()
            false
        }
        val screenW = ctx.resources.displayMetrics.widthPixels
        val mp = WindowManager.LayoutParams(
            minOf(screenW - dp(24), dp(420)), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or look.side
            x = look.x(d)
            y = look.y(d)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (runCatching { wm.addView(root, mp) }.isSuccess) panel = root
    }

    private fun hidePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
    }

    fun hide() {
        hidePanel()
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
