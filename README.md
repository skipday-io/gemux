<p align="center">
  <img width="100%" src="assets/banner.jpg" alt="GEMUX — GUI for Termux" />
</p>

<p align="center">
  <a href="https://github.com/skipday-io/gemux/releases"><img title="Release" src="https://img.shields.io/github/v/release/skipday-io/gemux?style=for-the-badge&color=22C55E&label=Release" /></a>
  <a href="LICENSE"><img title="License" src="https://img.shields.io/badge/License-GPL--3.0-E8541A?style=for-the-badge&logo=gnu&logoColor=white" /></a>
  <a href="#prerequisites--requirements"><img title="Android" src="https://img.shields.io/badge/Android-8.0%2B_(ARM64--v8a)-3DDC84?style=for-the-badge&logo=android&logoColor=white" /></a>
  <a href="#how-it-works"><img title="Display Server" src="https://img.shields.io/badge/Display-Termux--X11_%2B_Openbox-16181D?style=for-the-badge&logo=linux&logoColor=white" /></a>
</p>
<p align="center">
  <a href="#what-gemux-does"><img title="ZCRYPT Encryption" src="https://img.shields.io/badge/ZCRYPT-AES--256--GCM-E8541A?style=for-the-badge&logo=letsencrypt&logoColor=white" /></a>
  <a href="#privacy--security"><img title="Zero Root" src="https://img.shields.io/badge/Root-Not_Required-1B7F4C?style=for-the-badge" /></a>
  <a href="https://github.com/skipday-io/gemux/releases"><img title="Downloads" src="https://img.shields.io/github/downloads/skipday-io/gemux/total?style=for-the-badge&color=16181D&logo=github" /></a>
  <a href="https://github.com/skipday-io"><img title="Author" src="https://img.shields.io/badge/Author-skipday--io-16181D?style=for-the-badge&logo=github&logoColor=white" /></a>
</p>

<p align="center">
  • <a href="#screenshots">Screenshots</a>
  • <a href="#what-gemux-does">Features</a>
  • <a href="#how-it-works">Architecture</a>
  • <a href="#end-user-setup-guide-starting-from-scratch">Setup</a>
  • <a href="#privacy--security">Security</a>
  • <a href="#developer-guide">Build</a>
  • <a href="https://github.com/skipday-io/gemux/releases">Releases</a>
  • <a href="LICENSE">License</a>
  • <a href="https://github.com/skipday-io/gemux/issues">Issues</a> •
</p>

