package id.rekamlayar.app

import android.animation.ObjectAnimator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Pegas teredam ala iOS. Makin kecil [damping] (< 1), makin memantul. */
class Spring(private val damping: Float = 0.78f) : TimeInterpolator {
    override fun getInterpolation(input: Float): Float {
        if (input >= 1f) return 1f
        val decay = 6.5f
        val wd = decay / damping * sqrt(1f - damping * damping)
        return 1f - exp(-decay * input) * (cos(wd * input) + decay / wd * sin(wd * input))
    }
}

fun View.springTo(scale: Float, ms: Long = 460L, damping: Float = 0.55f) {
    animate().scaleX(scale).scaleY(scale).setStartDelay(0L).setDuration(ms).setInterpolator(Spring(damping)).start()
}

/** Tombol mengempis saat ditekan lalu memantul kembali; klik tetap jalan. */
fun View.pressBounce() {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.springTo(0.8f, 200L, 0.9f)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.springTo(1f)
        }
        false
    }
}

/** Isi lama memudar cepat, tanpa mewarisi jeda/pegas dari animasi sebelumnya. */
fun View.fadeOut(end: () -> Unit = {}) {
    animate().cancel()
    animate().alpha(0f).setStartDelay(0L).setDuration(100L).setInterpolator(LinearInterpolator())
        .withEndAction { end() }.start()
}

/** Isi panel muncul dari kabur + sedikit kecil (kabur hanya Android 12+). */
fun View.blurIn(delay: Long) {
    alpha = 0f
    scaleX = 0.9f
    scaleY = 0.9f
    animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(delay).setDuration(420L).setInterpolator(Spring(0.85f)).start()
    if (Build.VERSION.SDK_INT >= 31) {
        val max = 12f * resources.displayMetrics.density
        setRenderEffect(RenderEffect.createBlurEffect(max, max, Shader.TileMode.DECAL))
        ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = delay
            duration = 420L
            interpolator = Spring(0.85f)
            addUpdateListener {
                val r = max * (1f - it.animatedValue as Float)
                setRenderEffect(if (r > 0.5f) RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL) else null)
            }
            start()
        }
    }
}

/** Kedip pelan (dipakai saat dijeda, jadi tidak mengganggu FPS rekaman). */
fun View.breathe() {
    val a = ObjectAnimator.ofFloat(this, View.ALPHA, 1f, 0.35f).apply {
        duration = 900L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
    }
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = a.start()
        override fun onViewDetachedFromWindow(v: View) = a.cancel()
    })
    if (isAttachedToWindow) a.start()
}
