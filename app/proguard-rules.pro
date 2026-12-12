# Dependency consumer rules and Android default optimization rules are applied by Gradle.

# Retain LibVLC JNI symbols in the release APK.
-keep class org.videolan.libvlc.** { *; }
