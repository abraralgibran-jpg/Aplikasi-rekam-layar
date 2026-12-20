package id.rekamlayar.app

import android.content.Context
import android.graphics.Outline
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlin.math.abs

/** Jembatan: gambar terbaru dari jendela kamera depan (dipakai kartu Dynamic Island untuk menampilkan wajah). */
object CamBridge {
    @Volatile var preview: PreviewView? = null

    /** Cuplikan wajah sekarang (hanya dari thread utama), atau null kalau kamera tidak aktif. */
    fun snapshot(): android.graphics.Bitmap? = runCatching { preview?.bitmap }.getOrNull()
}

/** Pemilik siklus hidup sederhana, karena CameraX dipakai dari Service (bukan Activity). */
private class CamOwner : LifecycleOwner {
    private val reg = LifecycleRegistry(this)
    private var started = false
    override val lifecycle: Lifecycle get() = reg

    fun start() {
        started = true
        reg.currentState = Lifecycle.State.STARTED
    }

    fun end() {
        if (started) reg.currentState = Lifecycle.State.DESTROYED
        started = false
    }
}

/**
 * Kamera depan (facecam): jendela bulat kecil di atas layar, bisa digeser. Ketuk = ganti ukuran (kecil, sedang, besar).
 * Jendela ini SENGAJA ikut terekam (itu gunanya facecam). Hanya tampil saat merekam.
 * Butuh izin "tampil di atas aplikasi lain" dan izin kamera.
 */
class CamOverlay(private val ctx: Context, private val p: Prefs) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val d = ctx.resources.displayMetrics.density
    private val owner = CamOwner()
    private val sizes = intArrayOf(96, 128, 168)
    private var sizeIdx = 1
    private var box: FrameLayout? = null
    private var provider: ProcessCameraProvider? = null
    private var closed = false

    private fun dp(x: Int) = (x * d).toInt()

    fun show() {
        sizeIdx = p.camSize.coerceIn(0, sizes.size - 1)
        val side = dp(sizes[sizeIdx])
        val dm = ctx.resources.displayMetrics

        val preview = PreviewView(ctx).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        val pct = p.camRadiusPct
        val frame = FrameLayout(ctx).apply {
            setBackgroundColor(0xFF000000.toInt())
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) {
                    o.setRoundRect(0, 0, v.width, v.height, v.width * pct / 100f)
                }
            }
        }
        frame.addView(preview, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val lp = WindowManager.LayoutParams(
            side, side,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (if (p.camX >= 0) p.camX else dm.widthPixels - side - dp(16)).coerceIn(0, maxOf(0, dm.widthPixels - side))
            y = (if (p.camY >= 0) p.camY else dp(120)).coerceIn(0, maxOf(0, dm.heightPixels - side))
        }

        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        var moved = false
        frame.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX
                    sy = e.rawY
                    ox = lp.x
                    oy = lp.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx
                    val dy = e.rawY - sy
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                    if (moved) {
                        lp.x = (ox + dx).toInt()
                        lp.y = (oy + dy).toInt()
                        runCatching { wm.updateViewLayout(frame, lp) }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        p.saveCamPos(lp.x, lp.y)
                    } else {
                        sizeIdx = (sizeIdx + 1) % sizes.size
                        lp.width = dp(sizes[sizeIdx])
                        lp.height = lp.width
                        runCatching { wm.updateViewLayout(frame, lp) }
                        p.saveCamSize(sizeIdx)
                    }
                }
            }
            true
        }

        if (runCatching { wm.addView(frame, lp) }.isFailure) return
        box = frame
        CamBridge.preview = preview
        owner.start()

        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            if (closed) return@addListener
            runCatching {
                val prov = future.get()
                provider = prov
                val pre = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                prov.unbindAll()
                prov.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, pre)
            }.onFailure {
                Toast.makeText(ctx, "Kamera depan tidak bisa dibuka", Toast.LENGTH_SHORT).show()
                hide()
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun hide() {
        closed = true
        CamBridge.preview = null
        runCatching { provider?.unbindAll() }
        owner.end()
        box?.let { runCatching { wm.removeView(it) } }
        box = null
    }
}
