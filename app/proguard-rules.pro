# Preserve JNI native callbacks & entry points
-keepclasseswithmembernames class * {
    native <methods>;
}

-keep class com.lumadiffusion.offline.engine.** { *; }
-keepclassmembers class com.lumadiffusion.offline.engine.NativeDiffusionBridge {
    *;
}
-keepclassmembers interface com.lumadiffusion.offline.engine.InferenceCallback {
    *;
}

# Preserve Room database entities & generated implementations
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Preserve Kotlin coroutines & metadata
-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**
