# Contributing to GEMUX

Thank you for your interest in contributing to **GEMUX** (*GUI for Termux*)!

## Getting Started

1. Fork the repository and clone it with submodules:
   ```bash
   git clone --recursive https://github.com/<your-username>/<repo>.git
   cd termux_gui
   ```
2. Ensure you have the build prerequisites installed (see [README.md](README.md#build-prerequisites)):
   - JDK 21
   - Android SDK 36, Build Tools `36.0.0`, NDK `28.2.13676358`, CMake `3.22.1`
   - `bison`, `flex`, `ninja-build`
3. Create a feature or fix branch from `main`:
   ```bash
   git checkout -b fix/short-description
   ```

## Development Guidelines

- **Design Language**: GEMUX follows a Braun-inspired industrial minimalist aesthetic (clean geometry, high-contrast Light & Dark theme parity, tactile controls, zero visual clutter). Please test any UI change in both Light and Dark themes.
- **Privacy**: Never cache encrypted (`zcrypt`) files, thumbnails, or decrypted previews to persistent storage or SQLite.
- **Performance**: Avoid blocking the main thread or opening files unnecessarily during directory scans in `FilesTab` / `TermuxBridge`.
- **R8 / ProGuard**: If you add JNI entry points, reflection-loaded classes, or `app_process` entry points, update `app/proguard-rules.pro` and verify `:app:assembleRelease`.

## Verification Checklist

Before submitting a pull request:

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

- Confirm both Debug and Release builds succeed with zero errors.
- Test on an `arm64-v8a` Android device running Termux (F-Droid build).
- Keep commits focused and descriptive.

## Submitting a Pull Request

1. Push your branch to your fork and open a Pull Request against `main`.
2. Fill out the PR template (summary, changes, verification steps, and screenshots for UI changes).

## License

By contributing to GEMUX, you agree that your contributions will be licensed under the **GNU General Public License v3.0 (GPL-3.0)** (see [LICENSE](LICENSE)).
