# Keep kotlinx.serialization DTOs for R8
-keepattributes *Annotation*,SourceFile,LineNumberTable
-keep class com.netscope.admin.data.** { *; }
-keepclassmembers class kotlinx.serialization.json.** { *; }
-dontwarn kotlinx.serialization.**
