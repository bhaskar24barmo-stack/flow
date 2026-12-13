# WhisperFlow AI R8 / ProGuard rules

# Preserve kotlinx.serialization metadata & generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.whisperflow.ai.**$$serializer { *; }
-keepclassmembers class com.whisperflow.ai.** {
    *** Companion;
}
-keepclasseswithmembers class com.whisperflow.ai.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room entities and database
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Retrofit / OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**

# Google Filament & gltfio JNI hooks
-keep class com.google.android.filament.** { *; }
-dontwarn com.google.android.filament.**

# ML Kit optional Play Services warnings
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
