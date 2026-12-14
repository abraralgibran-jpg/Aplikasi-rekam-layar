package id.rekamlayar.app

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Environment
import android.os.StatFs
import android.util.DisplayMetrics
import android.view.Display
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** Pilihan kualitas, sama persis dengan di aplikasi acuan. */
data class Preset(
    val key: String, val label: String, val spec: String,
    val shortSide: Int, val mbps: Int, val fps: Int, val note: String? = null,
)

val PRESETS = listOf(
    Preset("uhd", "Ultra HD", "2k 16Mbps 60FPS", 1440, 16, 60),
    Preset("fhd", "FHD", "1080P 12Mbps 60FPS", 1080, 12, 60, "Sangat cocok untuk dibagikan di YouTube, IG, TikTok, dll."),
    Preset("hd", "HD", "720P 8Mbps 30FPS", 720, 8, 30),
    Preset("sd", "SD", "480P 2Mbps 30FPS", 480, 2, 30),
    Preset("umum", "Umum", "360P 2Mbps 20FPS", 360, 2, 20),
)
val AUDIO_OPTS = listOf(
    "device" to "Audio Perangkat", "mic" to "Mikrofon",
    "both" to "Mikrofon + Audio Perangkat", "none" to "Tanpa Suara",
)
val ORIENT_OPTS = listOf("auto" to "Adaptif", "port" to "Potret", "land" to "Lanskap")

/** Penghubung Service <-> UI. */
object RecorderBus {
    data class State(val recording: Boolean = false, val seconds: Int = 0)

    val state = MutableStateFlow(State())
    val changes = MutableStateFlow(0) // naik 1 setiap ada file baru -> Koleksi dimuat ulang
}

data class Cfg(val w: Int, val h: Int, val dpi: Int, val fps: Int, val bitrate: Int)

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("rekam", Context.MODE_PRIVATE)

    var quality by mutableStateOf(sp.getString("quality", "hd") ?: "hd")
        private set
    var audio by mutableStateOf(sp.getString("audio", "device") ?: "device")
        private set
    var orient by mutableStateOf(sp.getString("orient", "auto") ?: "auto")
        private set
    var ball by mutableStateOf(sp.getBoolean("ball", false))
        private set
    var notif by mutableStateOf(sp.getBoolean("notif", false))
        private set
    var cRes by mutableIntStateOf(sp.getInt("cRes", 720))
        private set
    var cFps by mutableIntStateOf(sp.getInt("cFps", 30))
        private set
    var cMbps by mutableIntStateOf(sp.getInt("cMbps", 8))
        private set

    val qualityLabel: String
        get() = PRESETS.firstOrNull { it.key == quality }?.label ?: "Kustom"
    val audioLabel: String
        get() = AUDIO_OPTS.firstOrNull { it.first == audio }?.second ?: audio
    val orientLabel: String
        get() = ORIENT_OPTS.firstOrNull { it.first == orient }?.second ?: orient

    fun updateQuality(v: String) {
        quality = v
        sp.edit().putString("quality", v).apply()
    }

    fun updateAudio(v: String) {
        audio = v
        sp.edit().putString("audio", v).apply()
    }

    fun updateOrient(v: String) {
        orient = v
        sp.edit().putString("orient", v).apply()
    }

    fun updateBall(v: Boolean) {
        ball = v
        sp.edit().putBoolean("ball", v).apply()
    }

    fun updateNotif(v: Boolean) {
        notif = v
        sp.edit().putBoolean("notif", v).apply()
    }

    fun setCustom(res: Int, fps: Int, mbps: Int) {
        cRes = res
        cFps = fps
        cMbps = mbps
        sp.edit().putInt("cRes", res).putInt("cFps", fps).putInt("cMbps", mbps).apply()
    }

    /** Ukuran video akhir. Sisi pendek mengikuti kualitas, dibulatkan ke kelipatan 16 supaya encoder aman. */
    fun cfg(ctx: Context): Cfg {
        val pr = PRESETS.firstOrNull { it.key == quality }
        val shortSide = pr?.shortSide ?: cRes
        val fps = pr?.fps ?: cFps
        val mbps = pr?.mbps ?: cMbps
        val dm = displayMetrics(ctx)
        val sMin = min(dm.widthPixels, dm.heightPixels)
        val sMax = max(dm.widthPixels, dm.heightPixels)
        val land = when (orient) {
            "port" -> false
            "land" -> true
            else -> dm.widthPixels > dm.heightPixels
        }
        val t = min(shortSide, sMin)
        val a = max(16, t / 16 * 16)
        val b = max(16, (sMax.toLong() * t / sMin).toInt() / 16 * 16)
        val bitrate = mbps * 1_000_000
        return if (land) Cfg(b, a, dm.densityDpi, fps, bitrate) else Cfg(a, b, dm.densityDpi, fps, bitrate)
    }
}

@Suppress("DEPRECATION")
fun displayMetrics(ctx: Context): DisplayMetrics {
    val dm = DisplayMetrics()
    ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(dm)
    return dm
}

/** (ruang kosong, total) dalam byte. */
@Suppress("DEPRECATION")
fun storage(): Pair<Long, Long> {
    val s = StatFs(Environment.getExternalStorageDirectory().path)
    return s.availableBytes to s.totalBytes
}

fun mmss(s: Int): String = "%02d:%02d".format(s / 60, s % 60)
fun hms(s: Long): String = "%02d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60)
fun gb(b: Long): String = "%.1fG".format(Locale.US, b / 1e9)
fun dayText(sec: Long): String = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(sec * 1000))
fun sizeText(b: Long): String {
    val mb = b / 1_000_000.0
    return when {
        mb >= 1000 -> "%.2f GB".format(Locale.US, mb / 1000)
        mb >= 100 -> "%.0f MB".format(Locale.US, mb)
        mb >= 10 -> "%.1f MB".format(Locale.US, mb)
        else -> "%.2f MB".format(Locale.US, mb)
    }
}
