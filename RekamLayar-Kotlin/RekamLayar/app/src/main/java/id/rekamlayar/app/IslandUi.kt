package id.rekamlayar.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/** Ukuran pil (dp, sebelum skala ukuran pulau). */
const val PILL_H = 38
/** Ruang kosong di sekeliling pil (dp) untuk efek membesar. */
const val PILL_BLEED = 8
const val PILL_IDLE = 0
const val PILL_REC = 1
const val PILL_PAUSED = 2

val UI_RED = 0xFFFF3B30.toInt()
val UI_ORANGE = 0xFFFFA000.toInt()
val UI_GREEN = 0xFF2ECC71.toInt()
val UI_YELLOW = 0xFFFFC107.toInt()
val UI_ACCENT = 0xFFF4512B.toInt()

fun hms(s: Int): String = "%02d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60)

// sizeText ada di Data.kt

fun pillParams(d: Float, look: IslandLook): WindowManager.LayoutParams = WindowManager.LayoutParams(
    ((look.pillW + 2 * PILL_BLEED) * d).toInt(), ((PILL_H + 2 * PILL_BLEED) * d).toInt(),
    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
    PixelFormat.TRANSLUCENT,
).apply {
    gravity = Gravity.TOP or look.side
    windowAnimations = 0 // semua gerak diatur sendiri per bingkai
    val b = (PILL_BLEED * d).toInt()
    x = look.x(d) - if (look.pos == "left" || look.pos == "right") b else 0
    y = look.y(d) - b
    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    noSystemMove()
}

/** Pembangun tampilan pulau: pil, bar jeda, panel alat, konfirmasi, dan ringkasan simpan (sesuai desain). */
class IslandUi(val ctx: Context, val d: Float, var look: IslandLook) {
    class Tool(
        val kind: Int, val label: String, val bg: Int, val ic: Int = Color.WHITE, val slash: Boolean = false,
        val sub: String? = null, val subColor: Int = 0, val action: () -> Unit,
    )

    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    val fg: Int get() = look.fg
    val soft: Int get() = if (look.fg == Color.WHITE) 0x33FFFFFF else 0x1F000000
    val line: Int get() = (look.fg and 0x00FFFFFF) or 0x30000000
    val muted: Int get() = (look.fg and 0x00FFFFFF) or 0xB3000000.toInt()
    val panelW: Int get() = minOf(ctx.resources.displayMetrics.widthPixels - dp(24), dp(look.cardW))

    fun dp(x: Int) = (x * d).toInt()

