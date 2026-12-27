# Build 14 · Short sentence checks

The Android build passed. The test suite recorded 82 passes and 1 skipped test (controllerPausesAndSeeksSavedFile). Host tests used Android 11 and 16 with Robolectric. The tests do not replace listening on a phone with its installed TTS voice.

- Compared the packaged JSON and TSV with the supplied Markdown and checked all 1,000 IDs. Every example has two to eight words. Each verb contributes 100 entries. EAT is absent.
- Compared with build 13. Every existing phrase and category kept its ID. Only make-091 through make-100 were added. The only changed packaged data files are the two collocation assets. Compiled resources and native libraries match build 13.
- Seeded Room with all 990 build 13 records, added favourites, bookmarks, queue items, a custom collection, history and a saved guided session, and loaded the updated repository. The saved links and ordered session resolved to the new examples.
- Exercised the guided reader with a test voice for all 2,000 phrase and example utterances. Checked spoken input against subtitles and verified response visibility, replay, automatic advancement, speech speed rounds and timing cache isolation.
- The APK signature matches build 13. The APK passed alignment, download and archive checks. Its SHA-256 digest is `3ed2c90378ed1965f72bf9967f7574611b9c5ccae0dc16c3aec2cfc80348cd78`.
