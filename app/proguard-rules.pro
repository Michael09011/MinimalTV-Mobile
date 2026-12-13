# Dependency consumer rules and Android default optimization rules are applied by Gradle.

# Retain LibVLC JNI symbols in the release APK.
-keep class org.videolan.libvlc.** { *; }

# The HEVC extractor fallback identifies these frames in Media3's stack trace.
-keep class androidx.media3.extractor.ts.H265Reader$SampleReader { *; }
-keep class androidx.media3.exoplayer.source.SampleQueue {
    void commitSample(...);
}
