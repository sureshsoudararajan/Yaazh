# Preserve attributes required by Hilt, Room, Compose reflection, and Kotlinx Serialization
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Kotlinx Serialization serializers looked up by reflection in Preferences / LRCLIB JSON models
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.sureshsoudararajan.yaazh.core.model.**$$serializer { *; }
-keepclassmembers class com.sureshsoudararajan.yaazh.core.model.** {
    *** Companion;
}
-keep,includedescriptorclasses class com.sureshsoudararajan.yaazh.data.lyrics.**$$serializer { *; }
-keepclassmembers class com.sureshsoudararajan.yaazh.data.lyrics.** {
    *** Companion;
}
-keep class com.sureshsoudararajan.yaazh.data.lyrics.LrclibLyricsProvider$LrclibApiRecord { *; }

# Room Database constructors & DAO implementations generated at compile time
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class com.sureshsoudararajan.yaazh.core.database.entity.**

# Media3 / Coil / Glance optional transitive annotations
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
