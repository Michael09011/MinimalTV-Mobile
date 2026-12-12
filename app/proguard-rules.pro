# Dependency consumer rules and Android default optimization rules are applied by Gradle.

# LibVLC 3.7.0 uses JNI lookups and ships no consumer keep rules.
-keep class org.videolan.libvlc.** { *; }
