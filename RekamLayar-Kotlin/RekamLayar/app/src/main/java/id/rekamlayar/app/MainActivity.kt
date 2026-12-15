package id.rekamlayar.app

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { RekamTheme { App(this) } }
    }

    override fun onStart() {
        super.onStart()
        QuickPanel.refresh(this)
        BallService.sync(this)
    }
}

/**
 * Activity transparan: meminta izin rekam layar lalu menyerahkannya ke RecorderService.
 * Dipakai oleh tombol Mulai, tombol Tangkapan Layar, dan tombol di notifikasi.
 * extra "mode": rec | shot, extra "home": true = kembali ke layar utama setelah izin diberikan.
 */
class CaptureActivity : ComponentActivity() {
    private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode != RESULT_OK || data == null) RecorderBus.ballHold.value = false
        if (r.resultCode == RESULT_OK && data != null) {
            val shot = intent.getStringExtra("mode") == "shot"
            val home = intent.getBooleanExtra("home", false)
            val svc = Intent(this, RecorderService::class.java)
                .setAction(if (shot) RecorderService.ACTION_SHOT else RecorderService.ACTION_START)
                .putExtra(RecorderService.EXTRA_CODE, r.resultCode)
                .putExtra(RecorderService.EXTRA_DATA, data)
                .putExtra(RecorderService.EXTRA_DELAY, if (home) 1500L else 600L)
            ContextCompat.startForegroundService(this, svc)
            if (home) {
                startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            launcher.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
        }
    }
}
