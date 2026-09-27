# Room / Kotlin metadata
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
# Room DAOs and methods (reflection-based)
-keepclassmembers class * {
@androidx.room.Dao <methods>;
@androidx.room.Insert <methods>;
@androidx.room.Update <methods>;
@androidx.room.Delete <methods>;
@androidx.room.Query <methods>;
@androidx.room.RawQuery <methods>;
# JSON model classes used for AiModel catalog and RemoteCatalog parsing
-keep class com.dfdx047.lsdelite.model.** { *; }
-keep class com.dfdx047.lsdelite.data.model.** { *; }
# JNI QNN bridge native method signatures
-keepclasseswithmembernames class * { native <methods>; }
-dontwarn okhttp3.**
-dontwarn okio.**
