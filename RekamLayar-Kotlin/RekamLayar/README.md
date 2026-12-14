# Rekam Layar (Kotlin + Jetpack Compose)

Versi Android asli dari prototipe HTML. Tampilan mengikuti tiga tab: **Koleksi**, **Rekam**, **Pengaturan**.

## Cara menjalankan
1. Buka folder `RekamLayar` di Android Studio (Ladybug 2024.2.1 atau lebih baru). Tunggu Gradle sync.
2. Colok HP Android 10+ (atau emulator), tekan Run.
3. Di tab Rekam tekan **Mulai Perekaman**, izinkan, rekam, lalu berhenti lewat notifikasi atau bola mengambang.

Versi alat bisa disesuaikan di `build.gradle.kts` (AGP 8.7.3, Kotlin 2.0.21) dan `gradle/wrapper/gradle-wrapper.properties` (Gradle 8.9).

## Isi
| File | Fungsi |
|---|---|
| `ScreenEngine.kt` | Perekam: layar ke H.264, audio perangkat/mikrofon ke AAC, ditulis ke satu MP4 |
| `RecorderService.kt` | Foreground service, MediaProjection, notifikasi, bola mengambang, tangkapan layar |
| `CaptureActivity` (di `MainActivity.kt`) | Activity transparan untuk meminta izin rekam layar |
| `Media.kt` | Simpan/baca/hapus lewat MediaStore, pangkas video, ambil audio |
| `Data.kt` | Pengaturan (SharedPreferences), daftar kualitas, status rekaman |
| `Overlay.kt` | Bola mengambang dan notifikasi Panel Notifikasi |
| `RecordScreen.kt`, `CollectionScreen.kt`, `SettingsScreen.kt`, `Sheets.kt`, `Ui.kt`, `Theme.kt`, `App.kt` | Tampilan Compose (terang/gelap otomatis) |

Hasil disimpan di `Movies/RekamLayar` (video), `Pictures/RekamLayar` (gambar), `Music/RekamLayar` (audio).

## Fitur
- Kualitas: Ultra HD, FHD, HD, SD, Umum, dan Mode Kustom (resolusi, fps, bitrate).
- Sumber audio: Audio Perangkat, Mikrofon, keduanya dicampur, atau tanpa suara.
- Orientasi: Adaptif, Potret, Lanskap.
- Bola mengambang (bisa digeser, ketuk untuk berhenti) dan Panel Notifikasi (Mulai Rekam, Tangkapan Layar).
- Koleksi: daftar per tanggal, thumbnail, putar, bagikan, hapus, pangkas tanpa encode ulang, ambil audio (M4A).
- Tangkapan layar tersimpan ke tab Gambar.

## Batasan yang perlu diketahui
- Audio Perangkat memakai AudioPlayback Capture: aplikasi yang memblokirnya (mis. sebagian aplikasi musik/DRM) akan senyap.
- Bola mengambang ikut terekam di video (geser ke pojok). Bola hanya tampil selama merekam.
- Ukuran video tetap selama satu rekaman. Mode Adaptif mengikuti posisi layar saat mulai; kalau layar diputar di tengah rekaman, video punya bar hitam. Untuk game landscape, pilih Lanskap dulu.
- "Konversi ke MP3" memakai M4A (AAC) karena MP3 butuh library encoder tambahan (mis. LAME).
- Belum ada: Coret di layar, Kamera (facecam), jeda/lanjut rekaman.
- Video lama setelah install ulang tidak terbaca tanpa izin baca media (Android membatasi file milik instalasi sebelumnya).
