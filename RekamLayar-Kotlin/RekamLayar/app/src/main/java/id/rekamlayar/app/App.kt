package id.rekamlayar.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

private fun notifGranted(act: ComponentActivity): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        act.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

@Composable
fun App(act: ComponentActivity) {
    val p = remember { Prefs(act) }
    val rs by RecorderBus.state.collectAsState()
    val changes by RecorderBus.changes.collectAsState()
    var tab by rememberSaveable { mutableStateOf(1) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var custom by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<Item?>(null) }
    var notifOn by remember { mutableStateOf(p.notif && notifGranted(act)) }

    fun toast(m: String) {
        Toast.makeText(act, m, Toast.LENGTH_SHORT).show()
    }

    fun capture(mode: String) {
        act.startActivity(
            Intent(act, CaptureActivity::class.java).putExtra("mode", mode).putExtra("home", true),
        )
    }

    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) toast("Izin mikrofon ditolak, merekam tanpa suara")
        capture("rec")
    }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) {
            p.saveNotif(true)
            notifOn = true
            QuickPanel.show(act)
        } else {
            toast("Izin notifikasi ditolak")
        }
    }

    fun requestStart() {
        val needMic = p.audio != "none" &&
            act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        if (needMic) micPerm.launch(Manifest.permission.RECORD_AUDIO) else capture("rec")
    }

    fun stopRecording() {
        act.startService(Intent(act, RecorderService::class.java).setAction(RecorderService.ACTION_STOP))
    }

    fun toggleNotif() {
        if (notifOn) {
            p.saveNotif(false)
            notifOn = false
            QuickPanel.hide(act)
        } else if (notifGranted(act)) {
            p.saveNotif(true)
            notifOn = true
            QuickPanel.show(act)
        } else {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun toggleBall(on: Boolean) {
        if (on && !android.provider.Settings.canDrawOverlays(act)) {
            act.startActivity(
                Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + act.packageName),
                ),
            )
            toast("Izinkan \"Tampil di atas aplikasi lain\", lalu aktifkan lagi")
        } else {
            p.saveBall(on)
            if (on) BallService.start(act) else BallService.stop(act)
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(pal.bg).statusBarsPadding()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> CollectionScreen(changes, { toast(it) }) { player = it }
                1 -> RecordScreen(
                    p = p, rs = rs,
                    onOpen = { sheet = it },
                    onBall = { toggleBall(it) },
                    onStart = { requestStart() },
                    onStop = { stopRecording() },
                    onShot = { capture("shot") },
                    onSoon = { toast("$it: segera hadir") },
                )
                else -> SettingsScreen(
                    p = p, notifOn = notifOn,
                    onNotif = { toggleNotif() },
                    onOpen = { sheet = it },
                    onHelp = { help = true },
                )
            }
        }
        NavBar(tab) { tab = it }
    }
    player?.let {
        if (it.kind == Kind.IMAGE) ImageViewerScreen(it) { player = null }
        else PlayerScreen(it) { player = null }
    }
    }

    sheet?.let { k ->
        PickSheet(k, p, onClose = { sheet = null }, onCustom = { sheet = null; custom = true })
    }
    if (custom) CustomDialog(p) { custom = false }
    if (help) HelpDialog { help = false }
}
