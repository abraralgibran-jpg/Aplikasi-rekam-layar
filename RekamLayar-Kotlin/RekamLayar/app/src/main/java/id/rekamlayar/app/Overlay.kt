package id.rekamlayar.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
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
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.PathInterpolator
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

/** Kecerahan warna 0..1, untuk memilih teks hitam atau putih di atasnya. */
fun lumaOf(c: Int): Float = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f

/** Tampilan pulau dari pengaturan: skala, sisi layar, jarak atas (dp), transparansi pil REC (0..1), warna, geser horizontal (dp). */
class IslandLook(
    val scale: Float, val pos: String, val topDp: Int, val alpha: Float,
    val color: Int = Color.BLACK, val showRec: Boolean = false, val anim: Boolean = true, val offsetDp: Int = 0,
    val style: Int = 0, // 0 = Simpel, 1 = Lengkap
    val pillW: Int = 172, val cardW: Int = 360, val face: Boolean = false, val tile: Boolean = true,
    val pillTime: Boolean = true, val pillMic: Boolean = true, val pillCam: Boolean = true,
    val recOpt: Set<String> = emptySet(), val idleOpt: Set<String> = emptySet(),
) {
    /** Warna isi (teks): hitam di atas warna terang, putih di atas warna gelap. */
    val fg: Int get() = if (lumaOf(color) > 0.6f) Color.BLACK else Color.WHITE

    /** Warna panel = warna pil, buram penuh supaya pil dan panel menyatu tanpa beda warna. */
    val panelColor: Int get() = color or 0xFF000000.toInt()

    val side: Int get() = when (pos) {
        "left" -> Gravity.START
        "right" -> Gravity.END
        else -> Gravity.CENTER_HORIZONTAL
    }

    private fun base(d: Float) = d / scale // kepadatan layar tanpa skala ukuran pulau
    private fun screenW() = android.content.res.Resources.getSystem().displayMetrics.widthPixels

    /** Parameter x jendela: jarak dari sisi (kiri/kanan) atau geseran dari tengah. d = kepadatan yang sudah dikali skala. */
    fun x(d: Float): Int {
        val off = offsetDp * base(d)
        val margin = 12 * base(d)
        return when (pos) {
            "left" -> maxOf(0f, margin + off).toInt()
            "right" -> maxOf(0f, margin - off).toInt()
            else -> {
                val lim = maxOf(0f, (screenW() - pillW * d) / 2f)
                off.coerceIn(-lim, lim).toInt()
            }
        }
    }

    fun y(d: Float) = (topDp * base(d)).toInt()

    /** Sisi kiri pil di layar (px): dipakai supaya kepala panel jatuh persis di atas pil. */
    fun pillLeft(d: Float, screenW: Int, pillW: Int): Int = when (pos) {
        "left" -> x(d)
        "right" -> screenW - pillW - x(d)
        else -> (screenW - pillW) / 2 + x(d)
    }

    companion object {
        fun of(p: Prefs) = IslandLook(
            p.islandScale, p.islandPos, p.islandTop, p.islandAlpha / 100f,
            p.islandColorInt, p.islandShowRec, p.islandAnim, p.islandX, p.islandStyle,
            maxOf(p.islandPillW, 120 + (if (p.islandPillMic) 22 else 0) + (if (p.islandPillCam) 22 else 0)), p.islandCardW, p.islandFace, p.islandTile,
            p.islandPillTime, p.islandPillMic, p.islandPillCam, p.recOpt(), p.idleOpt(),
        )
    }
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
        const val GEAR = 12
        const val CHECK = 13
        const val INFO = 14
        const val CAMERA = 15
        const val STORAGE = 16
        const val DISPLAY = 17
        const val ROTATE = 18
        const val SHARE = 19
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
            GEAR -> {
                stroke(8f)
                for (k in 0 until 8) {
                    val ang = Math.toRadians(k * 45.0)
                    val cx = kotlin.math.cos(ang).toFloat()
                    val sy = kotlin.math.sin(ang).toFloat()
                    c.drawLine((50 + 27 * cx) * s, (50 + 27 * sy) * s, (50 + 36 * cx) * s, (50 + 36 * sy) * s, p)
                }
                stroke(6f)
                c.drawCircle(50 * s, 50 * s, 24 * s, p)
                c.drawCircle(50 * s, 50 * s, 10 * s, p)
            }
            CHECK -> {
                stroke(9f)
                path.reset()
                path.moveTo(28 * s, 52 * s); path.lineTo(44 * s, 67 * s); path.lineTo(73 * s, 34 * s)
                c.drawPath(path, p)
            }
            INFO -> {
                stroke(5f)
                c.drawCircle(50 * s, 50 * s, 34 * s, p)
                stroke(7f)
                c.drawLine(50 * s, 32 * s, 50 * s, 54 * s, p)
                p.style = Paint.Style.FILL
                c.drawCircle(50 * s, 68 * s, 4.5f * s, p)
            }
            CAMERA -> {
                stroke(5f)
                c.drawRoundRect(RectF(22 * s, 36 * s, 78 * s, 72 * s), 8 * s, 8 * s, p)
                path.reset()
                path.moveTo(38 * s, 36 * s); path.lineTo(42 * s, 28 * s); path.lineTo(58 * s, 28 * s); path.lineTo(62 * s, 36 * s)
                c.drawPath(path, p)
                c.drawCircle(50 * s, 54 * s, 10 * s, p)
            }
            STORAGE -> {
                stroke(5f)
                c.drawRoundRect(RectF(26 * s, 24 * s, 74 * s, 38 * s), 7 * s, 7 * s, p)
                c.drawRoundRect(RectF(26 * s, 43 * s, 74 * s, 57 * s), 7 * s, 7 * s, p)
                c.drawRoundRect(RectF(26 * s, 62 * s, 74 * s, 76 * s), 7 * s, 7 * s, p)
            }
            DISPLAY -> {
                stroke(5f)
                c.drawRoundRect(RectF(20 * s, 28 * s, 80 * s, 72 * s), 8 * s, 8 * s, p)
                c.drawLine(38 * s, 63 * s, 62 * s, 63 * s, p)
            }
            ROTATE -> {
                stroke(5f)
                c.drawArc(RectF(26 * s, 26 * s, 74 * s, 74 * s), -60f, 270f, false, p)
                p.style = Paint.Style.FILL
                path.reset()
                path.moveTo(20 * s, 28 * s); path.lineTo(38 * s, 32 * s); path.lineTo(25 * s, 46 * s); path.close()
                c.drawPath(path, p)
            }
            SHARE -> {
                stroke(4f)
                c.drawLine(30 * s, 50 * s, 68 * s, 30 * s, p)
                c.drawLine(30 * s, 50 * s, 68 * s, 70 * s, p)
                p.style = Paint.Style.FILL
                c.drawCircle(30 * s, 50 * s, 8 * s, p)
                c.drawCircle(68 * s, 30 * s, 8 * s, p)
                c.drawCircle(68 * s, 70 * s, 8 * s, p)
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
