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
class IslandLook(
    val scale: Float, val pos: String, val topDp: Int, val alpha: Float,
    val color: Int = Color.BLACK, val showRec: Boolean = false, val anim: Boolean = true,
) {
    /** Warna panel: warna pil dengan sedikit tembus pandang. */
    val panelColor: Int get() = (color and 0x00FFFFFF) or 0xF2000000.toInt()

    val side: Int get() = when (pos) {
        "left" -> Gravity.START
        "right" -> Gravity.END
        else -> Gravity.CENTER_HORIZONTAL
    }

    /** d = kepadatan layar yang sudah dikali skala. */
    fun x(d: Float) = if (pos == "center") 0 else (12 * d).toInt()
    fun y(d: Float) = (topDp * d / scale).toInt()

    companion object {
        fun of(p: Prefs) = IslandLook(
            p.islandScale, p.islandPos, p.islandTop, p.islandAlpha / 100f,
            p.islandColorInt, p.islandShowRec, p.islandAnim,
        )
    }
}

/** Keadaan awal panel sebelum dipasang: kecil dan transparan, tumbuh dari tepi atas tempat pil berada. */
fun prepareIn(root: View, look: IslandLook, w: Int, pillW: Int) {
    if (!look.anim) return
    root.pivotX = when (look.pos) {
        "left" -> 0f
        "right" -> w.toFloat()
        else -> w / 2f
    }
    root.pivotY = 0f
    root.alpha = 0f
    root.scaleX = (pillW.toFloat() / w).coerceIn(0.2f, 1f) // mulai sebesar pil, lalu membesar
    root.scaleY = 0.2f
    (root as? android.view.ViewGroup)?.let { g ->
        for (i in 0 until g.childCount) {
            g.getChildAt(i).apply {
                alpha = 0f
                translationY = 10f * resources.displayMetrics.density
            }
        }
    }
}

/** Gerak buka: panel membesar dengan sedikit membal, lalu isinya muncul satu per satu. */
fun playIn(root: View, look: IslandLook) {
    if (!look.anim) return
    root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(300)
        .setInterpolator(android.view.animation.OvershootInterpolator(1.05f)).start()
    (root as? android.view.ViewGroup)?.let { g ->
        for (i in 0 until g.childCount) {
            g.getChildAt(i).animate().alpha(1f).translationY(0f).setStartDelay(70L + 55L * i).setDuration(220).start()
        }
    }
}

/** Gerak tutup: mengecil ke arah pil, lalu [end] dipanggil (biasanya melepas jendelanya). */
fun animateOut(root: View, look: IslandLook, end: () -> Unit) {
    if (!look.anim) {
        end()
        return
    }
    root.animate().alpha(0f).scaleX(0.6f).scaleY(0.4f).setDuration(170)
        .setInterpolator(android.view.animation.AccelerateInterpolator()).withEndAction(end).start()
}

/** Lebar panel: tidak selebar layar, supaya posisi kiri/kanan terlihat sejajar dengan pil. */
fun panelWidth(ctx: Context, d: Float): Int =
    minOf(ctx.resources.displayMetrics.widthPixels - (24 * d).toInt(), (330 * d).toInt())

/** Tombol ikon bulat tanpa tulisan. [desc] hanya untuk pembaca layar dan tooltip tekan-lama. */
fun islandGlyph(
    ctx: Context, size: Int, kind: Int, bg: Int, fg: Int, slash: Boolean, desc: String, click: () -> Unit,
): GlyphView = GlyphView(ctx, kind, bg, fg, slash).apply {
    layoutParams = LinearLayout.LayoutParams(size, size)
    contentDescription = desc
    tooltipText = desc
    setOnClickListener { click() }
}

/** Baris ikon yang dibagi rata dari kiri ke kanan. */
fun spreadRow(ctx: Context, topPad: Int, vararg items: View): LinearLayout = LinearLayout(ctx).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    setPadding(0, topPad, 0, 0)
    items.forEachIndexed { i, v ->
        if (i > 0) addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        addView(v)
    }
}

