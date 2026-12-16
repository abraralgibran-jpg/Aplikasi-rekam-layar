package id.rekamlayar.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Setelah HP menyala lagi: pasang ulang Pulau Mengambang dan Panel Notifikasi kalau pengaturannya aktif. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent?) {
        if (i?.action != Intent.ACTION_BOOT_COMPLETED) return
        runCatching { QuickPanel.refresh(ctx) }
        runCatching { BallService.sync(ctx) }
    }
}
