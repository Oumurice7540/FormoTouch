# Keep MediaPipe and ML Kit classes intact if R8 is enabled in release builds
-keep class com.google.mediapipe.** { *; }
-keep class com.google.mlkit.** { *; }
