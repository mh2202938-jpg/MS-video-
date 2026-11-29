# MS Player R8 / ProGuard Configuration
# Let AndroidX, Media3, Firebase, ML Kit, Room, and CameraX use their own bundled consumer rules
# so R8 can strip all unused classes aggressively while keeping JNI/Manifest entry points safe.

# Preserve LibVLC JNI bridge classes & native callbacks
-keep class org.videolan.libvlc.** { *; }
-dontwarn org.videolan.libvlc.**

# Preserve Room generated databases, DAOs, and entity models
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-keep class com.example.vault.VaultItem { *; }
-keep class com.example.vault.VaultConfig { *; }

# Preserve BroadcastReceivers and Services declared in AndroidManifest
-keep class com.example.downloader.DownloadNotificationActionReceiver { *; }
-keep class com.example.player.PlaybackService { *; }
-keep class com.example.sleepguard.** { *; }
-keep class com.example.transfer.TransferForegroundService { *; }

# Safe warnings suppression for optional compile-time annotations
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-dontwarn androidx.media3.**
-dontwarn com.google.mlkit.**
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**
-dontwarn androidx.camera.**
-dontwarn androidx.biometric.**
-dontwarn kotlinx.coroutines.**
-dontwarn org.slf4j.**
-dontwarn java.lang.invoke.**

# Strip verbose debug logs in minified builds for smaller DEX and smoother runtime
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

