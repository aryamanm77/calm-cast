# CalmCast Codes · version 1

## Using a code

- Tap the waveform with corner brackets at the top of Home or Explore. Allow the camera or use **Import image**. Keep all four rings visible and bring the code close enough to see gaps between bars.
- In Episode options or Phrase options, select **Share Code**. In the podcast player, open the three-dot menu to share a precise position. In the shadowing player, use Practice controls to share the practice list.
- The waveform button in a podcast, verb, category, queue or collection header opens the same sheet. **Share image** sends a PNG through Android’s chooser. **Save image** writes to Pictures / CalmCast. **Copy link** creates a custom Android URI. Apps that only recognize web links may display it as plain text.
- A decoded episode offers a play button, with a time when supplied. A shared practice list starts with its first item when you tap Start practice. The recipient keeps their own voice, rounds and response settings. The code does not carry private progress.
- If a podcast is missing, a known starter feed, supported public directory listing or locally indexed feed can be retrieved after confirmation. Other feeds need to be added in Explore first. A playlist is an ordered preview of up to four locally resolvable episodes. It does not overwrite the recipient’s library or queue.
- A custom practice list can include up to 19 distinct phrases. Contiguous ascending runs of the library fit in a single range, including all 1,000. Longer arbitrary lists are rejected without truncation. Share a smaller list or a whole verb or category.

## Wire format

All integers are big endian. The first byte holds version 1 in its high nibble and the type in its low nibble. The next byte is the body length, from 1 to 38. Four bytes of CRC-32 follow the body and cover the header and body. Input must re-encode exactly. This check detects damage and does not establish sender identity.

| Type | Body |
| --- | --- |
| 1 | One unsigned 16-bit word ID |
| 2, 3 | The first word ID of a category or verb, checked against the corresponding group |
| 4 | An ordered list of word IDs, or zero and an inclusive start and end ID for a run of four or more |
| 5 | Eight bytes of show ID, followed by an optional directory hint |
| 6 | Eight bytes of show ID, eight bytes of episode ID, then an optional hint |
| 7 | The same identifiers, then unsigned 32-bit milliseconds and an optional hint |
| 8 | One to four eight-byte episode IDs in order |

Word IDs 1–1000 use fixed blocks of 100 in the order MAKE, DO, TAKE, HAVE, GIVE, GET, PUT, SET, GO, COME. Future changes must preserve this mapping and the v1 category anchors. Podcast IDs are prefixes of CalmCast’s existing SHA-256 IDs, which incorporate the source. Ambiguous matches are refused. No URL is decoded or opened directly. Hints use a numeric Apple Podcasts ID prefixed by a or a constrained Internet Archive item identifier prefixed by i. Directory lookups use fixed HTTPS endpoints and must match the source ID. Previously indexed podcasts may lack directory metadata. A user may need to index them on the receiving phone. Live availability depends on the publisher.

Deep links consist of `calmcast://code/v1/` followed by the unpadded Base64url of the packet. This custom scheme has no domain verification. Do not put secrets in links or images.

## Image encoding

Choose the smallest block of 16, 30, 46 or 58 bytes that fits, reserving 4, 8, 10 or 14 bytes respectively for Reed–Solomon parity over GF(256). Data padding is zero and is checked after correction. The code uses ZXing Core’s finite-field and Reed–Solomon classes only. The visual format, geometry, detector and payload are specific to CalmCast.

For zero-based byte index i, XOR the encoded byte with the low byte of `((i+7)*173) XOR ((i+3)*i*47) XOR 91`. Render the high nibble first. Prepend pilot 12 and append pilot 2. Each nibble occupies a single rounded bar. The top two bits set its height above the midline, the other two set the height below. Each height is 2.4 + 2.9 times the corresponding two-bit number. The pitch is 2 units and radius 0.71. Marker centers span 24 units vertically and 12 + twice the bar count horizontally. The bar centers begin at x = 7. The end rings have radii 4.45 and 2.25. Six extra units on each side protect the rings from cropping.

The reader operates on luminance. It tries global and local thresholds, locates enclosed light regions with dark rings, bounds the candidate search, tests short-edge geometry, and samples through a projective transform. Per-bar contrast and weighted neighborhood samples suppress noise. Pilots reject incorrect orientations before parity, padding, CRC and type checks. Analysis keeps the latest frame, runs on one executor and closes every image. CameraX releases the preview, torch and analysis when the scanner leaves the resumed state.

## Verification

Run `./gradlew -PandroidHost -PmodernInsets testDebugUnitTest --tests app.calmcast.CodeTest --tests app.calmcast.WaveTest --tests app.calmcast.CodeHostTest` with JDK 21 available for the test worker. Run `tests/desktop/run.sh` with a desktop JDK after Gradle resolves dependencies to test JPEG compression and synthetic transformations. The Android host tests use Robolectric. Neither substitutes for a physical camera.

Before release, test front and rear cameras where available, real flash, permission denial and revocation, glare, phone and monitor displays, image compression in the target sharing apps, low-light autofocus and thermal performance on a Galaxy M36. Confirm actual frame rates, Android task recreation, chooser grants and live public directory resolution on real devices.

## Phone checks before release

1. Install the update over build 23. Confirm saved practice, favourites, downloaded episodes and the current icon survive. Keep media paused.
2. Start with camera permission denied. Open Home → Scan CalmCast Code → Import image. Choose the exported “make a decision” PNG. Expect one preview, the sentence “We will make a decision.” and no audio. Start practice and check the chosen voice and repetition settings.
3. Grant camera access. Scan from another phone and a monitor at several distances and angles. Check portrait, landscape, dim light, reflections and a bright screen in a dark room. Try a short phrase code and a dense custom practice code. Record attempts, correct reads, wrong reads and time to first read separately for each setup.
4. Enable the flashlight, background the scanner and turn off the screen. Check the torch and camera indicator turn off. Return, revoke camera access in Settings, then reopen the scanner. Image import should still work.
5. Share via the Android chooser and save to Pictures / CalmCast. Send a compressed image through each intended messaging app. Decode the received copy on a second device, then repeat with a screenshot. Confirm there is one navigation event per scan, no unexpected playback and no network traffic carrying the image.
6. With both phones on the same episode, share a position from Player options. Verify the timestamp, tap Play and compare the position. Test airplane mode with a downloaded episode, followed by an unindexed podcast. Verify missing feeds prompt before an online lookup.
7. Profile scrolling, opening and closing the sheet, several minutes of camera preview, and returning to the player. Check jank and memory with Android Studio or Perfetto. Repeat with large text, reduced motion and both system navigation modes.
