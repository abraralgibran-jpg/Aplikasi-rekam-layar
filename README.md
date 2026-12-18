Rekam Layar

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white" />
  <img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" />
  <img src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" />
  <img src="https://img.shields.io/badge/Status-Development-orange?style=for-the-badge" />
</p>Rekam Layar is an Android screen recording application built with Kotlin and Jetpack Compose. It combines screen recording, media management, video editing, Facecam, and Dynamic Island into one application.

Designed with a modern interface and powerful recording capabilities, this project aims to provide a complete screen recording experience on Android.

Features

Screen Recorder

- High-quality screen recording.
- Multiple recording quality presets.
- Custom resolution, FPS, and bitrate.
- Internal audio recording.
- Microphone recording.
- Internal audio + microphone.
- Landscape and portrait orientation.
- Pause and resume recording.
- HEVC and H.264 codec support.
- Floating recording controls.

Dynamic Island

- Floating recording indicator.
- Real-time recording status.
- Recording duration display.
- Quick recording controls.
- Customizable appearance and settings.

Facecam

- Front camera recording overlay.
- Floating camera interface.
- Facecam integration with screen recording.

Screen Drawing

- Draw directly on the screen.
- Drawing functionality while recording is paused.

Media Manager

- Video, image, and audio collections.
- Media thumbnails.
- Built-in video player.
- Share and delete media.
- Organized recording storage.

Video Editor

- Video trimming.
- Video enhancement.
- Add external audio.
- Remove video audio.
- Rotate video.
- Playback speed adjustment.
- Extract video frames as images.
- Extract audio to M4A.
- Undo editing operations.
- Save edited videos as separate copies.

Tech Stack

This application is developed using:

Technology| Purpose
Kotlin| Main programming language
Jetpack Compose| UI development
Material 3| Interface components
Android SDK| Android platform
CameraX| Facecam functionality
Kotlin Coroutines| Asynchronous operations
MediaProjection API| Screen capturing
MediaCodec| Audio and video encoding
MediaMuxer| Media processing
MediaStore| Media storage
Gradle| Build system

Development Environment

Component| Version
Android Gradle Plugin| 8.7.3
Kotlin| 2.0.21
Gradle| 8.9
Java| 17
Compile SDK| 35
Target SDK| 34
Minimum Android| Android 10 (API 29)

Download

Get the latest available APK from GitHub Releases.

<p align="center">
  <a href="../../releases/latest">
    <img src="https://img.shields.io/badge/Download-Latest%20Release-2ea44f?style=for-the-badge&logo=github" />
  </a>
</p>Project Structure

RekamLayar/
├── app/
│   └── src/
│       └── main/
│           ├── java/
│           │   └── id/rekamlayar/app/
│           │       ├── MainActivity.kt
│           │       ├── ScreenEngine.kt
│           │       ├── RecorderService.kt
│           │       ├── RecordScreen.kt
│           │       ├── CollectionScreen.kt
│           │       ├── EditScreen.kt
│           │       ├── SettingsScreen.kt
│           │       ├── IslandUi.kt
│           │       ├── IslandSettings.kt
│           │       ├── Facecam/
│           │       ├── Media.kt
│           │       └── Theme.kt
│           └── AndroidManifest.xml
├── build.gradle.kts
└── settings.gradle.kts

Requirements

- Android 10 or newer.
- Screen recording permission.
- Microphone permission (optional).
- Camera permission (optional).
- Notification permission where required.
- Overlay permission for floating controls.

GitHub Actions

This project uses GitHub Actions to automate APK builds.

Build artifacts can be accessed from the Actions workflow after a successful build.

Release signing credentials are managed separately through GitHub Secrets.

Contributing

Contributions are welcome.

You can contribute by:

- Reporting bugs.
- Suggesting new features.
- Improving the user interface.
- Optimizing performance.
- Fixing issues.
- Submitting pull requests.

Please provide a clear description of your changes when submitting a contribution.

License

The project license has not yet been specified. A LICENSE file will be added once the license is officially selected.

---

<p align="center">
  <b>Rekam Layar</b>
  <br />
  Android Screen Recorder
  <br />
  Built with Kotlin and Jetpack Compose.
</p> 
