# Preserve Room entities & generated classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Preserve Biometric prompt callbacks
-keepclassmembers class androidx.biometric.** { *; }

# Keep accessibility / tile services declared in Manifest
-keep class io.clipvault.app.capture.** { *; }
