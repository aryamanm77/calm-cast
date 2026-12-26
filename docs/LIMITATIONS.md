# Known limits and release gates

See [Shadowing Practice](SHADOWING.md) for the new guided rounds, response intervals, studio and replay controls.

Collocation uses live Android speech. Voices and word timing depend on the installed engine. Without range callbacks the entire spoken line is highlighted. Pause resumes from a line boundary. Recent speech may be cached temporarily in RAM. See [device verification](COLLOCATION.md#device-verification).

See [the verification report](../REPORT.md) for what actually ran. Treat this build as a development candidate.

## Catalogue

- A large RSS feed can be complete for what the server publishes while still missing historical releases. Only linked public feed pages and selected Archive items are imported. There is no arbitrary HTML crawling, paywall access, DRM handling or transcript scraping. An item must expose a usable title and audio URL. Publisher-specific formats, regional blocks, HTTP-only endpoints and malformed metadata can prevent playback.
- Apple search uses a bounded set of up to 200 requested results, sliced locally because the service can ignore offset. Actual results may be fewer. Internet Archive is paged separately. Its search covers podcast and community audio collections. Results are not individually reviewed for rights, language, accuracy or subject matter.
- The feed reader stops on unsafe declarations, loops, oversized pages or excessive depth. GUID and enclosure matching cannot resolve every cross-publisher duplicate. Source entries are retained after removal. Refresh may reparse and upsert an entire changed page.
- Level and pace are rough text-based estimates. Accent can be unknown. These are not measurements of speaker speed or proficiency. The ranking is deterministic and recency breaks ties. Recommendation labels describe a matching factor, not a complete scoring explanation. No mood data is used.
- New releases appear after refresh. New-episode notifications are not implemented. Only playback and ongoing background work have system notification support.

## Media and subtitles

- Streaming is for compatible progressive files. Media3 codec availability varies. The queue loads up to 100 upcoming items at a time, replenishing on database changes. Prior items are not a complete navigation history. The streaming limit applies after an app process restart and excludes saved downloads. The unmetered-network constraint can also allow Ethernet. A server may reject resume requests or require re-downloading.
- Standard Media3 notification controls depend on the platform. The app does not supply downloaded lock-screen artwork. A forced stop can lose the last few seconds of progress. Active timers are kept in memory. The OS can defer, restrict or end long workers and terminate a service. Ambience alone is foreground-only in the mixer.
- Only timed English or unlabelled text in supported VTT, SRT and JSON formats is rendered. Dynamic ads can shift timing. Some transcript tags link to untimed or inaccessible text. No guessed alignment is shown. A saved local transcript is not automatically replaced on later feed refresh. Speech recognition is a single small US English Vosk model, with approximate phrase boundaries and basic sample-rate conversion. A downloaded audio file or temporary copy must be at most 512 MiB. A machine-quality or language selector is not provided.
- Device-level verification is required for playback continuity, interruptions, Bluetooth, long recognition runs, 16 KB page operation, route changes, notification actions and all background behavior. Keeping the screen on is opt-in. The private check-in screen has no clinical purpose.

## Release scope

- The project pins a compatible toolchain. It is not a guarantee that every dependency is the newest available. The debug APK includes native libraries for ARM64 and x86-64 only. Android 10 is the minimum. No release signing credentials are included.
- The app uses English strings. A full TalkBack and large-font audit, tablet layout review and performance profiling on a Galaxy M36 remain necessary. Accessibility labels, native semantics, high contrast and reduced motion are implemented, but independent accessibility certification has not been performed.
- Library export is readable JSON, with no restore or sync feature. It excludes downloaded media and full publisher transcripts. The privacy policy, third-party licence inventory, content permissions, SDK audit and Play Data safety answers need owner review before public release.