    fun lp(w: Int = wrap, h: Int = wrap, weight: Float = 0f, start: Int = 0, end: Int = 0, top: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply {
            marginStart = start
            marginEnd = end
            topMargin = top
        }

    fun text(t: CharSequence, sp: Float, color: Int = fg, bold: Boolean = true) = TextView(ctx).apply {
        text = t
        setTextColor(color)
        textSize = sp * look.scale
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        includeFontPadding = false
        maxLines = 1
    }

    fun glyph(
        sizeDp: Int, kind: Int, bg: Int, ic: Int = Color.WHITE, slash: Boolean = false,
        desc: String = "", click: (() -> Unit)? = null,
    ): GlyphView = GlyphView(ctx, kind, bg, ic, slash).apply {
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        if (desc.isNotEmpty()) {
            contentDescription = desc
            tooltipText = desc
        }
        if (click != null) {
            setOnClickListener { click() }
            if (look.anim) pressBounce()
        }
    }

    private fun dot(sizeDp: Int, c: Int): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        }
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(c)
        }
    }

    private fun sep(h: Int = 22): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(dp(1), dp(h)).apply {
            marginStart = dp(10)
            marginEnd = dp(10)
        }
        setBackgroundColor(line)
    }

    private fun row(pad: IntArray = intArrayOf(0, 0, 0, 0)) = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(pad[0]), dp(pad[1]), dp(pad[2]), dp(pad[3]))
    }

    private fun card(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = FrameLayout.LayoutParams(panelW, wrap)
    }

    // ------------------------------------------------------------------ pil

    /** Waktu pendek untuk pil: 00:03, atau 01:02:03 setelah 1 jam. */
    fun shortTime(t: String): String = if (t.startsWith("00:")) t.substring(3) else t

    private fun dotM(sizeDp: Int, c: Int, start: Int = 0, end: Int = 0): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply {
            marginStart = dp(start)
            marginEnd = dp(end)
        }
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(c)
        }
    }

    /**
     * Isi pil (ketuk pil untuk membuka semua menu), gaya Dynamic Island:
     * - tidak merekam : REC + titik kuning
     * - merekam       : titik merah + waktu ........ ikon mic + bulatan kamera
     * - dijeda        : titik oranye + waktu (oranye) ........ ikon mic + bulatan kamera
     */
    @Suppress("UNUSED_PARAMETER")
    fun pillContent(mode: Int, time: String, onGear: (() -> Unit)?, micOn: Boolean = true, camOn: Boolean = false,
        onToggle: (() -> Unit)? = null, onStop: (() -> Unit)? = null,
    ): View {
        val r = row(intArrayOf(14, 0, 8, 0))
        r.layoutParams = FrameLayout.LayoutParams(dp(look.pillW), dp(PILL_H))
        if (mode == PILL_IDLE) {
            r.gravity = Gravity.CENTER
            r.addView(text("REC", 13f))
            r.addView(dot(9, UI_YELLOW))
            return r
        }
        val paused = mode == PILL_PAUSED
        if (!camOn) {
            // tanpa facecam: tombol di kedua ujung, tengah hanya waktu
            val f = FrameLayout(ctx)
            f.layoutParams = FrameLayout.LayoutParams(dp(look.pillW), dp(PILL_H))
            fun end(b: View, side: Int) {
                f.addView(b, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER_VERTICAL or side).apply {
                    marginStart = dp(5)
                    marginEnd = dp(5)
                })
            }
            end(
                glyph(28, if (paused) GlyphView.PLAY else GlyphView.PAUSE, soft, fg, desc = if (paused) "Lanjut" else "Jeda", click = onToggle),
                Gravity.START,
            )
            if (look.pillTime) {
                val t = text(shortTime(time), 15f, if (paused) UI_ORANGE else UI_RED).apply {
                    tag = "time"
                    fontFeatureSettings = "tnum"
                }
                f.addView(t, FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER))
            }
            end(glyph(28, GlyphView.STOP, 0x40FF3B30, UI_RED, desc = "Stop", click = onStop), Gravity.END)
            // ikon status mengikuti pengaturan "Isi pil saat merekam"
            fun status(kind: Int, off: Boolean, side: Int) {
                f.addView(glyph(22, kind, Color.TRANSPARENT, fg, off), FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER_VERTICAL or side).apply {
                    marginStart = dp(36)
                    marginEnd = dp(36)
                })
            }
            if (look.pillMic) status(GlyphView.MIC, !micOn, Gravity.START)
            if (look.pillCam) status(GlyphView.VIDEO, true, Gravity.END)
            return f
        }
        r.addView(dotM(9, if (paused) UI_ORANGE else UI_RED, 0, 7))
        if (look.pillTime) r.addView(text(shortTime(time), 14f, if (paused) UI_ORANGE else fg).apply { tag = "time" })
        r.addView(View(ctx), lp(0, 1, 1f))
        if (look.pillMic) r.addView(glyph(22, GlyphView.MIC, Color.TRANSPARENT, fg, !micOn), lp(dp(22), dp(22)))
        if (look.pillCam) r.addView(glyph(26, GlyphView.VIDEO, soft, fg, !camOn), lp(dp(26), dp(26), start = dp(6)))
        return r
    }

    /** Ringkasan kualitas dari pengaturan, mis. ("1080p", "60 FPS"). */
    fun qualityPair(): Pair<String, String> {
        val q = PRESETS.firstOrNull { it.key == Prefs(ctx).quality }
        return if (q != null) "${q.shortSide}p" to "${q.fps} FPS" else "-" to ""
    }

    /** Kotak info kualitas (mis. 1080p / 60 FPS), kotak kanan kartu Simpel kalau wajah dimatikan. */
    fun infoTile(): View {
        val q = qualityPair()
        val tile = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(soft)
            }
        }
        tile.addView(text(q.first, 18f))
        if (q.second.isNotEmpty()) tile.addView(text(q.second, 11f, muted, false), lp(top = dp(2)))
        return tile
    }

    /** Kotak wajah: cuplikan terbaru dari kamera depan, diperbarui selama kartu terbuka. */
    fun qualityText(): String = qualityPair().let { "${it.first} \u00b7 ${it.second}" }

    fun faceTile(): View = FaceTile(ctx, d, soft)

    /**
     * Kartu gaya Simpel (mengikuti desain referensi): titik + waktu, judul besar, deretan tombol bulat,
     * dan kotak kanan opsional ([tile]: wajah atau info). Ketuk baris atas untuk menutup.
     */
    fun simplePanel(
        dotColor: Int, topText: String, title: String, tools: List<Tool>, tile: View?, topColor: Int = muted, onHead: () -> Unit,
    ): View {
        val c = card()
        c.setPadding(dp(18), dp(14), dp(14), dp(16))
        val body = row()
        val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val top = row()
        top.setOnClickListener { onHead() }
        top.addView(dotM(9, dotColor, 0, 7))
        top.addView(text(topText, 13.5f, topColor).apply { tag = "time" })
        left.addView(top, lp(match, wrap))
        left.addView(text(title, 26f), lp(top = dp(2)))
        val gap = dp(10)
        val tileW = if (tile != null) dp(84) + dp(8) else 0
        val avail = panelW - dp(18) - dp(14) - tileW
        val sz = minOf(dp(44), (avail - gap * tools.size) / maxOf(1, tools.size))
        val btns = row()
        tools.forEach { t ->
            btns.addView(glyph(44, t.kind, t.bg, t.ic, t.slash, t.label) { t.action() }, lp(sz, sz, end = gap))
        }
        left.addView(btns, lp(top = dp(12)))
        body.addView(left, lp(0, wrap, 1f))
        if (tile != null) body.addView(tile, lp(dp(84), dp(96), start = dp(8)))
        c.addView(body, lp(match, wrap))
        return c
    }

    /** Kartu tanpa facecam ala Timer iOS: semua tombol di kiri, waktu besar di kanan, sisanya kosong. */
    fun sidePanel(time: String, tools: List<Tool>, color: Int, face: View?, info: String?, onHead: () -> Unit): View {
        val c = card()
        c.setPadding(dp(16), dp(18), dp(20), dp(18))
        val t = text(time, if (time.length > 5) 24f else 32f, color).apply {
            tag = "time"
            fontFeatureSettings = "tnum"
            setOnClickListener { onHead() }
        }
        val gap = dp(8)
        // 24dp = ruang kosong minimal antara tombol dan waktu
        val avail = panelW - dp(36) - maxOf(t.paint.measureText(time).toInt(), if (info != null) dp(86) else 0) - dp(24) - (if (face != null) dp(62) else 0)
        fun size(k: Int) = minOf(dp(44), (avail - gap * (k - 1)) / k)
        var perRow = tools.size
        if (perRow > 4 || size(perRow) < dp(36)) perRow = (tools.size + 1) / 2 // tumpuk dua baris
        val sz = size(perRow)
        val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        tools.chunked(perRow).forEachIndexed { j, list ->
            val r = row()
            list.forEachIndexed { i, b ->
                r.addView(glyph(44, b.kind, b.bg, b.ic, b.slash, b.label) { b.action() }, lp(sz, sz, start = if (i > 0) gap else 0))
            }
            grid.addView(r, lp(top = if (j > 0) gap else 0))
        }
        val body = row()
        body.addView(grid)
        body.addView(View(ctx), lp(0, 1, 1f))
        val right = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        right.addView(t, lp(wrap, wrap))
        if (info != null) right.addView(text(info, 11f, muted), lp(wrap, wrap))
        body.addView(right)
        if (face != null) body.addView(face, lp(dp(52), dp(52), start = dp(10)))
        c.addView(body, lp(match, wrap))
        return c
    }

    // ------------------------------------------------------------------ bar jeda

    fun barPaused(time: String, onPlay: () -> Unit, onStop: () -> Unit, onHead: () -> Unit): View {
        val c = card()
        val r = row(intArrayOf(10, 8, 10, 8))
        val head = row()
        head.setOnClickListener { onHead() }
        head.addView(glyph(40, GlyphView.PAUSE, UI_ORANGE, Color.BLACK))
        head.addView(text("PAUSED", 15f, UI_ORANGE), lp(start = dp(12)))
        head.addView(sep(26))
        head.addView(text(time, 18f).apply { gravity = Gravity.CENTER }, lp(0, wrap, 1f))
        r.addView(head, lp(0, wrap, 1f))
        r.addView(glyph(40, GlyphView.PLAY, soft, fg, false, "Lanjut merekam") { onPlay() }, lp(start = dp(8)))
        r.addView(glyph(40, GlyphView.STOP, soft, UI_RED, false, "Hentikan rekaman") { onStop() }, lp(start = dp(8)))
        c.addView(r)
        return c
    }

    // ------------------------------------------------------------------ panel alat

    private fun storageText(): String = runCatching {
        val st = StatFs(Environment.getExternalStorageDirectory().path)
        "%.1fG / %.0fG".format(Locale.US, st.availableBytes / 1e9, st.totalBytes / 1e9)
    }.getOrDefault("-")

    fun toolsPanel(
        headKind: Int, headBg: Int, headIc: Int, status: CharSequence, statusColor: Int, time: String?,
        tools: List<Tool>, onHead: () -> Unit,
    ): View {
        val p = Prefs(ctx)
        val c = card()
        c.setPadding(dp(14), dp(12), dp(14), dp(14))

        val head = row()
        head.setOnClickListener { onHead() }
        head.addView(glyph(40, headKind, headBg, headIc))
        head.addView(text(status, 15f, statusColor), lp(start = dp(12)))
        if (time != null) {
            head.addView(sep(26))
            head.addView(text(time, 22f, statusColor).apply { gravity = Gravity.CENTER; tag = "time" }, lp(0, wrap, 1f))
        } else {
            head.addView(View(ctx), lp(0, 1, 1f))
        }
        c.addView(head, lp(match, wrap))

        val tr = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val circle = minOf(44, ((panelW - dp(28)).toFloat() / tools.size / d).toInt() - 4)
        tools.forEach { t ->
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            col.addView(glyph(circle, t.kind, t.bg, t.ic, t.slash, t.label) { t.action() })
            col.addView(text(t.label, 9f, fg, false).apply { gravity = Gravity.CENTER }, lp(top = dp(4)))
            if (t.sub != null) col.addView(text(t.sub, 9f, t.subColor).apply { gravity = Gravity.CENTER }, lp(top = dp(1)))
            tr.addView(col, lp(0, wrap, 1f))
        }
        c.addView(tr, lp(match, wrap, top = dp(12)))

        c.addView(View(ctx).apply { setBackgroundColor(line) }, lp(match, dp(1), top = dp(12)))

        fun cell(kind: Int, t: String): View = row().apply {
            gravity = Gravity.CENTER
            addView(glyph(22, kind, Color.TRANSPARENT, fg))
            addView(text(t, 11.5f, fg, false), lp(start = dp(6)))
        }
        val q = PRESETS.firstOrNull { it.key == p.quality }
        val info = row()
        info.addView(cell(GlyphView.STORAGE, storageText()), lp(0, wrap, 1f))
        info.addView(sep(20))
        info.addView(cell(GlyphView.DISPLAY, if (q != null) "${q.shortSide}p \u2022 ${q.fps} FPS" else "-"), lp(0, wrap, 1.2f))
        info.addView(sep(20))
        info.addView(cell(GlyphView.ROTATE, p.orientLabel), lp(0, wrap, 0.8f))
        c.addView(info, lp(match, wrap, top = dp(10)))
        return c
    }

    // ------------------------------------------------------------------ konfirmasi dan ringkasan

    private fun pillBtn(t: String, bg: Int, tc: Int, click: () -> Unit) = TextView(ctx).apply {
        text = t
        gravity = Gravity.CENTER
        setTextColor(tc)
        textSize = 13f * look.scale
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(16), dp(10), dp(16), dp(10))
        background = GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            setColor(bg)
        }
        setOnClickListener { click() }
    }

    fun confirm(onNo: () -> Unit, onYes: () -> Unit): View {
        val c = card()
        val r = row(intArrayOf(14, 12, 12, 12))
        r.addView(glyph(40, GlyphView.INFO, Color.TRANSPARENT, fg))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text("Akhiri Rekaman?", 16f))
        col.addView(text("Rekaman akan berhenti dan disimpan.", 11.5f, muted, false).apply { maxLines = 2 }, lp(top = dp(2)))
        r.addView(col, lp(0, wrap, 1f, start = dp(10)))
        r.addView(pillBtn("Batal", soft, fg, onNo), lp(start = dp(8)))
        r.addView(pillBtn("Ya", UI_RED, Color.WHITE, onYes), lp(start = dp(8)))
        c.addView(r)
        return c
    }

    private fun actionBtn(kind: Int, label: String, click: () -> Unit): View = row().apply {
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(10), dp(8), dp(10))
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(soft)
        }
        addView(glyph(20, kind, Color.TRANSPARENT, fg))
        addView(text(label, 12f), lp(start = dp(6)))
        setOnClickListener { click() }
    }

    fun saved(durasi: String, ukuran: String, onLihat: () -> Unit, onBagikan: () -> Unit, onHapus: () -> Unit): View {
        val c = card()
        c.setPadding(dp(14), dp(12), dp(14), dp(12))
        val top = row()
        top.addView(glyph(42, GlyphView.CHECK, UI_GREEN, Color.WHITE))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text("Rekaman berhasil disimpan!", 14.5f))
        col.addView(text("Durasi: $durasi \u2022 Ukuran: $ukuran", 11.5f, muted, false), lp(top = dp(3)))
        top.addView(col, lp(0, wrap, 1f, start = dp(12)))
        c.addView(top, lp(match, wrap))
        val btns = row()
        btns.addView(actionBtn(GlyphView.PLAY, "Lihat", onLihat), lp(0, wrap, 1f))
        btns.addView(actionBtn(GlyphView.SHARE, "Bagikan", onBagikan), lp(0, wrap, 1f, start = dp(8)))
        btns.addView(actionBtn(GlyphView.TRASH, "Hapus", onHapus), lp(0, wrap, 1f, start = dp(8)))
        c.addView(btns, lp(match, wrap, top = dp(12)))
        return c
    }
}

