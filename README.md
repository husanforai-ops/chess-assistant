# Chess Assistant (Android / Kotlin)

WebView wrapper for `chess.com` with a black-and-white message bar, a single ON/OFF analysis toggle button, a transparent white-with-black-outline arrow overlay, and a UCI wrapper for Stockfish 19 (`libstockfish.so`).

## Setup & Build
1. Place your compiled Stockfish 19 Android ARM64 binary at:
   `app/src/main/jniLibs/arm64-v8a/libstockfish.so`
   (Optional: `app/src/main/jniLibs/armeabi-v7a/libstockfish.so` for 32-bit devices.)
2. Open the project in Android Studio (AGP 8.5.2, Gradle 8.7+, JDK 17) or build from CLI:
   ```bash
   ./gradlew assembleDebug
   ```
3. Output APK:
   `app/build/outputs/apk/debug/app-debug.apk`