> **GEMUX** (*GUI for Termux*) is a native Android desktop shell and workspace for [Termux](https://termux.dev/), combining an embedded `termux-x11` display server, a native PTY terminal, a high-speed Termux file manager, and an Openbox window manager controller inside a custom Braun-inspired industrial minimalist interface.

<p align="left">
  <img src="https://img.shields.io/badge/Android-8.0--16_(API_26--36)-16181D?style=for-the-badge&logo=android&logoColor=3DDC84" alt="Android 8.0 to 16" />
  <img src="https://img.shields.io/badge/ABI-arm64--v8a-22C55E?style=for-the-badge&logo=arm&logoColor=white" alt="ARM64-v8a" />
  <img src="https://img.shields.io/badge/IPC-Native_Binder-16181D?style=for-the-badge" alt="Native Binder IPC" />
  <img src="https://img.shields.io/badge/Telemetry-Zero-E8541A?style=for-the-badge" alt="Zero Telemetry" />
</p>

---

## What GEMUX Does

GEMUX replaces juggling separate X11 viewers, terminal emulators, and file browsers with one cohesive 5-tab workspace:

- **Apps & Market**: One-tap launcher for installed Linux GUI applications (automatic `.desktop` discovery, search, category filters, and running window chips) paired with a built-in **Termux Package Manager (Market)**—browse `Featured`, `X11 GUI`, `All`, `Installed`, and `Updates`, enable `x11-repo`, inspect package icons, maintainer, dependencies, SHA-256 provenance, upstream repo, and `termux-packages` build recipes, and run install/update/uninstall jobs with a live APT log sheet.
- **Terminal**: Native Android PTY terminal connected directly to your Termux shell with **JetBrains Mono Nerd Font** ligatures, a 2-row hold-to-repeat extra-keys bar (3-state `CTRL`/`ALT` with long-press lock & DECCKM/xterm key encoding), bracketed paste, SGR mouse & alt-screen touch scrolling, OSC 52 clipboard sync, DECSCUSR cursor shapes, text selection with one-tap URL opening, and pinch-to-zoom controls.
- **Files**: High-speed Termux & Android shared-storage file manager (`~/` and `~/storage/`) powered by parallel native `stat()` directory scanning, persistent view/sort/hidden/zoom preferences, an SQLite directory & media thumbnail cache, full-screen image/video/PDF/code preview with auto-hiding HUD and long-press context menu, plus built-in `zcrypt` encryption with **Ephemeral Peek** and **Auto-Lock on Exit**.
- **Windows (X11)**: Embedded `termux-x11` canvas with live Openbox window tabs, hardware-fader DPI/zoom slider (`100%–300%` + `1× / 1.5× / 2× / 2.5×` presets), touch/trackpad input, software keyboard toggle, and **Mobile Mode** (optimizes GTK/Qt scaling, overlay scrollbars, Thunar single-click, and Chromium touch events).
- **System**: Theme switcher (**Light / Dark / System**), X11 session & Openbox controls, Mobile Mode toggle, SQLite media cache manager (**Clear Cache**), dynamic environment setup checklist, privacy summary, and version/license info.

---

## Screenshots

| | |
|:---:|:---:|
| ![image](https://github.com/user-attachments/assets/a5090999-0334-4fd1-b92c-08bd2a841f35) | ![image](https://github.com/user-attachments/assets/fdc52f7a-a672-47b4-8697-920538d9ae1a) |
| ![image](https://github.com/user-attachments/assets/43e1cf1d-ce0c-4ba6-817c-431e8d3ee9a7) | ![image](https://github.com/user-attachments/assets/b3a04bd2-a62a-4688-aab9-76fb399b4424) |


## How It Works

GEMUX requires **zero background daemons, zero VNC servers, and zero SSH/TCP loopback ports**:

```text
┌──────────────────────────────────────────────────────────┐
│  GEMUX (Android App · Jetpack Compose Braun Shell)       │
│  [Apps]  [Terminal]  [Files]  [Windows :0]  [System]     │
└───────────────┬────────────────────────────┬─────────────┘
                │ Native Binder IPC          │ Shared Memory Surface
                ▼                            ▼
┌──────────────────────────────────────────────────────────┐
│  TermuxBridge & Embedded termux-x11 (app_process)        │
│  Runs under Termux UID inside Android without root       │
├──────────────────────────────────────────────────────────┤
│  • Parallel Os.stat() directory scanner + file FD bridge │
│  • Native Java ZCRYPT v1 (AES-256-GCM + scrypt)          │
│  • Ephemeral Peek private tmp ($PREFIX/tmp/.gemux_peek)  │
│  • X11 Server (:0) + Openbox WM + wmctrl / xdotool       │
└──────────────────────────────────────────────────────────┘
```

1. When GEMUX launches, it connects directly to Termux via Android's `RUN_COMMAND` intent and `app_process`, starting the embedded `termux-x11` display (`:0`), Openbox window manager, and `TermuxBridge` over **native Android Binder IPC**.
2. File operations, parallel `stat()` scans, media file descriptors, and `zcrypt` encryption/decryption execute directly inside Termux's UID via Binder IPC—giving native Linux filesystem speed without copying files across storage layers.
3. For unencrypted media directories, GEMUX maintains a local SQLite metadata & thumbnail cache inside app-private storage so repeat folder loads are near-instant.

---

## Privacy & Security

GEMUX is designed to be **100% local, offline, and privacy-first**:

- **Zero Telemetry**: GEMUX has no analytics, crash-reporting SDKs, ads, accounts, or cloud sync. File management, terminal, X11, and `zcrypt` run 100% locally; the only outbound HTTPS requests are optional cached icon fetches in **Market** and APT repository downloads you explicitly trigger.
- **Encrypted Files Are Never Cached**: `zcrypt` files (AES-256-GCM + scrypt `N=16384, r=8, p=1`, with encrypted filenames and contents) are **strictly excluded** from GEMUX's SQLite directory/thumbnail cache and media thumbnailers.
- **Ephemeral Peek Mode**: Viewing an encrypted photo, video, PDF, or text file with **Peek (Ephemeral)** decrypts only to a private `0700` temp directory inside Termux (`$PREFIX/tmp/.gemux_peek`, invisible to Android MediaStore/gallery apps) while leaving the original encrypted file untouched on disk. The temporary file is wiped immediately when you swipe away, close preview, tap the wipe badge, background GEMUX, or lock your screen.
- **Auto-Lock Queue (RAM-Only Keys)**: When decrypting files or folders in place, **Auto-re-encrypt on exit** is armed by default. Decrypted output paths and passphrases are held **only in RAM** (`CharArray`, never written to disk or SharedPreferences). When you leave GEMUX (`onStop`), lock your screen (`ACTION_SCREEN_OFF`), or tap **Lock Now**, re-encryption is dispatched to the Termux bridge process so it completes reliably even if Android freezes the UI, and the in-memory `CharArray` is immediately zeroed out.

---

## End-User Setup Guide (Starting From Scratch)

> **Note**: GEMUX also includes a **Dynamic Setup Guide** built directly into the app (**Apps** and **System** tabs). It automatically detects whether Termux is already installed, whether `RUN_COMMAND` permission is granted, and whether the X11 bridge is live—hiding steps you have already completed.

### Prerequisites & Requirements

| Requirement | Details |
| :--- | :--- |
| **Device** | Android `arm64-v8a` (64-bit ARM) running **Android 8.0 (API 26)** or newer |
| **Storage** | ~500 MB–2 GB free depending on the Linux GUI apps you install |
| **Root** | **Not required** |

### Step 1: Install Termux *(skip if you already have Termux from F-Droid/GitHub)*

1. Download and install **Termux** from **[F-Droid](https://f-droid.org/packages/com.termux/)** or **[Termux GitHub Releases](https://github.com/termux/termux-app/releases)**.
   - **Important**: Do **not** install Termux from the Google Play Store—that build is deprecated and incompatible with modern Termux packages and X11.
2. Open **Termux** once so it finishes initializing its Linux bootstrap environment.

### Step 2: Install GEMUX

1. Download the latest `GEMUX-vX.Y.Z-arm64-v8a.apk` from **[GitHub Releases](../../releases)**.
2. *(Optional)* Verify integrity against `SHA256SUMS.txt`:
   ```bash
   sha256sum -c SHA256SUMS.txt
   ```
3. Install the APK on your Android device (allow installing unknown apps when prompted).

### Step 3: Run the One-Time Termux Setup

Open **Termux** and run this single command to allow external app integration (`allow-external-apps=true`) and install X11, Openbox, window controls, and Thunar:

```bash
mkdir -p ~/.termux && grep -q '^allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings && pkg update -y && pkg install -y x11-repo && pkg install -y termux-x11-nightly openbox wmctrl xdotool xorg-xprop xorg-xrandr thunar
```

*(Optional)* Grant shared storage access so GEMUX's **Files** tab can browse your Android folders (`~/storage/`):
```bash
termux-setup-storage
```

*(Optional)* Install additional Linux GUI apps:
```bash
pkg install -y geany gpicview chromium vlc
```

### Step 4: Grant Permission & Launch GEMUX

1. Open **GEMUX**.
2. If prompted by the in-app **Dynamic Setup Guide**, tap **Grant Permission** to allow `com.termux.permission.RUN_COMMAND`.
3. Wait for the top status badge to turn **`LIVE :0`**.
4. Open **Apps** to launch any Linux desktop app, or switch directly to **Terminal**, **Files**, or **Windows**.
5. **Tips**:
   - *(Optional — for `termux-open` / `termux-open-url`)*: In **System → Setup Guide**, tap **Termux Overlay Settings** and allow **Termux** to **Display over other apps** so commands launched from GEMUX's terminal can open external Android apps while Termux is in the background.
   - Long-press any file inside the full-screen preview to open its context menu (Info, Copy Path, Rename, Encrypt/Decrypt, Open in Thunar, Delete).
   - Press **Back** twice quickly to exit GEMUX cleanly.

---

## Developer Guide

### Build Prerequisites

- **JDK 21** (Temurin / OpenJDK 21)
- **Android SDK** with:
  - `platforms;android-36`
  - `build-tools;36.0.0`
  - `ndk;28.2.13676358`
  - `cmake;3.22.1`
- **Native build tools** (required to compile the embedded `:lorie` X11 server):
  ```bash
  sudo apt-get update && sudo apt-get install -y bison flex ninja-build
  ```

### Repository Structure

```text
.
├── app/                         # GEMUX Android application (io.skipday.tgui)
│   ├── src/main/kotlin/io/skipday/tgui/
│   │   ├── TguiActivity.kt      # Main activity (Compose shell, X11 viewport, screen-off/onStop auto-lock)
│   │   ├── TguiShellUi.kt       # 5-tab Braun-minimalist UI, Dynamic Setup Guide, & System tab
│   │   ├── TguiTheme.kt         # Light/Dark/System industrial color tokens & typography
│   │   ├── TguiComponents.kt    # Custom Braun controls (TextField, Checkbox, Dialog, ActionSheet, Fader)
│   │   ├── TguiExtraKeysBar.kt  # 2-row hold-to-repeat extra keys bar with 3-state CTRL/ALT modifiers
│   │   ├── MarketScreen.kt      # Termux Package Manager (Market) catalog, filters, & job status bar
│   │   ├── MarketSheets.kt      # Package detail sheet (metadata, SHA-256, repo/recipe links) & live APT logs
│   │   ├── MarketIconLoader.kt  # Multi-layer Market icon resolver (local, Flathub/CDN, favicon, monogram)
│   │   ├── TerminalScreen.kt    # Native PTY terminal UI (JetBrains Mono Nerd Font)
│   │   ├── FileManagerScreen.kt # Fast Termux file manager (list/grid, zoom, sort, Auto-Lock bar)
│   │   ├── FilePreviewScreen.kt # Full-screen viewer (auto-hide HUD, long-press menu, Ephemeral Peek)
│   │   ├── MediaCacheDb.kt      # Local SQLite directory & media cache (excludes zcrypt files)
│   │   ├── TermuxRpcClient.kt   # Typed Binder IPC client for TermuxBridge
│   │   └── TguiState.kt         # App state, RAM-only AutoLockQueue, & environment detection
│   ├── build.gradle.kts         # Dynamic versionName/versionCode + JKS release signing
│   └── proguard-rules.pro       # R8 keep rules for X11 CmdEntryPoint, JNI, & Terminal
├── lorie/                       # Embedded termux-x11 X server, TermuxBridge, TermuxPackages, Zcrypt v1, & Termux CMake toolchain
├── shell-loader/                # Native X11 shell loader & stub module
├── .github/workflows/
│   ├── ci.yml                   # Push/PR debug build check + automatic old artifact pruning
│   └── release.yml              # Owner-only manual signed release workflow
└── LICENSE                      # GNU General Public License v3.0
```

### Build Locally

1. **Clone the repository**:
   ```bash
   git clone --recursive https://github.com/skipday-io/gemux.git
   cd gemux
   ```

2. **Build a Debug APK**:
   ```bash
   ./gradlew :app:assembleDebug
   ```
   Output: `app/build/outputs/apk/debug/app-debug.apk`

3. **Build a Release APK** (R8 minified & resource-shrunk):
   ```bash
   ./gradlew :app:assembleRelease -PversionName=1.0.0 -PversionCode=1
   ```
   To sign locally with your JKS keystore:
   ```bash
   export GEMUX_KEYSTORE_FILE=/path/to/release.jks
   export GEMUX_KEY_ALIAS=your-alias
   export GEMUX_STORE_PASSWORD=your-store-password
   export GEMUX_KEY_PASSWORD=your-key-password

   ./gradlew :app:assembleRelease -PversionName=1.0.0 -PversionCode=1
   ```
   Output: `app/build/outputs/apk/release/app-release.apk`

4. **Install via ADB**:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

### Build on Termux (ARM64 / On-Device)

GEMUX can also be compiled directly on an `arm64-v8a` Android device inside Termux—including the native `:lorie` (`libXlorie.so`) X11 server—without affecting desktop or CI builds. When Termux is detected, `lorie/build.gradle` automatically switches CMake to `lorie/src/main/cpp/termux-toolchain.cmake` (overrideable via `-PgemuxTermuxToolchain=true|false`).

1. **Install native Termux build packages**:
   ```bash
   pkg update -y && pkg install -y openjdk-21 clang cmake ninja bison patch aapt2 aidl git
   ```

2. **Install the Android SDK components** (`ANDROID_HOME=~/android-sdk`):
   - `platforms;android-36`
   - `build-tools;36.0.0`
   - `ndk;28.2.13676358`

3. **Wire native ARM64 `aidl`, `aapt2`, and `cmake`**:
   - Replace the x86_64 `aidl` in build-tools with Termux's native binary:
     ```bash
     ln -sf "$PREFIX/bin/aidl" "$ANDROID_HOME/build-tools/36.0.0/aidl"
     ```
   - Point Gradle to Termux's native `aapt2` in `~/.gradle/gradle.properties`:
     ```properties
     android.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2
     ```
   - Point AGP to Termux's native `cmake` & `ninja` in `local.properties` (git-ignored):
     ```properties
     sdk.dir=/data/data/com.termux/files/home/android-sdk
     cmake.dir=/data/data/com.termux/files/usr
     ```

4. **Build the Debug APK**:
   ```bash
   export ANDROID_HOME="$HOME/android-sdk"
   export JAVA_HOME="$PREFIX/lib/jvm/java-21-openjdk"
   ./gradlew :app:assembleDebug --no-configuration-cache --console=plain --max-workers=2
   ```
   Output: `app/build/outputs/apk/debug/app-debug.apk`

---

## Maintainer Guide: Releases & GitHub Actions

GEMUX ships with two workflows in `.github/workflows/`:

- **`ci.yml`** (*Android CI*): Runs on pushes and pull requests to `main`, builds the debug APK, uploads a 5-day artifact, and prunes older debug artifacts (keeping only the latest 3) to stay within GitHub Free tier storage limits.
- **`release.yml`** (*Release GEMUX APK*): Manually triggered (`workflow_dispatch`) and strictly restricted to the **repository owner** (`github.actor == github.repository_owner`).

### 1. Configure Signing Secrets (One-Time)

In your GitHub repository, open **Settings → Environments → New environment**, create an environment named **`release`**, and add these four **Environment secrets**:

| Secret Name | Description |
| :--- | :--- |
| `SIGNING_KEY` | Single-line base64 of your `.jks` keystore (`base64 -w 0 release.jks`) |
| `ALIAS` | Key alias inside the keystore |
| `KEY_STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password for `ALIAS` |

### 2. Publish a Release

1. Go to **Actions → Release GEMUX APK → Run workflow**.
2. Enter **`versionName`** (e.g., `1.0.0`), **`versionCode`** (positive integer, incrementing every release), optional **`prerelease`** toggle, and optional **`releaseNotes`**.
3. Click **Run workflow**.

The workflow verifies the repository owner, validates version inputs, decodes and validates the JKS keystore, builds and signs the `arm64-v8a` release APK, verifies the signature with `apksigner`, publishes a GitHub Release (`GEMUX-v<versionName>-arm64-v8a.apk` + `SHA256SUMS.txt`), prunes older workflow artifacts (keeping the latest 3), and deletes the temporary keystore from the runner.

---

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.

## Credits & License

- **[termux/termux-x11](https://github.com/termux/termux-x11)** — Embedded X11 server (`:lorie` and `:shell-loader`)
- **[Termux](https://termux.dev/)** — Android terminal emulator and Linux environment
- **[JetBrains Mono](https://www.jetbrains.com/lp/mono/) / [Nerd Fonts](https://www.nerdfonts.com/)** — Terminal typography

Licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [LICENSE](LICENSE).

