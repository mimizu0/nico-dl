# Keep line numbers for crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep metadata required by reflection / serialization / annotations
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# youtubedl-android (Python wrapper, common ZipUtils, Jackson JSON parsing)
-keep class com.yausername.** { *; }
-keepclassmembers class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**
-dontwarn com.yausername.**

# Apache Commons Compress & Commons IO (used by youtubedl-android ZipUtils.unzip via reflection)
-keep class org.apache.commons.** { *; }
-keepclassmembers class org.apache.commons.** { *; }
-dontwarn org.apache.commons.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Media3 / ExoPlayer / Transformer
-dontwarn androidx.media3.**

# Room entities and database implementations
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.**

# Coil
-dontwarn coil.**

# Keep custom data models used across JSON/reflection
-keep class com.example.data.model.** { *; }