/** Pil yang tampil terus di layar. Isinya diganti lewat [mode] dan [time], lalu [render]. */
class PillView(private val ui: IslandUi) : FrameLayout(ui.ctx) {
    var mode = PILL_IDLE
    var time = hms(0)
    var micOn = true
    var camOn = false
    var onGear: () -> Unit = {}
    var onToggle: (() -> Unit)? = null
    var onStop: (() -> Unit)? = null

    /** true selama pil diseret: tombol di ujung tidak ikut menangkap sentuhan. */
    var moving = false
    private val body = FrameLayout(ui.ctx)

    init {
        body.background = GradientDrawable().apply {
            cornerRadius = ui.dp(PILL_H) / 2f
            setColor(ui.look.panelColor)
            setStroke(maxOf(1, ui.dp(1) / 2), ui.line)
        }
        body.elevation = ui.dp(6).toFloat()
        addView(body, LayoutParams(ui.dp(ui.look.pillW), ui.dp(PILL_H), Gravity.CENTER))
    }

    private val motion = ViewSpring(body)

    /** Sentuhan di luar jendela saat panel terbuka. */
    var onOutside: (() -> Unit)? = null

    /** Pil disembunyikan selama panel memakai jendela yang sama. */
    fun showPill(show: Boolean) {
        body.visibility = if (show) View.VISIBLE else View.INVISIBLE
    }

