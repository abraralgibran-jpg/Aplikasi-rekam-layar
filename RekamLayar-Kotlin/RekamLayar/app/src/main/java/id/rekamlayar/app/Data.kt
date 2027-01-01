package id.rekamlayar.app

import android.content.Context
import android.content.SharedPreferences
import android.hardware.display.DisplayManager
import android.net.Uri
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
    // mbps = bitrate setara H.264; bitrate dipakai penuh untuk HEVC maupun H.264 (bersih tanpa bintik/noise)
    Preset("uhd", "Ultra HD", "2k 60FPS", 1440, 28, 60),
    Preset("fhd", "FHD", "1080P 60FPS", 1080, 18, 60, "Sangat cocok untuk dibagikan di YouTube, IG, TikTok, dll."),
    Preset("hd", "HD", "720P 30FPS", 720, 10, 30),
    Preset("sd", "SD", "480P 30FPS", 480, 4, 30),
    Preset("umum", "Umum", "360P 20FPS", 360, 2, 20),
)
val AUDIO_OPTS = listOf(
    "device" to "Audio Perangkat", "mic" to "Mikrofon",
    "both" to "Mikrofon + Audio Perangkat", "none" to "Tanpa Suara",
)
val FPS_OPTS = listOf(0 to "Otomatis", 24 to "24", 30 to "30", 60 to "60")
val CODEC_OPTS = listOf(true to "HEVC / H.265 (hemat)", false to "H.264 (paling kompatibel)")
val ORIENT_OPTS = listOf("auto" to "Adaptif", "port" to "Potret", "land" to "Lanskap")
val ISLAND_POS = listOf("left" to "Kiri", "center" to "Tengah", "right" to "Kanan")
val ISLAND_SIZE = listOf("s" to "Kecil", "m" to "Sedang", "l" to "Besar")
val ISLAND_ALPHA = listOf(100, 75, 50, 30)
// semua warna cukup gelap supaya teks putih tetap terbaca
val ISLAND_COLOR = listOf(
    Triple("black", "Hitam", 0xFF000000.toInt()),
    Triple("gray", "Abu Tua", 0xFF2B2B2B.toInt()),
    Triple("blue", "Biru Tua", 0xFF0B2A5B.toInt()),
    Triple("green", "Hijau Tua", 0xFF0B3D2E.toInt()),
    Triple("purple", "Ungu Tua", 0xFF2A1A5E.toInt()),
    Triple("red", "Merah Tua", 0xFF5A1414.toInt()),
)

/** Penghubung Service <-> UI. */
/** Hasil rekaman yang baru disimpan: dipakai untuk ringkasan di Dynamic Island. */
data class Saved(val uri: Uri, val secs: Int, val bytes: Long)

object RecorderBus {
    val saved = MutableStateFlow<Saved?>(null)
    data class State(val recording: Boolean = false, val seconds: Int = 0, val paused: Boolean = false)

    val state = MutableStateFlow(State())
    val changes = MutableStateFlow(0) // naik 1 setiap ada file baru -> Koleksi dimuat ulang
    val islandChanged = MutableStateFlow(0) // naik 1 setiap pengaturan tampilan pulau berubah
    val ballHold = MutableStateFlow(false) // true: bola REC disembunyikan (menunggu izin / sedang merekam)
    @Volatile var ballX = -1 // posisi terakhir bola, dipakai bersama bola REC dan bola rekaman
    @Volatile var ballY = -1
}

