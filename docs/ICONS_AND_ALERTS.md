# CalmCast 1.1.0 · Build 25

### Launcher icons

In **Settings → Appearance → App icon**, choose **Automatic** to cycle through 20 designs starting with Original. A fixed selection stays in place until you choose Automatic again.

The rotation uses three-hour slots. WorkManager checks the current slot offline even when the app is closed. If the screen is in use, the current icon stays available. A single background job tries again after five minutes and backs off while the phone is in use. When the process is alive, turning off the display can bring the retry forward to one minute. WorkManager can delay these checks, especially in Doze. Missed slots are skipped.

Opening the app reads the current icon and schedules a background check if needed. Opening never disables the current launcher entry. If all launcher entries are disabled and CalmCast starts from another entry point, it restores a working entry. Explicit choices in Settings apply immediately.

If a launcher keeps an old home screen shortcut after an icon change, open CalmCast from the app drawer. Remove just the old shortcut and drag the current icon onto the home screen. Choosing a fixed design prevents future automatic switches.

Each launcher alias opens a temporary, invisible activity that brings the same main task forward. Only the temporary activity finishes. A worker may switch the alias when the display is off, no main window is started, and at least 30 seconds have passed since launch or the last window stopped. Widgets and media controls still open MainActivity directly. Android 13 and later support an atomic switch. On older Android versions the new alias is enabled before the previous one is disabled. Android controls which icon appears for the package in system settings. The launcher determines masking, refresh speed and whether it retains home screen shortcuts after an alias switch.

### Notifications

The Android 13+ permission prompt remains optional. Settings → Notifications opens Android's app notification controls. Download and subtitle work use a silent foreground progress notification with Cancel. Percentages come from transfer sizes and decoded audio timestamps. An unknown total shows an indeterminate bar. Task outcomes use a separate quiet channel. Followed shows get a separate channel for their latest episode after a refresh advances the known publication date. Importing a catalog or refreshing unchanged data does not post release alerts. Tapping an episode notification opens the corresponding episode options.

The media session reports position in the current practice queue and the guided round. The player omits the temporary voice preparation label. No speech recording is required.

### Physical device checks

On a Samsung device, allow notifications, place the icon on the home screen and verify a switch after three hours with the app closed. Check automatic rotation after reboot and confirm the chosen fixed icon survives a day. Exercise progress, cancellation, notification taps, Bluetooth media controls and channel toggles while playing and while locked. Manufacturer power management may delay work, and force stopping suspends it until the app runs again.
