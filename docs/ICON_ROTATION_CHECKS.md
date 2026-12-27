# CalmCast 1.1.0 · Build 18

The Android debug build succeeded. All 8 targeted checks passed. The launcher tests ran on Robolectric for Android 11 and 16. These checks simulated elapsed time. Physical Galaxy M36 launcher behavior and real-time battery restrictions remain unverified.

- Checked the update from the eight-hour WorkManager job to a unique, offline three-hour schedule. Also exercised the package replacement receiver.
- Tested the instant before three hours, all 20 icon transitions, repeated refreshes and the 60-hour wraparound. Verified that only one launcher alias was active and that it targeted MainActivity.
- Tested the switch from daily rotation with a non-default icon visible, late updates, persistence after recreating the icon manager, fixed icons and returning to Automatic.
- Exercised the Appearance page, pinning an icon and re-enabling rotation.
- Compared the APK with build 17. All bundled assets, native libraries, resources and the signing certificate match. No permissions were added.

APK SHA-256 `df83f0e4c95d0d554400b3b75d634778e8de846eafe33e958cca9f96b3154bc6`