    override fun onInterceptTouchEvent(e: MotionEvent) = moving

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            onOutside?.invoke()
            return false
        }
        if (ui.look.anim) when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> motion.aim(1.06f, 1.06f, 0.22f, 0.8f)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> motion.aim(1f, 1f, 0.28f, 0.55f)
        }
        return super.dispatchTouchEvent(e)
    }

    /** Skala pil saat ini (membesar sedikit selama ditekan), supaya panel mulai dari ukuran yang sama. */
    val pressScale: Float get() = if (ui.look.anim) body.scaleX.coerceIn(1f, 1.08f) else 1f

    /** Muncul dari titik kecil lalu melebar. */
    fun appear() {
        if (!ui.look.anim) return
        motion.jump(0.25f, 0.6f, 0f)
        motion.aim(1f, 1f, 0.45f, 0.72f)
    }

    /** Denyut singkat saat keadaan berubah. */
    fun bump() {
        if (!ui.look.anim) return
        motion.aim(1.07f, 1.1f, 0.2f, 0.7f)
        postDelayed({ motion.aim(1f, 1f, 0.32f, 0.5f) }, 110L)
    }

    /** Salinan isi pil sesuai keadaan sekarang (dipakai panel sebagai pil palsu selama bentuknya kecil). */
    fun buildContent(): View = ui.pillContent(mode, time, null, micOn, camOn)

    fun render() {
        body.removeAllViews()
        body.addView(ui.pillContent(mode, time, { onGear() }, micOn, camOn, onToggle, onStop))
        if (mode == PILL_PAUSED && !camOn && ui.look.anim) body.findViewWithTag<View>("time")?.breathe()
    }

    /** Ganti hanya teks waktu, tanpa membangun ulang isi pil, supaya tidak berkedip tiap detik. */
    fun updateTime() {
        val t = body.findViewWithTag<TextView>("time") ?: return
        t.text = ui.shortTime(time)
    }
}

/**
 * Panel pulau. Memakai JENDELA YANG SAMA dengan pil: jendela diperbesar dulu, lalu bentuk dan isinya digerakkan
 * pegas per bingkai dari ukuran pil ke ukuran isi. Saat menutup, jendela dikecilkan lagi setelah bentuk kembali.
 */
