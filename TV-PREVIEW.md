# Minimal TV for Android TV

Experimental TV-only flavor. The mobile main branch is not changed. The TV debug APK package is `com.example.minimaltv.tv.debug`, with a separate database and no production signing credentials or bundled channels.

- Add an M3U or JSON URL and, optionally, an XMLTV guide URL under Add playlist. It uses the same parser, data store, and Media3 engine as the mobile app.
- Pick a source on the left; press OK on a channel to play. Hold OK on a channel to toggle its favorite, or switch to the Favorites shelf. Left or Back returns to the sources.
- In full-screen playback OK shows stream information (or retries a reported playback error). Up/down or the dedicated channel keys switch through the current source without leaving playback. Back stops the stream and focuses the most recently tuned channel. Leaving for Home stops playback as well.
- This preview does not have mobile-style storage picking, playlist management beyond import/refresh, or a full guide grid. An existing phone install's playlists are not automatically imported.

The separate remote-test build is installed as **Minimal TV Preview** (package `com.example.minimaltv.tv.remote.debug`). This keeps the original preview and its data untouched when the ephemeral CI signing certificate differs. Add a playlist URL again to test the separate app. Do not uninstall the original.

## Build and verify

Use JDK 17 and Android SDK Platform 35. If `local.properties` references a different computer, point it to the local SDK or remove that file only in your build checkout and use the configured Android SDK environment variable.

```sh
./gradlew :app:testTvDebugUnitTest :app:assembleTvDebug :app:assembleMobileDebug
adb install -r app/build/outputs/apk/tv/debug/app-tv-debug.apk
```

On the Mi TV Stick 4K: start from the TV launcher, import your own URL, navigate without a mouse, favorite a channel, play a known H.264 stream and then a known HEVC/HLS stream, then press up/down in playback and Back to confirm focus lands on the newly tuned channel. Then start playback and exit with Home; sound should stop. Return to the app and repeat after standby. The preview does not claim device-specific decoder, network, audio or remote verification prior to this test.

## Optional Live Channels input (experimental)

On TVs with a working legacy Live Channels app, first import a source into Minimal TV Preview.
In Live Channels select Channel sources → Minimal TV · Live Channels, choose one playlist
(up to 150 playable channels) and confirm. The same setup can be opened from the Minimal TV sidebar.
Re-run setup to export refreshed channels or pick another source; remove the exported channels there to opt out.
Only this input's rows are changed. The legacy TV app determines whether they appear.
Program-guide sync into Live Channels and recording are not included; EPG inside Minimal TV is unchanged.
Test on a compatible set with known playable streams; Google TV's home-screen Live tab is not a target.

## Playback stability trial

The stability branch installs alongside the old previews as **Minimal TV Stability**.
The TV player and optional Live Channels input use the same TV-only buffer settings
and retry transient network/server/live-window failures at most three times before
stopping. HTTP 429 backs off and honors a valid Retry-After header; long server
cooldowns do not keep a pending retry alive. Leaving or changing channels cancels
the old retry. Firmware/media decoder errors are not auto-retried. A network
interruption test should verify that playback resumes or ends cleanly in both modes.
Playback diagnostics stores only the last timestamp and error/HTTP code per mode,
locally on the TV. The companion mobile test APK installs alongside the original app and shares the bounded
retry rules while using a lower buffer target. Neither test APK inherits playlists from
other installations. No private stream URLs are stored in the diagnostic record.

## Dual-engine test (mobile, TV and the legacy Live Channels input)

The dual branch makes a separate **Minimal TV Dual** installation for each platform.
Media3 is still first. After the specific HEVC/HLS sample-queue exception or a
decoder failure, it releases its output and tries embedded LibVLC once. Regular
HTTP errors stay on the bounded network retry policy and never trigger an engine
switch. Switch off automatic engine fallback in mobile playback settings or the
TV left menu to compare Media3 alone; the TV setting includes Live Channels.
Mobile hardware preference is hardware first or software first; a second
decoder can be tried if initialization fails. LibVLC requests hardware without
forcing it, allowing native decoder selection to fall back. This does not
promise recovery from every mid-stream hardware failure.
