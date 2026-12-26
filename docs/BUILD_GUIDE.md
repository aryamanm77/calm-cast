# Building and installing

Use Android Studio with a JDK 17 Gradle runtime. Install Android platform 36, Build Tools 35.0.0 and current platform-tools in SDK Manager. Set ANDROID_HOME or let Studio create an untracked local.properties. Allow access to Google Maven, Maven Central and Gradle distributions. No NDK or speech model download is needed to compile. The wrapper pins Gradle 8.13 and its distribution checksum.

From the project directory on Linux or macOS run the following. On Windows use gradlew.bat.

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n app.calmcast/.MainActivity
```

Alternatively copy the debug APK to an ARM64 Android 10+ phone and open it with the system package installer. If asked, allow installation from your file manager for this install and turn that permission back off afterward. An earlier copy signed by another debug key cannot be upgraded in place. Export before removing it, since uninstalling clears local data and there is no import feature.

The first Gradle build can take several minutes and multiple GB of disk. If Studio selects a newer JDK that produces tool errors, select JDK 17. For resolution failures verify SDK packages, proxy settings and repository access. Keep app/src/main/assets/english.zip in the project. It supplies the English recognition model at runtime. Exclude local.properties, build caches and signing keys from source control.