class IslandPanel(
    private val ui: IslandUi,
    private var restAlpha: Float,
    private val host: PillView,
    private val hostParams: WindowManager.LayoutParams,
) {
    private companion object {
        // "W/H" = lama satu ayunan (detik) untuk lebar/tinggi; redaman < 1 berarti sedikit memantul
        const val OPEN_W = 0.40f
        const val OPEN_H = 0.46f
        const val OPEN_DAMPING = 0.8f
        const val CLOSE_W = 0.32f // menutup harus nyaris selesai dalam 350 ms, sebelum rekaman lanjut
        const val CLOSE_H = 0.34f
        const val CLOSE_DAMPING = 0.92f
        const val FADE = 0.25f
    }

    private val ctx = ui.ctx
    private val look = ui.look
    private val d = ui.d
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val pillW = ui.dp(ui.look.pillW)
    private val pillH = ui.dp(PILL_H)
    private val screenW = ctx.resources.displayMetrics.widthPixels
    private val panelW = ui.panelW
    private val maxH = ui.dp(206)
    private val pillLeftX = look.pillLeft(d, screenW, pillW)
    private val panelLeft = when (look.pos) {
        "left" -> pillLeftX
        "right" -> pillLeftX + pillW - panelW
        else -> pillLeftX + pillW / 2 - panelW / 2
    }.coerceIn(0, maxOf(0, screenW - panelW))
    private val bleed = ui.dp(12)
    private val pl = (pillLeftX - panelLeft + bleed).toFloat()

    // bentuk yang terlihat (px, koordinat panel); awalnya sebesar pil
    private var sl = pl
    private var sr = pl + pillW
    private var sb = pillH.toFloat()
    private var srad = pillH / 2f

    private val sL = Springy(pl)
    private val sR = Springy(pl + pillW)
    private val sB = Springy(pillH.toFloat())
    private val sC = Springy(0f) // isi: 0 = sebesar pil, 1 = penuh
    private val sA = Springy(1f)
    private val springs = listOf(sL, sR, sB, sC, sA)
    private var frameNs = 0L
    private var running = false
    private var onRest: (() -> Unit)? = null

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            if (released) {
                running = false
                return
            }
            val dt = if (frameNs == 0L) 0.016f else minOf((now - frameNs) / 1e9f, 0.048f)
            frameNs = now
            springs.forEach { it.step(dt) }
            val done = sL.rest(0.7f) && sR.rest(0.7f) && sB.rest(0.7f) && sC.rest(0.01f) && sA.rest(0.01f)
            if (done) springs.forEach { it.snap() }
            applySprings()
            if (done) {
                running = false
                val end = onRest
                onRest = null
                end?.invoke()
            } else {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    /** Bentuk dan isi digerakkan dari sumber yang sama: isi ikut selebar bentuk, jadi terasa satu benda. */
    private fun applySprings() {
        sl = sL.x
        sr = sR.x
        sb = maxOf(1f, sB.x)
        srad = radFor(sb)
        root.alpha = sA.x.coerceIn(0f, 1f)
        val center = (sl + sr) / 2f
        val ratio = ((sr - sl) / panelW).coerceIn(0f, 1.04f)
        val grown = ((sr - sl - pillW) / maxOf(1, panelW - pillW)).coerceIn(0f, 1f)
        val t = sC.x
        content?.let {
            it.pivotX = panelW / 2f
            it.pivotY = 0f
            val scale = ratio * (0.94f + 0.06f * t)
            it.scaleX = scale
            it.scaleY = scale
            it.translationX = center - (bleed + panelW / 2f)
            it.alpha = ((minOf(t, grown) - 0.25f) / 0.5f).coerceIn(0f, 1f)
        }
        clone?.let {
            it.translationX = center - (pl + pillW / 2f)
            it.alpha = (1f - grown * 3f).coerceIn(0f, 1f)
        }
        redraw()
    }
    private var content: View? = null
    private var clone: View? = null

    private fun place(v: View) {
        v.layoutParams = FrameLayout.LayoutParams(panelW, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = bleed }
    }

    var closing = false
        private set
    var onOutside: () -> Unit = {}

    /** Dipanggil tepat sebelum panel dilepas: atur ulang transparansi pil. */
    var beforeRemove: () -> Unit = {}
    private var released = false
    private var endCb: (() -> Unit)? = null

    val root: FrameLayout = FrameLayout(ctx)

    /** Bentuk pulau yang terlihat; anak dari [root] supaya bayangannya ikut tergambar. */
    private val shape = FrameLayout(ctx)

    /** Garis tepi tipis yang mengikuti bentuk, sama seperti garis pada pil. */
    private inner class Ring : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1, ui.dp(1) / 2).toFloat()
            color = ui.line
        }

        override fun draw(canvas: Canvas) {
            val h = paint.strokeWidth / 2
            canvas.drawRoundRect(sl + h, h, sr - h, sb - h, srad, srad, paint)
        }

        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    private fun redraw() {
        shape.invalidateOutline()
        shape.invalidate()
    }

    init {
        shape.background = ColorDrawable(look.panelColor)
        shape.foreground = Ring()
        shape.elevation = ui.dp(6).toFloat()
        shape.clipToOutline = true
        shape.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(sl.toInt(), 0, sr.toInt(), sb.toInt(), srad)
            }
        }
        root.addView(shape, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.setOnTouchListener { _, e ->
            when {
                e.actionMasked == MotionEvent.ACTION_OUTSIDE -> {
                    onOutside()
                    false
                }
                e.actionMasked == MotionEvent.ACTION_DOWN && (e.x < sl || e.x > sr || e.y > sb) -> {
                    onOutside() // area transparan di luar bentuk dihitung sebagai "di luar"
                    true
                }
                else -> false
            }
        }
    }

    private fun heightOf(v: View): Float {
        v.measure(
            View.MeasureSpec.makeMeasureSpec(panelW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        return minOf(v.measuredHeight, maxH).toFloat()
    }

    private fun radFor(h: Float) = minOf(34 * d, h / 2f)

    /** Buka dari pil menjadi [first]. [cloneView] = salinan isi pil yang ditampilkan selama bentuknya masih kecil. */
    fun open(first: View, cloneView: View, press: Float = 1f): Boolean {
        val grow = pillW * (press - 1f) / 2f
        sl = pl - grow
        sr = pl + pillW + grow
        sb = pillH * press
        srad = sb / 2f
        val c = cloneView
        c.layoutParams = FrameLayout.LayoutParams(pillW, pillH).apply { leftMargin = pl.toInt() }
        clone = c
        shape.addView(c)
        content = first
        place(first)
        shape.addView(first)
        val big = WindowManager.LayoutParams().apply {
            copyFrom(hostParams)
            width = panelW + 2 * bleed
            height = maxH + bleed
            gravity = Gravity.TOP or Gravity.START
            x = panelLeft - bleed
            y = look.y(d)
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
            noSystemMove()
            fastRefresh(ctx)
        }
        shape.highFrameRate()
        first.highFrameRate()
        val h = heightOf(first)
        root.alpha = restAlpha
        if (look.anim) first.alpha = 0f
        sL.set(sl)
        sR.set(sr)
        sB.set(sb)
        sC.set(0f)
        sA.set(restAlpha)
        host.showPill(false)
        host.alpha = 1f
        host.onOutside = { onOutside() }
        host.addView(root, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        if (runCatching { wm.updateViewLayout(host, big) }.isFailure) {
            detach()
            return false
        }
        redraw()
        if (look.anim) {
            startAfterResize(h)
        } else {
            sl = bleed.toFloat(); sr = (bleed + panelW).toFloat(); sb = h; srad = radFor(h)
            root.alpha = 1f
            c.alpha = 0f
            sL.set(sl)
            sR.set(sr)
            sB.set(sb)
            sC.set(1f)
            sA.set(1f)
            redraw()
        }
        return true
    }

    /** Mulai bergerak setelah jendela yang diperbesar benar-benar tergambar, supaya awalnya tidak loncat. */
    private fun startAfterResize(h: Float) {
        var started = false
        val start = Runnable {
            if (!started && !released && !closing) {
                started = true
                animRect(bleed.toFloat(), (bleed + panelW).toFloat(), h, 1f, 1f)
            }
        }
        root.viewTreeObserver.registerFrameCommitCallback(start)
        root.invalidate()
        root.postDelayed(start, 120L) // jaring pengaman bila bingkai tidak dilaporkan
    }

    /** Pindah ke isi lain (mis. bar ke panel alat) dengan pudar silang; bentuk ikut berubah tinggi. */
    fun go(next: View) {
        if (closing || released) return
        val old = content
        content = next
        next.alpha = 0f
        place(next)
        shape.addView(next)
        val h = heightOf(next)
        clone?.let { shape.removeView(it) }
        clone = null
        sC.set(0f)
        old?.fadeOut { shape.removeView(old) }
        animRect(bleed.toFloat(), (bleed + panelW).toFloat(), h, 1f, 1f)
    }

    /** Ganti isi dengan isi yang sama bentuknya (mis. saklar mic), tanpa pudar silang supaya tidak berkedip. */
    fun setTimeText(value: String) {
        (content?.findViewWithTag<View>("time") as? TextView)?.text = value
    }

    fun swap(next: View) {
        if (closing || released) return
        content?.let { shape.removeView(it) }
        content = next
        place(next)
        shape.addView(next)
        val h = heightOf(next)
        applySprings()
        animRect(bleed.toFloat(), (bleed + panelW).toFloat(), h, 1f, 1f)
    }

    /**
     * Kecilkan jadi pil (memudar ke [newRest]). [newClone] = isi pil terbaru supaya cocok dengan pil di bawahnya.
     * Setelah selesai: pil dipulihkan ([beforeRemove]), jendela dilepas pada bingkai berikutnya, lalu [end] dipanggil.
     */
    fun collapse(newRest: Float, newClone: View?, end: () -> Unit) {
        if (closing || released) return
        closing = true
        restAlpha = newRest
        endCb = end
        if (newClone != null) {
            clone?.let { shape.removeView(it) }
            newClone.layoutParams = FrameLayout.LayoutParams(pillW, pillH).apply { leftMargin = pl.toInt() }
            newClone.alpha = if (look.anim) 0f else 1f
            shape.addView(newClone)
            clone = newClone
        }
        if (!look.anim) {
            finishCollapse()
            return
        }
        animRect(pl, pl + pillW, pillH.toFloat(), 0f, newRest, true) { finishCollapse() }
        root.postDelayed({ finishCollapse() }, 800L) // jaring pengaman bila animasi dibatalkan
    }

    /** Hanya berjalan sekali: kembalikan jendela ke ukuran pil, lalu panggil [endCb]. */
    private fun finishCollapse() {
        val cb = endCb ?: return
        endCb = null
        beforeRemove()
        if (!released) detach()
        cb()
    }

    fun release() {
        released = true
        endCb = null
        Choreographer.getInstance().removeFrameCallback(frame)
        detach()
    }

    private fun detach() {
        if (root.parent !== host) return
        host.removeView(root)
        host.showPill(true)
        host.onOutside = null
        runCatching { wm.updateViewLayout(host, hostParams) }
    }

    private fun animRect(tl: Float, tr: Float, tb: Float, body: Float, alphaTo: Float, closingNow: Boolean = false, end: (() -> Unit)? = null) {
        val damping = if (closingNow) CLOSE_DAMPING else OPEN_DAMPING
        // lebar lebih cepat daripada tinggi: bentuknya melar seperti cairan
        sL.aim(tl, if (closingNow) CLOSE_W else OPEN_W, damping)
        sR.aim(tr, if (closingNow) CLOSE_W else OPEN_W, damping)
        sB.aim(tb, if (closingNow) CLOSE_H else OPEN_H, damping)
        sC.aim(body, if (closingNow) 0.2f else 0.4f, if (closingNow) 1f else 0.78f)
        sA.aim(alphaTo, FADE, 1f)
        onRest = end
        if (!running) {
            running = true
            frameNs = 0L
            Choreographer.getInstance().postFrameCallback(frame)
        }
    }
}

/** Seret pil ke posisi baru; hasilnya disimpan sebagai pengaturan posisi (tengah + geser horizontal + jarak atas). */
fun startPillMove(ctx: Context, wm: WindowManager, v: View, lp: WindowManager.LayoutParams, ui: IslandUi, onDone: () -> Unit) {
    val sw = ctx.resources.displayMetrics.widthPixels
    val pw = ui.dp(ui.look.pillW)
    lp.gravity = Gravity.TOP or Gravity.START
    val b = ui.dp(PILL_BLEED)
    lp.x = ui.look.pillLeft(ui.d, sw, pw) - b
    (v as? PillView)?.moving = true
    runCatching { wm.updateViewLayout(v, lp) }
    v.alpha = 1f
    Toast.makeText(ctx, "Seret pil ke posisi yang diinginkan", Toast.LENGTH_SHORT).show()
    var sx = 0f
    var sy = 0f
    var ox = 0
    var oy = 0
    v.setOnTouchListener { _, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                sx = e.rawX
                sy = e.rawY
                ox = lp.x
                oy = lp.y
            }
            MotionEvent.ACTION_MOVE -> {
                lp.x = (ox + e.rawX - sx).toInt().coerceIn(-b, maxOf(0, sw - pw) - b)
                lp.y = (oy + e.rawY - sy).toInt().coerceAtLeast(-b)
                runCatching { wm.updateViewLayout(v, lp) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.setOnTouchListener(null)
                (v as? PillView)?.moving = false
                val base = ui.d / ui.look.scale
                Prefs(ctx).saveIslandPlacement(((lp.x + b - (sw - pw) / 2f) / base).toInt(), ((lp.y + b) / base).toInt())
                ui.look = IslandLook.of(Prefs(ctx))
                val n = pillParams(ui.d, ui.look)
                lp.gravity = n.gravity
                lp.x = n.x
                lp.y = n.y
                runCatching { wm.updateViewLayout(v, lp) }
                onDone()
            }
        }
        true
    }
}

/**
 * Dynamic Island saat MEREKAM.
 * - Pil REC (00:00:45) transparan penuh kecuali "Tampilkan Saat Merekam", tetap bisa diketuk di tempatnya.
 * - Ketuk pil: rekaman dijeda dulu (supaya panel tidak terekam), lalu muncul bar PAUSED (lanjut / stop).
 *   Ketuk gear di pil, atau ketuk kepala bar, untuk membuka panel alat (Mic, Audio, SC, Gambar, Pindahkan).
 * - Stop menanyakan "Akhiri Rekaman?". Ya = simpan; ringkasan hasilnya ditampilkan oleh [IdleIsland].
 */
class Island(
    private val ctx: Context,
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
    private val onSave: () -> Unit,
    @Suppress("unused") private val onDiscard: () -> Unit,
    private val audio: () -> AudioUi,
    private val onDev: () -> Unit,
    private val onMic: () -> Unit,
    private val onDraw: () -> Unit = {},
) {
    private enum class Stage { BAR, TOOLS, CONFIRM }

    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val look0 = IslandLook.of(Prefs(ctx))
    private val d = ctx.resources.displayMetrics.density * look0.scale
    private val ui = IslandUi(ctx, d, look0)
    private val v = PillView(ui)
    private val lp = pillParams(d, look0)
    private var shown = false
    private var paused = false
    private var lastSecs = 0
    private var mp: IslandPanel? = null
    private var stage = Stage.BAR
    private var before = Stage.BAR
    private var quiet = false // jeda yang langsung diikuti panel: pil tidak perlu berdenyut

    /** true saat papan coret terbuka: ketukan pada pil diabaikan. */
    @Volatile var busy = false

    fun show() {
        v.mode = PILL_REC
        v.time = hms(0)
        v.onGear = { tapped() }
        v.onToggle = { quickToggle() }
        v.onStop = { quickStop() }
        syncPill()
        v.render()
        v.alpha = if (ui.look.showRec) 1f else 0f // transparan supaya tidak terekam
        v.setOnClickListener { tapped() } // ketuk pil = buka menu, rekaman tetap jalan
        shown = runCatching { wm.addView(v, lp) }.isSuccess
        v.appear()
    }

    private fun quickToggle() {
        if (busy || mp != null) return
        if (!paused && !ui.look.showRec) return tapped() // pil tidak terlihat: buka menu seperti biasa
        if (paused) onResume() else onPause()
    }

    private fun quickStop() {
        if (busy || mp != null) return
        if (!paused && !ui.look.showRec) return tapped()
        val wasRunning = !paused
        if (wasRunning) {
            quiet = true
            onPause() // jeda dulu supaya konfirmasi tidak terekam
            quiet = false
        }
        noAction = { if (wasRunning) onResume() else closePanel(1f) }
        before = Stage.TOOLS
        showStage(Stage.CONFIRM, false)
    }

    /** Samakan ikon mic dan kamera di pil dengan pengaturan sekarang. */
    private fun syncPill() {
        val a = audio()
        v.micOn = a.micAvail && a.micOn
        v.camOn = Prefs(ctx).cam
    }

    private fun tapped() {
        if (busy || mp != null) return
        v.time = hms(lastSecs)
        syncPill()
        v.render()
        showStage(Stage.TOOLS, false)
    }

    /** Dipanggil servis saat status jeda berubah (dari pulau, tombol notifikasi, dll). */
    fun setPaused(p: Boolean, secs: Int) {
        val changed = paused != p
        paused = p
        lastSecs = secs
        v.mode = if (p) PILL_PAUSED else PILL_REC
        v.time = hms(secs)
        syncPill()
        v.render()
        if (!p) closePanel(if (ui.look.showRec) 1f else 0f)
        pillAlpha()
        if (changed && mp == null && !quiet) v.bump() // saat menu terbuka, panel yang bergerak
        if (p && mp?.closing == false && stage == Stage.TOOLS) showStage(Stage.TOOLS, true) // segarkan menu
    }

    fun setTime(secs: Int) {
        lastSecs = secs
        if (!paused) {
            v.time = hms(secs)
            v.updateTime()
            if (stage == Stage.TOOLS) mp?.setTimeText(panelTime(secs))
        }
    }

    private var panelTime: (Int) -> String = { hms(it) }

    private fun restAlpha() = if (paused || ui.look.showRec) 1f else 0f

    private fun pillAlpha() {
        if (mp == null) v.alpha = restAlpha() // selama panel terbuka, jendela yang sama harus terlihat
    }

    private fun showStage(s: Stage, swap: Boolean) {
        stage = s
        val view = build(s)
        val m = mp
        if (m == null) {
            val n = IslandPanel(ui, 1f, v, lp)
            n.onOutside = { if (stage == Stage.CONFIRM) noAction?.invoke() ?: closePanel(restAlpha()) else closePanel(restAlpha()) }
            if (n.open(view, v.buildContent(), v.pressScale)) mp = n
        } else if (swap) {
            m.swap(view)
        } else {
            m.go(view)
        }
    }

    private var noAction: (() -> Unit)? = null

    private fun ask() {
        val wasRunning = !paused
        noAction = if (wasRunning) ({ onResume() }) else null
        if (wasRunning) onPause() // jeda selama konfirmasi stop saja
        before = stage
        showStage(Stage.CONFIRM, false)
    }

    private fun build(s: Stage): View = when (s) {
        Stage.BAR -> ui.barPaused(hms(lastSecs), { onResume() }, { ask() }, { showStage(Stage.TOOLS, false) })
        Stage.TOOLS -> toolsView()
        Stage.CONFIRM -> ui.confirm({ noAction?.invoke() ?: showStage(before, false) }, { closePanel(0f) { onSave() } })
    }

    private fun hint() {
        Toast.makeText(ctx, "Sumber ini tidak ikut direkam. Ubah di Pengaturan > Sumber Audio sebelum merekam.", Toast.LENGTH_LONG).show()
    }

    private fun toolsView(): View {
        val a = audio()
        val devOn = a.devAvail && a.devOn
        val micOn = a.micAvail && a.micOn
        val soft = ui.soft
        val simple = ui.look.style == 0
        val opt = ui.look.recOpt
        val tools = mutableListOf<IslandUi.Tool>()
        tools += if (simple) IslandUi.Tool(GlyphView.STOP, "Stop", 0x33FF3B30, UI_RED) { ask() }
        else IslandUi.Tool(GlyphView.STOP, "Stop", soft, UI_RED) { ask() }
        val rec = !paused
        val ppKind = if (rec) GlyphView.PAUSE else GlyphView.PLAY
        val ppLabel = if (rec) "Jeda" else "Lanjut"
        val pp = { if (paused) onResume() else onPause() }
        tools += if (simple) IslandUi.Tool(ppKind, ppLabel, soft, Color.WHITE) { pp() }
        else IslandUi.Tool(ppKind, ppLabel, soft) { pp() }
        val tint = if (rec) UI_RED else UI_ORANGE
        if ("mic" in opt) {
            tools += IslandUi.Tool(
                GlyphView.MIC, "Mic", soft, Color.WHITE, !micOn, if (micOn) "ON" else "OFF", if (micOn) UI_GREEN else ui.muted,
            ) {
                if (!a.micAvail) hint() else {
                    onMic()
                    syncPill()
                    v.render()
                    showStage(Stage.TOOLS, true)
                }
            }
        }
        if ("dev" in opt) {
            tools += IslandUi.Tool(
                GlyphView.SPEAKER, "Audio", soft, Color.WHITE, !devOn, if (devOn) "ON" else "OFF", if (devOn) UI_GREEN else ui.muted,
            ) {
                if (!a.devAvail) hint() else { onDev(); showStage(Stage.TOOLS, true) }
            }
        }
        if ("draw" in opt) tools += IslandUi.Tool(GlyphView.BRUSH, "Gambar", soft) { if (!paused) onPause(); closePanel(1f) { onDraw() } }
        if ("move" in opt) tools += IslandUi.Tool(GlyphView.SHOT, "Pindahkan", soft) { closePanel(1f) { move() } }
        if (simple) {
            panelTime = { ui.shortTime(hms(it)) }
            val face = if (Prefs(ctx).cam && ui.look.face) ui.faceTile() else null
            // urutan: Jeda/Lanjut, Stop, lalu sisanya
            return ui.sidePanel(panelTime(lastSecs), listOf(tools[1], tools[0]) + tools.drop(2), tint, face, if (!ui.look.face && ui.look.tile) ui.qualityText() else null) { closePanel(restAlpha()) }
        }
        panelTime = { hms(it) }
        return ui.toolsPanel(
            if (rec) GlyphView.VIDEO else GlyphView.PAUSE, tint, if (rec) Color.WHITE else Color.BLACK,
            if (rec) "REC" else "PAUSED", tint, hms(lastSecs), tools,
        ) { closePanel(restAlpha()) }
    }

    private fun move() {
        startPillMove(ctx, wm, v, lp, ui) { pillAlpha() }
    }

    /** Kecilkan panel jadi pil. [rest] = transparansi akhir (0 = memudar). Rekaman tetap dijeda sampai Lanjut. */
    private fun closePanel(rest: Float = 1f, then: () -> Unit = {}) {
        val m = mp
        if (m == null || m.closing) {
            then()
            return
        }
        val fade = rest == 0f
        m.beforeRemove = { v.alpha = if (fade) 0f else restAlpha() }
        m.collapse(rest, v.buildContent()) {
            if (mp === m) mp = null
            if (!fade) pillAlpha()
            then()
            if (fade && shown) pillAlpha()
        }
    }

    fun hide() {
        mp?.release()
        mp = null
        if (shown) runCatching { wm.removeView(v) }
        shown = false
    }
}

/**
 * Dynamic Island saat TIDAK merekam.
 * - Pil: [kamera merah] Ketuk untuk mulai rekam [gear]. Ketuk pil = mulai rekam. Ketuk gear = panel alat.
 * - Setelah rekaman disimpan, ringkasan (durasi, ukuran, Lihat / Bagikan / Hapus) muncul dari pil ini.
 */
class IdleIsland(private val ctx: Context, private val onAction: (String) -> Unit) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val look0 = IslandLook.of(Prefs(ctx))
    private val d = ctx.resources.displayMetrics.density * look0.scale
    private val ui = IslandUi(ctx, d, look0)
    private val v = PillView(ui)
    private val lp = pillParams(d, look0)
    private var shown = false
    private var mp: IslandPanel? = null
    private var summary = false
    private val hh = Handler(Looper.getMainLooper())
    private val autoClose = Runnable { closePanel() }

    fun show() {
        v.mode = PILL_IDLE
        v.onGear = { openTools() }
        v.render()
        v.alpha = ui.look.alpha
        v.setOnClickListener { openTools() } // ketuk pil = buka semua menu (tombol Rekam ada di dalamnya)
        shown = runCatching { wm.addView(v, lp) }.isSuccess
        v.appear()
    }

    private fun openTools() {
        if (mp != null) return
        val n = IslandPanel(ui, ui.look.alpha, v, lp)
        n.onOutside = { closePanel() }
        n.beforeRemove = { v.alpha = ui.look.alpha }
        if (n.open(toolsView(), v.buildContent(), v.pressScale)) {
            mp = n
        }
    }

    private fun toolsView(): View {
        val camOn = Prefs(ctx).cam
        val soft = ui.soft
        val opt = ui.look.idleOpt
        fun act(s: String): () -> Unit = { closePanel { onAction(s) } }
        val tools = mutableListOf<IslandUi.Tool>()
        tools += IslandUi.Tool(GlyphView.REC, "Rekam", UI_ACCENT, Color.WHITE, false, null, 0, act("rec"))
        if ("shot" in opt) tools += IslandUi.Tool(GlyphView.CAMERA, "SC", soft, Color.WHITE, false, null, 0, act("shot"))
        if ("cam" in opt) {
            tools += IslandUi.Tool(
                GlyphView.VIDEO, "Kamera", soft, Color.WHITE, !camOn, if (camOn) "ON" else "OFF", if (camOn) UI_GREEN else ui.muted,
            ) {
                val before = Prefs(ctx).cam
                onAction("cam")
                if (Prefs(ctx).cam != before) mp?.swap(toolsView()) else closePanel()
            }
        }
        if ("move" in opt) {
            tools += IslandUi.Tool(GlyphView.SHOT, "Pindahkan", soft) {
                closePanel { startPillMove(ctx, wm, v, lp, ui) { v.alpha = ui.look.alpha } }
            }
        }
        if ("open" in opt) tools += IslandUi.Tool(GlyphView.APP, "Aplikasi", soft, Color.WHITE, false, null, 0, act("open"))
        if ("off" in opt) tools += IslandUi.Tool(GlyphView.CLOSE, "Tutup", soft, Color.WHITE, false, null, 0, act("off"))
        if (ui.look.style == 0) {
            return ui.sidePanel("00:00", tools, ui.fg, null, if (ui.look.tile) ui.qualityText() else null) { closePanel() }
        }
        return ui.toolsPanel(GlyphView.VIDEO, UI_RED, Color.WHITE, "Siap merekam", ui.fg, null, tools) { closePanel() }
    }

    /** Ringkasan setelah rekaman disimpan; menutup sendiri setelah beberapa detik. */
    fun showSaved(s: Saved) {
        summary = true
        hh.removeCallbacks(autoClose)
        val view = ui.saved(
            hms(s.secs), sizeText(s.bytes),
            {
                closePanel {
                    runCatching {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW).setDataAndType(s.uri, "video/*")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
                        )
                    }
                }
            },
            {
                closePanel {
                    runCatching {
                        val send = Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM, s.uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(send, "Bagikan rekaman").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
            },
            {
                closePanel {
                    val ok = runCatching { MediaRepo.delete(ctx, s.uri) }.getOrDefault(false)
                    RecorderBus.changes.value += 1
                    Toast.makeText(ctx, if (ok) "Rekaman dihapus" else "Gagal menghapus rekaman", Toast.LENGTH_SHORT).show()
                }
            },
        )
        val m = mp
        if (m == null) {
            val n = IslandPanel(ui, ui.look.alpha, v, lp)
            n.onOutside = { closePanel() }
            n.beforeRemove = { v.alpha = ui.look.alpha }
            if (n.open(view, v.buildContent())) {
                mp = n
            }
        } else {
            m.go(view)
        }
        hh.postDelayed(autoClose, 9000L)
    }

    private fun closePanel(then: () -> Unit = {}) {
        hh.removeCallbacks(autoClose)
        val m = mp
        if (m == null || m.closing) {
            then()
            return
        }
        m.collapse(ui.look.alpha, v.buildContent()) {
            if (mp === m) mp = null
            v.alpha = ui.look.alpha
            then()
            if (summary) {
                summary = false
                onAction("summaryEnd")
            }
        }
    }

    fun hide() {
        hh.removeCallbacks(autoClose)
        mp?.release()
        mp = null
        if (shown) runCatching { wm.removeView(v) }
        shown = false
    }
}


/** Kotak wajah di kartu: menampilkan cuplikan kamera depan, diperbarui tiap 0,35 detik selama terlihat. */
class FaceTile(ctx: Context, d: Float, bg: Int) : FrameLayout(ctx) {
    private val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val hint = GlyphView(ctx, GlyphView.VIDEO, Color.TRANSPARENT, 0xFF9A9AA5.toInt(), true)
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val b = CamBridge.snapshot()
            if (b != null) {
                img.setImageBitmap(b)
                hint.visibility = View.GONE
            }
            handler.postDelayed(this, 350L)
        }
    }

    init {
        setBackgroundColor(bg)
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(0, 0, v.width, v.height, 22 * d)
            }
        }
        addView(img, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addView(hint, FrameLayout.LayoutParams((30 * d).toInt(), (30 * d).toInt(), Gravity.CENTER))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        handler.post(tick)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(tick)
        super.onDetachedFromWindow()
    }
}