data class Cfg(val w: Int, val h: Int, val dpi: Int, val fps: Int, val bitrate: Int)

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("rekam", Context.MODE_PRIVATE)

    init {
        // versi ini: pilihan HD 720p lama (sumber utama gambar pecah di layar Full HD+) dinaikkan sekali ke FHD
        if (!sp.getBoolean("mig_fhd", false)) {
            if (sp.getString("quality", "fhd") == "hd") sp.edit().putString("quality", "fhd").apply()
            sp.edit().putBoolean("mig_fhd", true).apply()
        }
    }
    init {
        // pil simpel: saat merekam tampil "REC + detik" (sekali, nyalakan pilihan "Tampilkan Saat Merekam")
        if (!sp.getBoolean("mig_pill2", false)) {
            sp.edit().putBoolean("islandShowRec", true).putBoolean("mig_pill2", true).apply()
        }
    }
    var quality by mutableStateOf(sp.getString("quality", "fhd") ?: "fhd")
        private set
    var audio by mutableStateOf(sp.getString("audio", "device") ?: "device")
        private set
    var orient by mutableStateOf(sp.getString("orient", "auto") ?: "auto")
        private set
    var ball by mutableStateOf(sp.getBoolean("ball", false))
        private set
    var notif by mutableStateOf(sp.getBoolean("notif", false))
        private set
    var cam by mutableStateOf(sp.getBoolean("cam", false))
        private set
    var islandPos by mutableStateOf(sp.getString("islandPos", "center") ?: "center")
        private set
    var islandSize by mutableStateOf(sp.getString("islandSize", "m") ?: "m")
        private set
    var islandTop by mutableIntStateOf(sp.getInt("islandTop", 4)) // jarak dari tepi atas, dp
        private set
    var islandAlpha by mutableIntStateOf(sp.getInt("islandAlpha", 100)) // transparansi pil REC, persen
        private set
    var islandColor by mutableStateOf(sp.getString("islandColor", "black") ?: "black")
        private set
    var islandShowRec by mutableStateOf(sp.getBoolean("islandShowRec", true)) // pil terlihat (dan terekam) saat merekam
        private set
    var islandIdle by mutableStateOf(sp.getBoolean("islandIdle", true)) // pil terlihat saat tidak merekam
        private set
    var islandAnim by mutableStateOf(sp.getBoolean("islandAnim", true))
    var islandStyle by mutableIntStateOf(sp.getInt("islandStyle", 0)) // gaya pulau: 0 Simpel, 1 Lengkap

    /** Nama untuk rekaman berikutnya (kosong = nama otomatis tanggal + nomor). Dipakai sekali lalu dikosongkan. */
    var nextName by mutableStateOf(sp.getString("nextName", "") ?: "")
    fun saveNextName(v: String) { nextName = v; sp.edit().putString("nextName", v).apply() }

    // ---- pengaturan lanjutan Dynamic Island
    var islandPillW by mutableIntStateOf(sp.getInt("islandPillW", 172)) // panjang pil (dp)
    var islandCardW by mutableIntStateOf(sp.getInt("islandCardW", 360)) // lebar kartu (dp)
    var islandFace by mutableStateOf(sp.getBoolean("islandFace", false)) // wajah (kamera depan) di kartu
    var islandTile by mutableStateOf(sp.getBoolean("islandTile", false)) // kotak info kualitas di kartu
    var islandPillTime by mutableStateOf(sp.getBoolean("islandPillTime", true))
    var islandPillMic by mutableStateOf(sp.getBoolean("islandPillMic", true))
    var islandPillCam by mutableStateOf(sp.getBoolean("islandPillCam", true))
    var islandRecBtns by mutableStateOf(sp.getString("islandRecBtns", "") ?: "") // tombol pilihan saat merekam
    var islandIdleBtns by mutableStateOf(sp.getString("islandIdleBtns", "") ?: "") // tombol pilihan saat siap

    // ---- Overlay Kamera (facecam)
    var camShape by mutableStateOf(sp.getString("camShape", "circle") ?: "circle") // circle, square, custom
    var camRadius by mutableIntStateOf(sp.getInt("camRadius", 50)) // sudut 0..50 persen (untuk "custom")
        private set

    /** Kelengkungan sudut jendela kamera dalam persen sisi (50 = bulat penuh). */
    val camRadiusPct: Int get() = when (camShape) {
        "circle" -> 50
        "square" -> 8
        else -> camRadius.coerceIn(0, 50)
    }
    var islandColorCustom by mutableIntStateOf(sp.getInt("islandColorCustom", 0xFF1E1E1E.toInt()))
        private set
    var islandScaleCustom by mutableIntStateOf(sp.getInt("islandScaleCustom", 100)) // persen, 60..160
        private set
    var islandX by mutableIntStateOf(sp.getInt("islandX", 0)) // geser horizontal dari posisi pilihan, dp
        private set
    var hevc by mutableStateOf(sp.getBoolean("hevc", true))
        private set
    var fpsOv by mutableIntStateOf(sp.getInt("fpsOv", 0)) // 0 = ikut pilihan kualitas
        private set
    var name by mutableStateOf(sp.getString("name", "") ?: "")
        private set
    var cRes by mutableIntStateOf(sp.getInt("cRes", 720))
        private set
    var cFps by mutableIntStateOf(sp.getInt("cFps", 30))
        private set
    var cMbps by mutableIntStateOf(sp.getInt("cMbps", 8))
        private set

    val qualityLabel: String get() = PRESETS.firstOrNull { it.key == quality }?.label ?: "Kustom"
    val audioLabel: String get() = AUDIO_OPTS.firstOrNull { it.first == audio }?.second ?: audio
    val fpsLabel: String get() = if (fpsOv == 0) "Otomatis" else "$fpsOv FPS"
    val codecLabel: String get() = if (hevc) "HEVC (hemat)" else "H.264"
    val islandScale: Float get() = when (islandSize) { "s" -> 0.85f; "l" -> 1.25f; "custom" -> islandScaleCustom / 100f; else -> 1f }
    val islandPosLabel: String get() = ISLAND_POS.firstOrNull { it.first == islandPos }?.second ?: islandPos
    val islandColorInt: Int get() = if (islandColor == "custom") islandColorCustom else (ISLAND_COLOR.firstOrNull { it.first == islandColor } ?: ISLAND_COLOR[0]).third
    val islandColorLabel: String get() = if (islandColor == "custom") "Kustom" else (ISLAND_COLOR.firstOrNull { it.first == islandColor } ?: ISLAND_COLOR[0]).second
    val islandSizeLabel: String get() = if (islandSize == "custom") "Kustom ($islandScaleCustom%)" else ISLAND_SIZE.firstOrNull { it.first == islandSize }?.second ?: islandSize
    val orientLabel: String get() = ORIENT_OPTS.firstOrNull { it.first == orient }?.second ?: orient

    fun saveQuality(v: String) { quality = v; sp.edit().putString("quality", v).apply() }
    fun saveAudio(v: String) { audio = v; sp.edit().putString("audio", v).apply() }
    fun saveOrient(v: String) { orient = v; sp.edit().putString("orient", v).apply() }
    fun saveFps(v: Int) { fpsOv = v; sp.edit().putInt("fpsOv", v).apply() }
    fun saveName(v: String) { name = v.trim(); sp.edit().putString("name", v.trim()).apply() }
    fun saveHevc(v: Boolean) { hevc = v; sp.edit().putBoolean("hevc", v).apply() }
    fun saveBall(v: Boolean) { ball = v; sp.edit().putBoolean("ball", v).apply() }
    fun saveNotif(v: Boolean) { notif = v; sp.edit().putBoolean("notif", v).apply() }
    fun saveCam(v: Boolean) { cam = v; sp.edit().putBoolean("cam", v).apply() }
    val camX: Int get() = sp.getInt("camX", -1)
    val camY: Int get() = sp.getInt("camY", -1)
    val camSize: Int get() = sp.getInt("camSize", 1)
    fun saveCamPos(x: Int, y: Int) { sp.edit().putInt("camX", x).putInt("camY", y).apply() }
    fun saveCamSize(i: Int) { sp.edit().putInt("camSize", i).apply() }
    fun saveIslandPos(v: String) { islandPos = v; sp.edit().putString("islandPos", v).apply(); RecorderBus.islandChanged.value += 1 }
    fun saveIslandSize(v: String) { islandSize = v; sp.edit().putString("islandSize", v).apply(); RecorderBus.islandChanged.value += 1 }
    fun saveIslandTop(v: Int) { islandTop = v; sp.edit().putInt("islandTop", v).apply(); RecorderBus.islandChanged.value += 1 }
    fun saveIslandAlpha(v: Int) { islandAlpha = v; sp.edit().putInt("islandAlpha", v).apply(); RecorderBus.islandChanged.value += 1 }
    fun saveIslandColorCustom(argb: Int) { islandColorCustom = argb; islandColor = "custom"; sp.edit().putInt("islandColorCustom", argb).putString("islandColor", "custom").apply(); RecorderBus.islandChanged.value += 1 }
    fun saveIslandScaleCustom(pct: Int) { islandScaleCustom = pct; islandSize = "custom"; sp.edit().putInt("islandScaleCustom", pct).putString("islandSize", "custom").apply(); RecorderBus.islandChanged.value += 1 }
    /** Posisi hasil geser pil: tengah + geser horizontal + jarak dari atas. */
    fun saveIslandPlacement(xDp: Int, topDp: Int) {
        islandPos = "center"; islandX = xDp.coerceIn(-200, 200); islandTop = topDp.coerceIn(0, 400)
        sp.edit().putString("islandPos", "center").putInt("islandX", islandX).putInt("islandTop", islandTop).apply()
        RecorderBus.islandChanged.value += 1
    }
    fun saveIslandX(v: Int) { islandX = v; sp.edit().putInt("islandX", v).apply(); RecorderBus.islandChanged.value += 1 }
    fun resetIsland() {
        islandPos = "center"; islandSize = "m"; islandTop = 4; islandAlpha = 100; islandColor = "black"; islandX = 0
        islandColorCustom = 0xFF1E1E1E.toInt(); islandScaleCustom = 100
        sp.edit().remove("islandPos").remove("islandSize").remove("islandTop").remove("islandAlpha").remove("islandColor")
            .remove("islandX").remove("islandColorCustom").remove("islandScaleCustom").apply()
        RecorderBus.islandChanged.value += 1
    }
    fun saveIslandColor(v: String) { islandColor = v; sp.edit().putString("islandColor", v).apply(); RecorderBus.islandChanged.value += 1 }
    fun saveIslandShowRec(v: Boolean) { islandShowRec = v; sp.edit().putBoolean("islandShowRec", v).apply(); RecorderBus.islandChanged.value += 1 }
    fun saveIslandIdle(v: Boolean) { islandIdle = v; sp.edit().putBoolean("islandIdle", v).apply(); RecorderBus.islandChanged.value += 1 }
    private fun islandBump() { RecorderBus.islandChanged.value += 1 }
    fun saveIslandPillW(v: Int) { islandPillW = v; sp.edit().putInt("islandPillW", v).apply(); islandBump() }
    fun saveIslandCardW(v: Int) { islandCardW = v; sp.edit().putInt("islandCardW", v).apply(); islandBump() }
    fun saveIslandFace(v: Boolean) { islandFace = v; sp.edit().putBoolean("islandFace", v).apply(); islandBump() }
    fun saveIslandTile(v: Boolean) { islandTile = v; sp.edit().putBoolean("islandTile", v).apply(); islandBump() }
    fun saveIslandPillFlag(key: String, v: Boolean) {
        when (key) {
            "time" -> islandPillTime = v
            "mic" -> islandPillMic = v
            else -> islandPillCam = v
        }
        sp.edit().putBoolean("islandPill" + key.replaceFirstChar { it.uppercase() }, v).apply()
        islandBump()
    }

    /** Tombol pilihan saat merekam (Stop dan Lanjut selalu ada): mic, dev, draw, move. */
    fun recOpt(): Set<String> = when {
        islandRecBtns.isBlank() -> if (islandStyle == 1) setOf("mic", "dev", "draw", "move") else setOf("mic", "draw")
        else -> islandRecBtns.split(",").toSet()
    }

    /** Tombol pilihan saat siap merekam (Rekam selalu ada): shot, cam, move, open, off. */
    fun idleOpt(): Set<String> = when {
        islandIdleBtns.isBlank() -> if (islandStyle == 1) setOf("shot", "cam", "move", "open", "off") else setOf("shot", "cam", "off")
        else -> islandIdleBtns.split(",").toSet()
    }

    fun saveRecOpt(key: String, on: Boolean) {
        val s = recOpt().toMutableSet()
        if (on) s.add(key) else s.remove(key)
        islandRecBtns = listOf("mic", "dev", "draw", "move").filter { it in s }.joinToString(",").ifEmpty { "-" }
        sp.edit().putString("islandRecBtns", islandRecBtns).apply()
        islandBump()
    }

    fun saveIdleOpt(key: String, on: Boolean) {
        val s = idleOpt().toMutableSet()
        if (on) s.add(key) else s.remove(key)
        islandIdleBtns = listOf("shot", "cam", "move", "open", "off").filter { it in s }.joinToString(",").ifEmpty { "-" }
        sp.edit().putString("islandIdleBtns", islandIdleBtns).apply()
        islandBump()
    }

    fun resetIslandFeatures() {
        islandRecBtns = ""; islandIdleBtns = ""
        islandPillTime = true; islandPillMic = true; islandPillCam = true
        islandFace = false; islandTile = false
        sp.edit().remove("islandRecBtns").remove("islandIdleBtns").putBoolean("islandPillTime", true)
            .putBoolean("islandPillMic", true).putBoolean("islandPillCam", true)
            .putBoolean("islandFace", false).putBoolean("islandTile", false).apply()
        islandBump()
    }

    fun saveCamShape(v: String) { camShape = v; sp.edit().putString("camShape", v).apply() }
    fun saveCamRadius(v: Int) {
        camRadius = v
        camShape = "custom"
        sp.edit().putInt("camRadius", v).putString("camShape", "custom").apply()
    }

    fun saveIslandStyle(v: Int) { islandStyle = v; sp.edit().putInt("islandStyle", v).apply(); RecorderBus.islandChanged.value += 1 }
    fun saveIslandAnim(v: Boolean) { islandAnim = v; sp.edit().putBoolean("islandAnim", v).apply(); RecorderBus.islandChanged.value += 1 }

    // kamera dan bola bisa diubah dari panel pulau (di servis): samakan tampilan aplikasi
    private val spListener = SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
        if (k == "cam") cam = sp.getBoolean("cam", false)
        if (k == "ball") ball = sp.getBoolean("ball", false)
    }

    init { sp.registerOnSharedPreferenceChangeListener(spListener) }
    fun setCustom(res: Int, fps: Int, mbps: Int) {
        cRes = res; cFps = fps; cMbps = mbps
        sp.edit().putInt("cRes", res).putInt("cFps", fps).putInt("cMbps", mbps).apply()
    }

    /** Ukuran video yang diminta. Sisi pendek persis sesuai kualitas (HD = 720); penyesuaian ke syarat encoder dilakukan di ScreenEngine. */
    fun cfg(ctx: Context): Cfg {
        val pr = PRESETS.firstOrNull { it.key == quality }
        val shortSide = pr?.shortSide ?: cRes
        val fps = if (fpsOv > 0) fpsOv else (pr?.fps ?: cFps)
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
        val a = max(2, t / 2 * 2)
        val b = max(2, (sMax.toLong() * t / sMin).toInt() / 2 * 2)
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
