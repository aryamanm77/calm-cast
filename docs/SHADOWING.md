# Shadowing Practice · CalmCast 1.1.0 build 22

Tap **Collocation** to open Shadowing Practice. Pick a verb and tap **Play all** or select a category or phrase. You can also start from all 1,000 entries, a search, your favourites, queue or a custom collection. Your practice choice applies to Collocation playback across these lists. Select **Listening** in the practice mode picker to return to plain narration.

## Repeat the previous collocation

Tap the previous button in the player to start the preceding entry again from its first selected round. The practice page and the practice controls also show **Practise previous collocation** with the phrase. This action follows the current playlist order, including a shuffled sequence. At the first entry there is no preceding item. To retrieve something from another session, open **Recent listening**.

## Phrase & statement

Guided Shadowing is the default for phrase and statement pairs when no practice mode has been selected. In Guided Shadowing and Continuous Hands-Free Practice, each entry runs through every selected round before the next entry starts. The standard speeds are 0.75×, 1.0× and 1.10×. Set Practice speed to override those speeds. Continuous practice repeats the queue.

Guided Shadowing and Continuous Hands-Free Practice play the phrase immediately followed by the statement. Repeat aloud in the pause at the end of each round. Both lines stay visible in Standard view. Enable Spoken guidance to hear “Your turn” before the pause starts. Automatic adjusts the pause to the length of the statement. You can also use fixed or custom intervals, or select Manual continue to wait for a tap. With all three rounds enabled, you get three turns per entry.

Listen and Repeat keeps a separate turn after each line. Plain Listening and Simultaneous Shadowing keep the two-second gaps and play each pair once unless you set extra repetitions.

Tap a phrase or statement to start at that line. Choose Repeat both lines to restart the round. Replay entry begins the same pair at the first selected round. Next skips directly to the next entry. Pause saves the active line or remaining interval. The second voice is an installed English voice, preferably with the same locale. If there is no other local voice or it fails, the statement uses the primary voice.

## Classic phrase and example drills

Select the earlier reading options from Listening preferences → Read aloud to use the original drills and their existing timing and guidance preferences.


The coach introduces the phrase and reads its complete example. Repeat the example when you hear “Your turn”. In the next selected rounds the coach reads the same example at a new pace. The player then advances. The default speeds are 0.75×, 1.0× and 1.10×. Tap the practice mode on the practice page to select rounds and turn off spoken guidance. Keep at least one round enabled in guided mode or select Listening.

- **Listen and Repeat** gives you a turn after both the phrase and the sentence.
- **Simultaneous Shadowing** lets you speak with the narration.
- **Slow Pronunciation**, **Natural Conversation** and **Fluent Speaking** use individual round speeds.
- **Phrase Only** and **Example Sentence Only** practise just the chosen line.
- **Continuous Hands-Free Practice** loops the selected group. Use a session length or sleep timer for a gentle stop.
- **Custom practice collections** use the existing Collections feature. Open phrase options, add a collection, then start it while a practice mode is selected.

Automatic response time uses the spoken line’s start and completion events. The response lasts 125% of that interval plus 1.2 seconds, with a three-second minimum and a 115-second maximum. Fixed times are 3, 5, 8, 10 and 15 seconds. Custom accepts 1–120 seconds. **Manual continue** holds the line until you tap Continue or use media play. You can skip a timed interval early with Continue. The app does not listen to your speech.

Tap the phrase or sentence to hear it again. Open **Practice controls** next to the round label to replay or skip a round, go back or stop practice. The player also offers speed, pitch, voices, session settings, subtitles and favourites. Changing practice speed overrides round speeds until **By round** is selected again.

Choose **Warm studio** for slowly changing light, **Still studio** for a fixed background or **Off** for the plain screen. Reduced motion disables the light effect and subtitle colour transitions. Use sentence context for the adjacent examples in Standard view. The Focus view displays the current line alone. The distraction-free switch hides the lower shortcut row.

## Implementation and limits

The existing service switches one Media3 session between podcast and narration playback. Room version 2 adds the practice mode, round, stage and remaining response interval to the saved sequence. Playback resumes at a spoken line boundary. An interrupted process can resume from the last saved boundary, including the beginning of an interval if the app was killed during it.

Android supplies the voices. Accents, names, gender information and word timing vary with the installed engine. Choose a voice by its preview. Android has no universal gender field. The app uses engine-provided voice names and locales. Installed voices are preferred. Network voices require explicit selection and may transmit each line to the system voice provider.

The live speech service caches completed mono 16-bit PCM supplied by the engine. Its in-memory LRU holds up to 4 MiB of audio and 64 clips. A clip over 1 MiB or in another format uses live speech. The cache is cleared on engine shutdown. Cached playback reads the audio frame position and reuses only actual engine range callbacks. Without range data the complete line is highlighted. There is no microphone permission, speech grading or audio upload by CalmCast.
