# Keep Yaazh FFmpeg JNI bridge classes and callbacks intact under R8
-keep class com.sureshsoudararajan.yaazh.core.audio.ffmpeg.** { *; }

# Keep Kotlinx Serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.sureshsoudararajan.yaazh.core.model.**$$serializer { *; }
-keepclassmembers class com.sureshsoudararajan.yaazh.core.model.** {
    *** Companion;
}

# Room & Media3 safety
-keep class * extends androidx.room.RoomDatabase
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**
