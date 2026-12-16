package id.rekamlayar.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** Kanvas coretan layar penuh: setiap goresan disimpan supaya bisa diurungkan. */
private class StrokeView(ctx: Context, width: Float) : View(ctx) {
    private class Stroke(val path: Path, val color: Int)

    private val strokes = ArrayList<Stroke>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    var color: Int = Color.WHITE
    private var lx = 0f
    private var ly = 0f

    val isEmpty: Boolean get() = strokes.isEmpty()

    fun undo() {
        if (strokes.isNotEmpty()) {
            strokes.removeAt(strokes.size - 1)
            invalidate()
        }
    }

    fun clear() {
        strokes.clear()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        for (s in strokes) {
            paint.color = s.color
            c.drawPath(s.path, paint)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val p = Path()
                p.moveTo(e.x, e.y)
                p.lineTo(e.x + 0.1f, e.y) // satu ketukan jadi titik
                strokes.add(Stroke(p, color))
                lx = e.x
                ly = e.y
            }
            MotionEvent.ACTION_MOVE -> {
                strokes.lastOrNull()?.path?.quadTo(lx, ly, (lx + e.x) / 2f, (ly + e.y) / 2f)
                lx = e.x
                ly = e.y
            }
            MotionEvent.ACTION_UP -> strokes.lastOrNull()?.path?.lineTo(e.x, e.y)
        }
        invalidate()
        return true
    }
}

/**
 * Coret di layar. Cara kerja:
 * - Papan coret berupa jendela layar penuh. Saat mengedit, papan bisa disentuh dan bilah alat tampil di bawah.
 * - Mengedit hanya terjadi saat rekaman DIJEDA, jadi bilah alat tidak pernah terekam.
 * - Setelah selesai, bilah alat dilepas dan papan menjadi tembus sentuh. Coretan tetap tampil,
 *   jadi ikut terekam saat rekaman dilanjutkan.
 * Butuh izin "tampil di atas aplikasi lain".
 */
class DrawOverlay(private val ctx: Context) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val d = ctx.resources.displayMetrics.density
    private val sv = StrokeView(ctx, 5 * d)
    private var svOn = false
    private var bar: View? = null

    private fun dp(x: Int) = (x * d).toInt()

    private val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

    private fun canvasParams(touch: Boolean) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        if (touch) baseFlags else baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }

    /** Mulai mengedit. Mengembalikan false kalau jendela gagal dipasang. [onDone] dipanggil saat tombol Selesai diketuk. */
    fun edit(onDone: () -> Unit): Boolean {
        val lp = canvasParams(true)
        val ok = runCatching {
            if (svOn) wm.updateViewLayout(sv, lp) else wm.addView(sv, lp)
            svOn = true
        }.isSuccess
        if (!ok) return false
        showBar(onDone)
        if (bar == null) {
            endEdit()
            return false
        }
        return true
    }

    /** Lepas bilah alat dan jadikan papan tembus sentuh. Aman dipanggil berulang. */
    fun endEdit() {
        bar?.let { runCatching { wm.removeView(it) } }
        bar = null
        if (!svOn) return
        if (sv.isEmpty) {
            runCatching { wm.removeView(sv) }
            svOn = false
        } else {
            runCatching { wm.updateViewLayout(sv, canvasParams(false)) }
        }
    }

    /** Hapus semuanya (papan dan bilah alat). */
    fun release() {
        bar?.let { runCatching { wm.removeView(it) } }
        bar = null
        if (svOn) runCatching { wm.removeView(sv) }
        svOn = false
    }

    private fun showBar(onDone: () -> Unit) {
        val colors = intArrayOf(
            Color.WHITE, 0xFFFF3B30.toInt(), 0xFFFFCC00.toInt(), 0xFF34C759.toInt(), 0xFF0A84FF.toInt(),
        )
        val gray = 0xFF3A3A3A.toInt()
        val dots = ArrayList<View>()

        fun paintDots() {
            dots.forEachIndexed { i, v ->
                v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(colors[i])
                    setStroke(dp(3), if (colors[i] == sv.color) 0xFFF4512B.toInt() else 0x55FFFFFF)
                }
            }
        }

        fun button(t: String, bg: Int, click: () -> Unit) = TextView(ctx).apply {
            text = t
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(12), dp(8), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = 24 * d
                setColor(bg)
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
            setOnClickListener { click() }
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(6), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = 28 * d
                setColor(0xF2111111.toInt())
            }
        }
        val colorRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, dp(8), dp(12))
        }
        colors.forEachIndexed { i, c ->
            val v = View(ctx)
            v.layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                marginStart = dp(7)
                marginEnd = dp(7)
            }
            v.setOnClickListener {
                sv.color = c
                paintDots()
            }
            dots.add(v)
            colorRow.addView(v)
        }
        paintDots()
        root.addView(colorRow)

        val btnRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(button("Urung", gray) { sv.undo() })
        btnRow.addView(button("Hapus", gray) { sv.clear() })
        btnRow.addView(button("Selesai", 0xFFF4512B.toInt()) { onDone() })
        root.addView(btnRow)

        val screenW = ctx.resources.displayMetrics.widthPixels
        val lp = WindowManager.LayoutParams(
            minOf(screenW - dp(24), dp(360)), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            baseFlags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(48)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (runCatching { wm.addView(root, lp) }.isSuccess) bar = root
    }
}
