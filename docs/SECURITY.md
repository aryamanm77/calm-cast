# Security notes

The network client validates HTTPS hosts and ports, rejects credentials embedded in URLs, filters local and private DNS results and checks each redirected location. The app upgrades insecure media links to HTTPS and does not permit cleartext fallback. Some legacy feeds therefore cannot play. Requests have connect and read timeouts. DNS restrictions do not guarantee the trustworthiness of public content.

XML uses a streaming pull parser, rejects document declarations, checks that document type processing is off, bounds depth and truncates oversized fields. Feed pages are limited to 48 MiB. Directory and Archive JSON have a 16 MiB limit. Timed text and chapter downloads have an 8 MiB limit. Artwork and streaming media go through the shared HTTPS client. Media files saved by a worker are limited to 512 MiB each. Untrusted titles never become file paths. The only extracted archive is the bundled speech model, guarded by a fixed SHA-256 digest, an extraction size limit and canonical-path checks.

The app uses internal storage and disables Android backup. Room and preferences rely on Android application isolation and device encryption. There is no independent database passphrase. Exported JSON is unencrypted and moves outside the app sandbox. The system media service is exported for playback controllers. Only standard Media3 transport functionality is exposed. Verify controller trust, malformed feed resilience, decoder compatibility, network transitions, certificate handling and redirects during security review.

No server key, production signing material, ad or analytics SDK is needed. Keep local signing secrets outside the project and exclude personal exports from issue reports. An independent security audit is still required before general release.
