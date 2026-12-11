# Minimal TV for Android TV

Experimental TV-only flavor. The mobile main branch is not changed. The TV debug APK package is `com.example.minimaltv.tv.debug`, with a separate database and no production signing credentials or bundled channels.

- Add an M3U or JSON URL and, optionally, an XMLTV guide URL under Add playlist. It uses the same parser, data store, and Media3 engine as the mobile app.
- Pick a source on the left; press OK on a channel to play. Hold OK on a channel to toggle its favorite, or switch to the Favorites shelf. Left or Back returns to the sources.
- In full-screen playback OK shows stream information (or retries a reported playback error). Back stops the stream and restores the last channel's focus. Leaving for Home stops playback as well.
- This preview does not have mobile-style storage picking, playlist management beyond import/refresh, or a full guide grid. An existing phone install's playlists are not automatically imported.

## Build and verify

Use JDK 17 and Android SDK Platform 35. If `local.properties` references a different computer, point it to the local SDK or remove that file only in your build checkout and use the configured Android SDK environment variable.

```sh
./gradlew :app:testTvDebugUnitTest :app:assembleTvDebug :app:assembleMobileDebug
adb install -r app/build/outputs/apk/tv/debug/app-tv-debug.apk
```

On the Mi TV Stick 4K: start from the TV launcher, import your own URL, navigate without a mouse, favorite a channel, play a known H.264 stream and then a known HEVC/HLS stream, and press Back to confirm the same channel remains selected. Then start playback and exit with Home; sound should stop. Return to the app and repeat after standby. The preview does not claim device-specific decoder, network, audio or remote verification prior to this test.
