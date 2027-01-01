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
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp

private fun notifGranted(act: ComponentActivity): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        act.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

@Composable
fun App(act: ComponentActivity) {
    val p = remember { Prefs(act) }
    val rs by RecorderBus.state.collectAsState()
    val changes by RecorderBus.changes.collectAsState()
    // 0 Video, 1 Edit, 2 (+) Rekam = menu (bukan tab), 3 Profil, 4 Setting
    var tab by rememberSaveable { mutableStateOf(0) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var island by remember { mutableStateOf(false) } // halaman pengaturan Dynamic Island
    var islandFeat by remember { mutableStateOf(false) } // halaman fitur Dynamic Island
    var camPage by remember { mutableStateOf(false) } // halaman Overlay Kamera
    var custom by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<Item?>(null) }
    var editing by remember { mutableStateOf<Item?>(null) }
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

    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) {
            p.saveCam(true)
            toast("Kamera aktif untuk rekaman berikutnya")
        } else {
            toast("Izin kamera ditolak")
        }
    }

    fun toggleCam() {
        if (p.cam) {
            p.saveCam(false)
            toast("Kamera dimatikan")
        } else if (!android.provider.Settings.canDrawOverlays(act)) {
            act.startActivity(
                Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + act.packageName),
                ),
            )
            toast("Izinkan \"Tampil di atas aplikasi lain\", lalu aktifkan lagi")
        } else if (act.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            camPerm.launch(Manifest.permission.CAMERA)
        } else {
            p.saveCam(true)
            toast("Kamera aktif untuk rekaman berikutnya")
        }
    }

    val navInset = 96.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val backdrop = rememberGraphicsLayer()
    BackHandler(enabled = menuOpen) { menuOpen = false }
    BackHandler(enabled = camPage && !menuOpen) { camPage = false }
    BackHandler(enabled = islandFeat && !camPage && !menuOpen) { islandFeat = false }
    BackHandler(enabled = island && !islandFeat && !camPage && !menuOpen) { island = false }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBackdrop provides backdrop, LocalNavInset provides navInset) {
            // isi layar direkam ke "backdrop" supaya kaca bisa memburamkan apa yang ada di belakangnya
            Box(Modifier.fillMaxSize().recordBackdrop(backdrop).background(pal.bg).statusBarsPadding()) {
                when (tab) {
                    0 -> CollectionScreen(changes, { toast(it) }) { player = it }
                    1 -> EditScreen(changes, { toast(it) }) { editing = it }
                    3 -> ProfileScreen(p, changes)
                    else -> if (camPage) {
                        CameraOverlayScreen(p, onBack = { camPage = false }, onToggleCam = { toggleCam() })
                    } else if (islandFeat) {
                        IslandFeaturesScreen(p, onBack = { islandFeat = false })
                    } else if (island) {
                        IslandSettingsScreen(
                            p, onBack = { island = false }, onBall = { toggleBall(it) },
                            onOpen = { if (it == "ifeat") islandFeat = true else sheet = it },
                        )
                    } else {
                        SettingsScreen(
                            p = p, notifOn = notifOn,
                            onNotif = { toggleNotif() },
                            onOpen = {
                                when (it) {
                                    "island" -> island = true
                                    "camera" -> camPage = true
                                    else -> sheet = it
                                }
                            },
                            onHelp = { help = true },
                        )
                    }
                }
            }

            AnimatedVisibility(visible = menuOpen, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f)).clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                    ) { menuOpen = false },
                )
            }
            AnimatedVisibility(
                visible = menuOpen,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navInset),
                enter = fadeIn() + slideInVertically { it / 4 } + scaleIn(initialScale = 0.92f),
                exit = fadeOut() + slideOutVertically { it / 4 } + scaleOut(targetScale = 0.92f),
            ) {
                RecordMenu(
                    p = p, rs = rs,
                    onCustom = { menuOpen = false; custom = true },
                    onBall = { toggleBall(it) },
                    onStart = { menuOpen = false; requestStart() },
                    onStop = { menuOpen = false; stopRecording() },
                    onShot = { menuOpen = false; capture("shot") },
                    onSoon = { toast("Saat merekam, ketuk pulau lalu pilih ikon kuas") },
                    onCam = { toggleCam() },
                )
            }

            Box(Modifier.align(Alignment.BottomCenter)) {
                GlassNavBar(
                    tab = tab, recording = rs.recording, menuOpen = menuOpen,
                    onTab = { menuOpen = false; island = false; tab = it },
                    onPlus = { menuOpen = !menuOpen },
                )
            }
        }
        player?.let {
            if (it.kind == Kind.IMAGE) ImageViewerScreen(it) { player = null }
            else PlayerScreen(it) { player = null }
        }
        editing?.let { EditorScreen(it, { s -> toast(s) }) { editing = null } }
    }

    sheet?.let { k ->
        PickSheet(k, p, onClose = { sheet = null }, onCustom = { sheet = null; custom = true })
    }
    if (custom) CustomDialog(p) { custom = false }
    if (help) HelpDialog { help = false }
    InfoPopups()
}
