package id.rekamlayar.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val REPO = "abraralgibran-jpg/Aplikasi-rekam-layar"
private const val RELEASES = "https://github.com/$REPO/releases/"
private const val UPDATE_URL = "${RELEASES}latest/download/update.json"
private const val INFO_URL = "https://raw.githubusercontent.com/$REPO/main/info.json"

/** Versi baru yang tersedia di GitHub Releases. */
data class Update(val name: String, val notes: String, val apk: String, val date: String = "", val size: Long = 0)

data class Link(val name: String, val url: String)

/** Isi info.json: bisa diubah langsung di GitHub tanpa build ulang. */
data class Info(
    val channelUrl: String = "https://whatsapp.com/channel/0029VbB3XuUBA1f6O4yacS30",
    val channelTitle: String = "Ikuti Saluran WhatsApp Kami!",
    val channelText: String = "Dapatkan update terbaru seputar Reko langsung di WhatsApp!",
    val newsTitle: String = "",
    val newsText: String = "",
    val newsPerDay: Int = 3, // "sehari" di info.json, 1..3
    val links: List<Link> = listOf(Link("GitHub", "https://github.com/$REPO")),
)

object Updater {
    private fun connect(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 30_000
        return c
    }

    /** null = berkasnya belum ada (404). Gagal lain (mis. tanpa internet) melempar error. */
    private fun get(url: String): String? {
        val c = connect(url)
        try {
            if (c.responseCode == 404) return null
            check(c.responseCode == 200) { "HTTP " + c.responseCode }
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun versionName(ctx: Context): String =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"

    /** Versi yang lebih baru, atau null kalau sudah paling baru. Panggil di luar utas utama. */
    fun newVersion(ctx: Context): Update? {
        val j = JSONObject(get(UPDATE_URL) ?: return null)
        val installed = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode
        if (j.getLong("versionCode") <= installed) return null
        val apk = j.getString("apk")
        if (!apk.startsWith(RELEASES)) return null // hanya unduh dari rilis repo sendiri
        return Update(j.getString("versionName"), j.optString("catatan"), apk, j.optString("tanggal"), j.optLong("ukuran"))
    }

    /** null kalau GitHub tidak bisa dihubungi. Panggil di luar utas utama. */
    fun info(): Info? {
        val text = runCatching { get(INFO_URL) }.getOrElse { return null }
        // info.json belum ada atau salah ketik: pakai isi bawaan
        return runCatching { parse(JSONObject(text ?: "{}")) }.getOrDefault(Info())
    }

    private fun parse(j: JSONObject): Info {
        val d = Info()
        val s = j.optJSONObject("saluran")
        val n = j.optJSONObject("pengumuman")
        val t = j.optJSONArray("tautan")
        val links = if (t == null) d.links else List(t.length()) { t.optJSONObject(it) }
            .mapNotNull { o -> o?.let { Link(it.optString("nama"), it.optString("link")) } }
            .filter { it.name.isNotBlank() && it.url.startsWith("https://") }
        return Info(
            channelUrl = s?.optString("link", d.channelUrl) ?: d.channelUrl,
            channelTitle = s?.optString("judul", d.channelTitle) ?: d.channelTitle,
            channelText = s?.optString("pesan", d.channelText) ?: d.channelText,
            newsTitle = n?.optString("judul") ?: "",
            newsText = n?.optString("pesan") ?: "",
            newsPerDay = (n?.optInt("sehari", 3) ?: 3).coerceIn(1, 3),
            links = links,
        )
    }

    /** Unduh APK ke sesi pemasang, lalu Android meminta konfirmasi pemasangan. */
    fun install(ctx: Context, apk: String, progress: (Int) -> Unit) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                val c = connect(apk)
                try {
                    check(c.responseCode == 200) { "HTTP " + c.responseCode }
                    val total = c.contentLengthLong
                    var done = 0L
                    session.openWrite("reko.apk", 0, -1).use { out ->
                        c.inputStream.use { input ->
                            val buf = ByteArray(64 * 1024)
                            var last = -1
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                val pct = if (total > 0) (done * 100 / total).toInt() else 0
                                if (pct != last) {
                                    last = pct
                                    progress(pct)
                                }
                            }
                        }
                        session.fsync(out)
                    }
                    check(total <= 0 || done == total) { "Unduhan terputus" }
                } finally {
                    c.disconnect()
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val result = PendingIntent.getBroadcast(ctx, id, Intent(ctx, InstallReceiver::class.java), flags)
                session.commit(result.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }
}

/** Menerima status pemasangan dari Android. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val ask = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                ctx.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> {}
            else -> Toast.makeText(ctx, "Pembaruan gagal dipasang", Toast.LENGTH_LONG).show()
        }
    }
}