/** Kepala panel = tiruan pil (isi dan sisi sama). Mengetuknya mengecilkan panel kembali jadi pil. */
fun islandHeader(ctx: Context, d: Float, look: IslandLook, text: CharSequence, onClick: () -> Unit): LinearLayout =
    LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL or look.side
        minimumHeight = (32 * d).toInt()
        addView(
            TextView(ctx).apply {
                this.text = text
                setTextColor(Color.WHITE)
                textSize = 13f * look.scale
                typeface = Typeface.DEFAULT_BOLD
            },
        )
        setOnClickListener { onClick() }
    }

/** Pil hitam gaya Dynamic Island. */
fun pillView(ctx: Context, d: Float, text: CharSequence, color: Int = Color.BLACK): TextView = TextView(ctx).apply {
    gravity = Gravity.CENTER
    setTextColor(Color.WHITE)
    textSize = 12f * d / ctx.resources.displayMetrics.density // d sudah dikali skala ukuran pulau
    typeface = Typeface.DEFAULT_BOLD
    this.text = text
    background = GradientDrawable().apply {
        cornerRadius = 100 * d
        setColor(color)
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
        const val TRASH = 6
        const val SHOT = 7
        const val VIDEO = 8
        const val APP = 9
        const val CLOSE = 10
        const val REC = 11
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val s = width / 100f
        fun stroke(w: Float) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = w * s
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
        }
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
            TRASH -> {
                stroke(5f)
                c.drawLine(30 * s, 35 * s, 70 * s, 35 * s, p)
                path.reset()
                path.moveTo(42 * s, 35 * s); path.lineTo(42 * s, 28 * s); path.lineTo(58 * s, 28 * s); path.lineTo(58 * s, 35 * s)
                path.moveTo(35 * s, 41 * s); path.lineTo(37 * s, 71 * s); path.lineTo(63 * s, 71 * s); path.lineTo(65 * s, 41 * s)
                c.drawPath(path, p)
                c.drawLine(46 * s, 48 * s, 46 * s, 63 * s, p)
                c.drawLine(54 * s, 48 * s, 54 * s, 63 * s, p)
            }
            SHOT -> {
                stroke(5f)
                path.reset()
                path.moveTo(28 * s, 40 * s); path.lineTo(28 * s, 28 * s); path.lineTo(40 * s, 28 * s)
                path.moveTo(60 * s, 28 * s); path.lineTo(72 * s, 28 * s); path.lineTo(72 * s, 40 * s)
                path.moveTo(72 * s, 60 * s); path.lineTo(72 * s, 72 * s); path.lineTo(60 * s, 72 * s)
                path.moveTo(40 * s, 72 * s); path.lineTo(28 * s, 72 * s); path.lineTo(28 * s, 60 * s)
                c.drawPath(path, p)
                p.style = Paint.Style.FILL
                c.drawCircle(50 * s, 50 * s, 6 * s, p)
            }
            VIDEO -> {
                stroke(5f)
                c.drawRoundRect(RectF(24 * s, 36 * s, 58 * s, 64 * s), 7 * s, 7 * s, p)
                path.reset()
                path.moveTo(58 * s, 47 * s); path.lineTo(75 * s, 38 * s); path.lineTo(75 * s, 62 * s); path.lineTo(58 * s, 53 * s)
                c.drawPath(path, p)
            }
            APP -> {
                stroke(5f)
                c.drawRoundRect(RectF(35 * s, 25 * s, 65 * s, 75 * s), 8 * s, 8 * s, p)
                c.drawLine(45 * s, 66 * s, 55 * s, 66 * s, p)
            }
            CLOSE -> {
                stroke(6f)
                c.drawLine(33 * s, 33 * s, 67 * s, 67 * s, p)
                c.drawLine(67 * s, 33 * s, 33 * s, 67 * s, p)
            }
            REC -> {
                stroke(5f)
                c.drawCircle(50 * s, 50 * s, 22 * s, p)
                p.style = Paint.Style.FILL
                c.drawCircle(50 * s, 50 * s, 11 * s, p)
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
    // tersembunyi (alpha 0) supaya tidak terekam, kecuali pengguna memilih "Tampilkan Saat Merekam"
    private val v = pillView(ctx, d, dotText("00:00"), look.color).apply { alpha = if (look.showRec) 1f else 0f }
    private val lp = pillParams(d, look)
    private var shown = false
    private var paused = false
    private var lastSecs = 0
    private var panel: View? = null
    private var panelW = 0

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
            pillAlpha()
        } else {
            closePanel()
            pillAlpha()
        }
    }

    fun setTime(secs: Int) {
        lastSecs = secs
        if (!paused) v.text = dotText(mmss(secs))
    }

    private fun showPanel(confirm: Boolean = false, animate: Boolean = true) {
        hidePanel()
        val a = audio()
        val white = Color.WHITE
        val gray = 0xFF3A3A3A.toInt()
        val accent = 0xFFF4512B.toInt()
        panelW = panelWidth(ctx, d)
        val gsz = minOf(dp(46), (panelW - dp(36)) / 3 - dp(8))

        fun glyph(kind: Int, bg: Int, fg: Int, slash: Boolean, desc: String, click: () -> Unit) =
            islandGlyph(ctx, gsz, kind, bg, fg, slash, desc, click)

        fun hint() {
            Toast.makeText(ctx, "Sumber ini tidak ikut direkam. Ubah di Pengaturan > Sumber Audio sebelum merekam.", Toast.LENGTH_LONG).show()
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = 30 * d
                setColor(look.panelColor)
            }
        }
        // kepala = tiruan pil; ketuk untuk mengecilkan panel (rekaman tetap dijeda)
        root.addView(islandHeader(ctx, d, look, "II  " + mmss(lastSecs)) { closePanel() })
        if (!confirm) {
            val devOn = a.devAvail && a.devOn
            val micOn = a.micAvail && a.micOn
            root.addView(
                spreadRow(
                    ctx, dp(10),
                    glyph(GlyphView.SPEAKER, if (devOn) white else gray, if (devOn) Color.BLACK else white, !devOn, "Suara perangkat") {
                        if (!a.devAvail) hint() else { onDev(); showPanel(animate = false) }
                    },
                    glyph(GlyphView.MIC, if (micOn) white else gray, if (micOn) Color.BLACK else white, !micOn, "Mikrofon") {
                        if (!a.micAvail) hint() else { onMic(); showPanel(animate = false) }
                    },
                    glyph(GlyphView.BRUSH, gray, white, false, "Coret di layar") { closePanel(); onDraw() },
                ),
            )
            root.addView(
                spreadRow(
                    ctx, dp(12),
                    glyph(GlyphView.PLAY, gray, white, false, "Lanjut merekam") { onResume() },
                    glyph(GlyphView.STOP, accent, white, false, "Simpan dan selesai") { closePanel(); onSave() },
                    glyph(GlyphView.TRASH, gray, white, false, "Buang rekaman") { showPanel(confirm = true, animate = false) },
                ),
            )
        } else {
            root.addView(
                spreadRow(
                    ctx, dp(12),
                    glyph(GlyphView.CLOSE, gray, white, false, "Batal") { showPanel(animate = false) },
                    glyph(GlyphView.TRASH, 0xFFE53935.toInt(), white, false, "Ya, buang rekaman") { closePanel(); onDiscard() },
                ),
            )
        }

        // ketuk di luar panel = tutup panel (rekaman tetap dijeda, pil tetap terlihat)
        root.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_OUTSIDE) closePanel()
            false
        }
        val mp = WindowManager.LayoutParams(
            panelW, WindowManager.LayoutParams.WRAP_CONTENT,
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
        if (animate) prepareIn(root, look, panelW, (104 * d).toInt())
        if (runCatching { wm.addView(root, mp) }.isSuccess) {
            panel = root
            pillAlpha()
            if (animate) playIn(root, look)
        }
    }

    /** Pil disembunyikan selagi panel terbuka (panel adalah pil yang membesar). */
    private fun pillAlpha() {
        v.alpha = when {
            panel != null -> 0f
            paused || look.showRec -> 1f
            else -> 0f
        }
    }

    private fun hidePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
    }

    /** Tutup panel dengan gerak mengecil. Rekaman tetap dijeda sampai Lanjut/Simpan/Buang. */
    private fun closePanel() {
        val r = panel ?: return
        panel = null
        pillAlpha()
        animateOut(r, look) { runCatching { wm.removeView(r) } }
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
