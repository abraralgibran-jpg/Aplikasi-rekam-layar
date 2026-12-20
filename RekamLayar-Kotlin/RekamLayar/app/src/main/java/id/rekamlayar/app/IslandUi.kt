package id.rekamlayar.app

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/** Ukuran pil (dp, sebelum skala ukuran pulau). */
const val PILL_H = 38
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
    (look.pillW * d).toInt(), (PILL_H * d).toInt(),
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
        if (click != null) setOnClickListener { click() }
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
    fun pillContent(mode: Int, time: String, onGear: (() -> Unit)?, micOn: Boolean = true, camOn: Boolean = false): View {
        val r = row(intArrayOf(14, 0, 8, 0))
        r.layoutParams = FrameLayout.LayoutParams(dp(look.pillW), dp(PILL_H))
        if (mode == PILL_IDLE) {
            r.gravity = Gravity.CENTER
            r.addView(text("REC", 13f))
            r.addView(dot(9, UI_YELLOW))
            return r
        }
        val paused = mode == PILL_PAUSED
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
    fun faceTile(): View = FaceTile(ctx, d, soft)

    /**
     * Kartu gaya Simpel (mengikuti desain referensi): titik + waktu, judul besar, deretan tombol bulat,
     * dan kotak kanan opsional ([tile]: wajah atau info). Ketuk baris atas untuk menutup.
     */
    fun simplePanel(
        dotColor: Int, topText: String, title: String, tools: List<Tool>, tile: View?, onHead: () -> Unit,
    ): View {
        val c = card()
        c.setPadding(dp(18), dp(14), dp(14), dp(16))
        val body = row()
        val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val top = row()
        top.setOnClickListener { onHead() }
        top.addView(dotM(9, dotColor, 0, 7))
        top.addView(text(topText, 13.5f, muted))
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
            head.addView(text(time, 22f).apply { gravity = Gravity.CENTER }, lp(0, wrap, 1f))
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

    init {
        background = GradientDrawable().apply {
            cornerRadius = ui.dp(PILL_H) / 2f
            setColor(ui.look.panelColor)
        }
    }

    /** Salinan isi pil sesuai keadaan sekarang (dipakai panel sebagai pil palsu selama bentuknya kecil). */
    fun buildContent(): View = ui.pillContent(mode, time, null, micOn, camOn)

    fun render() {
        removeAllViews()
        addView(ui.pillContent(mode, time, { onGear() }, micOn, camOn))
    }

    /** Ganti hanya teks waktu, tanpa membangun ulang isi pil, supaya tidak berkedip tiap detik. */
    fun updateTime() {
        val t = findViewWithTag<TextView>("time") ?: return
        t.text = ui.shortTime(time)
    }
}

/**
 * Panel pulau: SATU jendela berukuran tetap. Bentuk yang terlihat dipotong oleh outline yang dianimasikan, dari persegi
 * sebesar pil ke bentuk isi (bar, panel alat, konfirmasi, ringkasan), dan antar isi. Pil di bawahnya ditutup persis,
 * jadi tidak ada kedip. Isi diganti dengan pudar silang, tinggi bentuk ikut beranimasi.
 */
class IslandPanel(private val ui: IslandUi, private var restAlpha: Float) {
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
    private val pl = (pillLeftX - panelLeft).toFloat()

    // bentuk yang terlihat (px, koordinat panel); awalnya sebesar pil
    private var sl = pl
    private var sr = pl + pillW
    private var sb = pillH.toFloat()
    private var srad = pillH / 2f

    private var anim: ValueAnimator? = null
    private var content: View? = null
    private var clone: View? = null

    var closing = false
        private set
    var onOutside: () -> Unit = {}

    /** Dipanggil tepat sebelum jendela panel dilepas: pulihkan pil di bawahnya dulu supaya tidak ada celah kosong. */
    var beforeRemove: () -> Unit = {}
    private var released = false
    private var endCb: (() -> Unit)? = null

    val root: FrameLayout = FrameLayout(ctx)

    init {
        root.background = ColorDrawable(look.panelColor)
        root.clipToOutline = true
        root.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) {
                o.setRoundRect(sl.toInt(), 0, sr.toInt(), sb.toInt(), srad)
            }
        }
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
    fun open(first: View, cloneView: View): Boolean {
        val c = cloneView
        c.layoutParams = FrameLayout.LayoutParams(pillW, pillH).apply { leftMargin = pl.toInt() }
        clone = c
        root.addView(c)
        content = first
        root.addView(first)
        val lp = WindowManager.LayoutParams(
            panelW, maxH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = panelLeft
            y = look.y(d)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val h = heightOf(first)
        root.alpha = restAlpha
        if (look.anim) first.alpha = 0f
        if (runCatching { wm.addView(root, lp) }.isFailure) return false
        root.invalidateOutline()
        if (look.anim) {
            // animasi dimulai tepat saat bingkai pertama jendela digambar, supaya awalnya tidak "loncat"
            root.viewTreeObserver.addOnPreDrawListener(
                object : ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        root.viewTreeObserver.removeOnPreDrawListener(this)
                        if (!released && !closing) {
                            animRect(0f, panelW.toFloat(), h, radFor(h), 340L, 1f, null)
                            c.animate().alpha(0f).setStartDelay(60L).setDuration(160L).start()
                            first.animate().alpha(1f).setStartDelay(110L).setDuration(200L).start()
                        }
                        return true
                    }
                },
            )
        } else {
            sl = 0f; sr = panelW.toFloat(); sb = h; srad = radFor(h)
            root.alpha = 1f
            c.alpha = 0f
            root.invalidateOutline()
        }
        return true
    }

    /** Pindah ke isi lain (mis. bar ke panel alat) dengan pudar silang; bentuk ikut berubah tinggi. */
    fun go(next: View) {
        if (closing || released) return
        val old = content
        content = next
        next.alpha = 0f
        root.addView(next)
        val h = heightOf(next)
        animRect(0f, panelW.toFloat(), h, radFor(h), 300L, null, null)
        if (old != null) {
            old.animate().cancel()
            old.animate().alpha(0f).setDuration(100L).withEndAction { root.removeView(old) }.start()
        }
        next.animate().alpha(1f).setStartDelay(90L).setDuration(180L).start()
    }

    /** Ganti isi dengan isi yang sama bentuknya (mis. saklar mic), tanpa pudar silang supaya tidak berkedip. */
    fun swap(next: View) {
        if (closing || released) return
        content?.let { root.removeView(it) }
        content = next
        root.addView(next)
        val h = heightOf(next)
        animRect(0f, panelW.toFloat(), h, radFor(h), 220L, null, null)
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
            clone?.let { root.removeView(it) }
            newClone.layoutParams = FrameLayout.LayoutParams(pillW, pillH).apply { leftMargin = pl.toInt() }
            newClone.alpha = if (look.anim) 0f else 1f
            root.addView(newClone)
            clone = newClone
        }
        if (!look.anim) {
            finishCollapse()
            return
        }
        content?.animate()?.cancel()
        content?.animate()?.alpha(0f)?.setStartDelay(0L)?.setDuration(90L)?.start()
        clone?.animate()?.alpha(1f)?.setStartDelay(110L)?.setDuration(150L)?.start()
        animRect(pl, pl + pillW, pillH.toFloat(), pillH / 2f, 260L, newRest) { finishCollapse() }
        root.postDelayed({ finishCollapse() }, 800L) // jaring pengaman bila animasi dibatalkan
    }

    /** Hanya berjalan sekali: pulihkan pil di bawah, lalu lepas jendela panel di bingkai berikutnya. */
    private fun finishCollapse() {
        val cb = endCb ?: return
        endCb = null
        beforeRemove()
        root.post {
            if (!released) remove()
            cb()
        }
    }

    fun release() {
        released = true
        endCb = null
        anim?.cancel()
        remove()
    }

    private fun remove() {
        runCatching { wm.removeView(root) }
    }

    private fun animRect(tl: Float, tr: Float, tb: Float, trad: Float, ms: Long, alphaTo: Float?, end: (() -> Unit)?) {
        anim?.cancel()
        val l0 = sl
        val r0 = sr
        val b0 = sb
        val rad0 = srad
        val a0 = root.alpha
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = ms
        a.interpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        a.addUpdateListener {
            val t = it.animatedValue as Float
            sl = l0 + (tl - l0) * t
            sr = r0 + (tr - r0) * t
            sb = b0 + (tb - b0) * t
            srad = rad0 + (trad - rad0) * t
            if (alphaTo != null) root.alpha = a0 + (alphaTo - a0) * t
            root.invalidateOutline()
        }
        if (end != null) {
            a.addListener(
                object : AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        if (!cancelled) end()
                    }
                },
            )
        }
        anim = a
        a.start()
    }
}

