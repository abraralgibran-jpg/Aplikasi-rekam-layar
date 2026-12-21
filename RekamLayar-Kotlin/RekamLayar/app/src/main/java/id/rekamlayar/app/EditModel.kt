package id.rekamlayar.app

import android.net.Uri

/**
 * Semua pengaturan edit untuk satu video. Alat hanya mengubah ini (langsung terlihat di pratinjau);
 * render berat baru terjadi sekali saat Simpan ([MediaEngine.exportAll]).
 */
data class EditState(
    val trimStart: Long = 0L,
    val trimEnd: Long = -1L, // -1 = sampai akhir video
    val speed: Float = 1f,
    val rot: Int = 0, // 0, 90, 180, 270 (searah jarum jam)
    val ratio: Int = -1, // indeks MediaEngine.ratioLabels, -1 = asli
    val look: Int = -1, // indeks MediaEngine.lookLabels, -1 = asli
    val mute: Boolean = false,
    val enhance: Int = 0, // 0 mati, 1 biasa, 2 lebih bagus
    val audio: Uri? = null,
    val audioMode: Int = 0, // 1 musik latar (dicampur), 2 ganti suara
    val join: Uri? = null, // video kedua yang disambung di belakang
    val layers: List<Layer> = emptyList(),
) {
    /** Akhir pangkas yang sudah dipastikan, dibatasi durasi [d]. */
    fun endOr(d: Long): Long = if (trimEnd < 0L) d else minOf(trimEnd, d)
}
