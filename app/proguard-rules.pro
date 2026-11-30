# Keep Room entities, Hilt entry points, and Kotlin Serialization models
-keepattributes *Annotation*
-keepclassmembers class * extends androidx.room.RoomDatabase {
    void <init>();
}
-keep class com.netscope.watcher.data.db.entity.** { *; }
-keep class com.netscope.watcher.domain.model.** { *; }

# Kotlinx serialization
-keepattributes SourceFile,LineNumberTable
-keepclassmembers class kotlinx.serialization.json.** { *; }
-dontwarn kotlinx.serialization.**