/** Seret pil ke posisi baru; hasilnya disimpan sebagai pengaturan posisi (tengah + geser horizontal + jarak atas). */
fun startPillMove(ctx: Context, wm: WindowManager, v: View, lp: WindowManager.LayoutParams, ui: IslandUi, onDone: () -> Unit) {
    val sw = ctx.resources.displayMetrics.widthPixels
    val pw = ui.dp(ui.look.pillW)
    lp.gravity = Gravity.TOP or Gravity.START
    lp.x = ui.look.pillLeft(ui.d, sw, pw)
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
                lp.x = (ox + e.rawX - sx).toInt().coerceIn(0, maxOf(0, sw - pw))
                lp.y = (oy + e.rawY - sy).toInt().coerceAtLeast(0)
                runCatching { wm.updateViewLayout(v, lp) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.setOnTouchListener(null)
                val base = ui.d / ui.look.scale
                Prefs(ctx).saveIslandPlacement(((lp.x - (sw - pw) / 2f) / base).toInt(), (lp.y / base).toInt())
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

    /** true saat papan coret terbuka: ketukan pada pil diabaikan. */
    @Volatile var busy = false

    fun show() {
        v.mode = PILL_REC
        v.time = hms(0)
        v.onGear = { tapped() }
        syncPill()
        v.render()
        v.alpha = if (ui.look.showRec) 1f else 0f // transparan supaya tidak terekam
        v.setOnClickListener { tapped() } // ketuk pil = jeda lalu buka semua menu
        shown = runCatching { wm.addView(v, lp) }.isSuccess
    }

    /** Samakan ikon mic dan kamera di pil dengan pengaturan sekarang. */
    private fun syncPill() {
        val a = audio()
        v.micOn = a.micAvail && a.micOn
        v.camOn = Prefs(ctx).cam
    }

    private fun tapped() {
        if (busy || mp != null) return
        if (!paused) onPause() // jeda dulu, baru tampilkan apa pun di layar
        paused = true
        v.mode = PILL_PAUSED
        v.time = hms(lastSecs)
        syncPill()
        v.render()
        pillAlpha()
        showStage(Stage.TOOLS, false)
    }

    /** Dipanggil servis saat status jeda berubah (dari pulau, tombol notifikasi, dll). */
    fun setPaused(p: Boolean, secs: Int) {
        paused = p
        lastSecs = secs
        v.mode = if (p) PILL_PAUSED else PILL_REC
        v.time = hms(secs)
        syncPill()
        v.render()
        if (!p) closePanel(if (ui.look.showRec) 1f else 0f)
        pillAlpha()
    }

    fun setTime(secs: Int) {
        lastSecs = secs
        if (!paused) {
            v.time = hms(secs)
            v.updateTime()
        }
    }

    private fun pillAlpha() {
        v.alpha = if (paused || ui.look.showRec) 1f else 0f
    }

    private fun showStage(s: Stage, swap: Boolean) {
        stage = s
        val view = build(s)
        val m = mp
        if (m == null) {
            val n = IslandPanel(ui, 1f)
            n.onOutside = { closePanel(1f) }
            n.beforeRemove = { pillAlpha() }
            if (n.open(view, v.buildContent())) mp = n
        } else if (swap) {
            m.swap(view)
        } else {
            m.go(view)
        }
    }

    private fun ask() {
        before = stage
        showStage(Stage.CONFIRM, false)
    }

    private fun build(s: Stage): View = when (s) {
        Stage.BAR -> ui.barPaused(hms(lastSecs), { onResume() }, { ask() }, { showStage(Stage.TOOLS, false) })
        Stage.TOOLS -> toolsView()
        Stage.CONFIRM -> ui.confirm({ showStage(before, false) }, { closePanel(0f) { onSave() } })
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
        tools += if (simple) IslandUi.Tool(GlyphView.PLAY, "Lanjut", soft, Color.WHITE) { onResume() }
        else IslandUi.Tool(GlyphView.PLAY, "Lanjut", soft) { onResume() }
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
        if ("draw" in opt) tools += IslandUi.Tool(GlyphView.BRUSH, "Gambar", soft) { closePanel(1f) { onDraw() } }
        if ("move" in opt) tools += IslandUi.Tool(GlyphView.SHOT, "Pindahkan", soft) { closePanel(1f) { move() } }
        if (simple) {
            // kotak kanan: wajah (kalau dinyalakan), kalau tidak kotak info, atau kosong
            val tile: View? = when {
                ui.look.face -> ui.faceTile()
                ui.look.tile -> ui.infoTile()
                else -> null
            }
            return ui.simplePanel(
                UI_ORANGE, ui.shortTime(hms(lastSecs)) + " \u2022 Dijeda", "Rekam Layar", tools, tile,
            ) { closePanel(1f) }
        }
        return ui.toolsPanel(GlyphView.PAUSE, UI_ORANGE, Color.BLACK, "PAUSED", UI_ORANGE, hms(lastSecs), tools) {
            closePanel(1f)
        }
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
        m.collapse(rest, v.buildContent()) {
            if (mp === m) mp = null
            pillAlpha()
            then()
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
    }

    private fun openTools() {
        if (mp != null) return
        val n = IslandPanel(ui, ui.look.alpha)
        n.onOutside = { closePanel() }
        n.beforeRemove = { v.alpha = ui.look.alpha }
        if (n.open(toolsView(), v.buildContent())) {
            mp = n
            if (ui.look.alpha < 1f) v.alpha = 0f // hindari dua lapis tembus pandang saat panel menutupi pil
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
            val tile: View? = if (ui.look.tile) ui.infoTile() else null
            return ui.simplePanel(UI_YELLOW, "00:00 \u2022 Siap", "Rekam Layar", tools, tile) { closePanel() }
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
            val n = IslandPanel(ui, ui.look.alpha)
            n.onOutside = { closePanel() }
            n.beforeRemove = { v.alpha = ui.look.alpha }
            if (n.open(view, v.buildContent())) {
                mp = n
                if (ui.look.alpha < 1f) v.alpha = 0f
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
