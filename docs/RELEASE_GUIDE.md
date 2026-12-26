# Release preparation

The package is app.calmcast. This version is 1.1.0, version code 11. Verify package ownership and increment the code for every Play upload. Check current Play target requirements. The release build enables R8 optimization and resource shrinking. The repository includes no release signing configuration or private key.

1. Run host and device tests in TESTING.md. Review the implementation report and every open device gate. Verify the exact release variant because shrinking changes reflection, serializers and JNA bindings.
2. Review licenses and publishing rights for every enabled source. Complete the privacy notice and Data safety review. Review background service declarations, notification behavior and large-screen requirements.
3. Build with `./gradlew assembleRelease bundleRelease`. The unsigned outputs belong under app/build/outputs/apk/release and app/build/outputs/bundle/release. Use Android Studio’s Generate Signed Bundle or APK workflow to create an upload key on an owner-controlled machine. Use a long unique password, a secure offline backup and restricted access. Keep keystores and passwords outside Git, chat and distributed artifacts. Enroll in Play App Signing. Use an approved secret store for CI.
4. Confirm ARM64 and 16 KB page compatibility of all native libraries on a compatible emulator. Check the final bundle in bundletool, verify the signed APK with apksigner, test upgrade and rollback handling and archive the mapping file securely.
5. Run an internal test track on Android 10, a 6 GB ARM64 phone such as the Galaxy M36, and current Android. Check AAB splits, screen lock, Bluetooth, real feeds, thermal behavior, storage pressure, recovery and accessibility. Publish only after quality, legal and security sign-off.

## Permission review and Data safety

Internet and network state support public sources and connectivity constraints. Wake lock supports background playback and scheduled work. Foreground service, media playback, data sync and media processing support player controls, saving audio and generating captions. WorkManager merges boot-completed handling to restore scheduled work. Vibration is for optional breathing cues. An app-private dynamic receiver permission comes from AndroidX. The app does not request contacts, camera, microphone, location, broad storage or advertising ID. It does not send new-episode notifications.

Document on-device storage and user-directed exports. Review transmitted directory search terms, media identifiers, redirect partners, IP addresses and third-party retention in the context of Play’s definitions of collection, sharing and ephemeral processing. Do not declare zero collection solely on the basis of local Room storage. Audit the merged release manifest and dependencies again before submission.

## Source notices

The in-app notice is in app/src/main/assets/NOTICE.txt. Forty rounded icon files are unmodified source from AndroidX material-icons-extended-android 1.7.8 under Apache 2.0 with their original headers. The core icon library remains a dependency. Review bundled and transitive notices using the release dependency tree. Reference repositories include [AndroidX](https://android.googlesource.com/platform/frameworks/support/), [Media3](https://github.com/androidx/media), [Kotlin](https://github.com/JetBrains/kotlin), [Dagger](https://github.com/google/dagger), [OkHttp](https://github.com/square/okhttp), [Retrofit](https://github.com/square/retrofit), [Coil](https://github.com/coil-kt/coil), [Vosk](https://github.com/alphacep/vosk-api), [JNA](https://github.com/java-native-access/jna) and the [model catalogue](https://alphacephei.com/vosk/models).
