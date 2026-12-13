# Third-party notices

Minimal TV's own source uses [MIT](LICENSE). That license does not replace
the license of an incorporated component. The released mobile and Android TV
1.0.8 APKs already include the LibVLC notice and LGPL text. This change adds
additional attribution files and checks the included texts in
`assets/licenses/` inside the APK.

## LibVLC for Android

| Item | Value |
|---|---|
| Published component | [`org.videolan.android:libvlc-all:3.7.0`](https://central.sonatype.com/artifact/org.videolan.android/libvlc-all/3.7.0) |
| Author attribution | VideoLAN and contributors |
| Declared AAR license | [LGPL-2.1](app/src/main/assets/licenses/LGPL-2.1.txt) |
| Official upstream source | [VideoLAN libvlcjni](https://code.videolan.org/videolan/libvlcjni) |
| Version-specific upstream build reference | [VideoLAN VLC Android `libvlc-3.7.0` tag](https://github.com/videolan/vlc-android/tree/libvlc-3.7.0) |
| 3.x library source pin in that reference | [`7cd0c151da4162aa3052fb6949ddab1436d8fafb`](https://code.videolan.org/videolan/libvlcjni/-/tree/7cd0c151da4162aa3052fb6949ddab1436d8fafb), recorded in the upstream [build script](https://github.com/videolan/vlc-android/blob/libvlc-3.7.0/buildsystem/compile.sh) |

Minimal TV does not intentionally patch the default Maven AAR. The cited source
pin is the 3.x revision in the tagged upstream build script, not a verified
byte-for-byte match to the Maven binary or its native dependency set.

### Rebuilding against a modified LibVLC

The source is not locked to our signed APK. Build a compatible LibVLC AAR from
the upstream source and build instructions, with the Android ARM ABIs you need
(`arm64-v8a`, and `armeabi-v7a` for older devices). Run from the Minimal TV
source tree using Java 17 and Android SDK Platform 35:

```sh
./gradlew -PlibVlcLocalAar=/absolute/path/to/custom-libvlc.aar \
  :app:assembleMobileDebug :app:assembleTvDebug
```

This optional property replaces the Maven AAR for that local build. Debug
variants are signed with your debug key, have different app IDs from the
official distribution and do not update the official app. No Minimal TV
production signing material is needed. You may modify these builds for your
own use and reverse engineer to debug modifications to the LGPL-covered
library, subject to the applicable license. If you redistribute, preserve
upstream notices and comply with the licenses of all components you include.

### Remaining release audit

This notice and local replacement route are not a certification of past
APKs or of the exact corresponding native source. Before a new binary release,
verify the published AAR provenance and its native dependencies, provide the
exact corresponding source and build scripts as required, and test a locally
substituted AAR on Android. Do not substitute the Maven bindings source JAR or a generic VLC source link for
that audit. This change does not replace existing release assets.

## AndroidX and Material

See the official [Media3](https://github.com/androidx/media),
[AndroidX](https://github.com/androidx/androidx) and [Material Components](https://github.com/material-components/material-components-android)
repositories and the included [Apache-2.0 text](app/src/main/assets/licenses/Apache-2.0.txt).
Other transitive dependencies keep their own terms. The APK [notice](app/src/main/assets/licenses/NOTICE.txt)
is an initial attribution, not a complete transitive inventory.
