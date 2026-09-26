# Room / Kotlin metadata
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *

# Motores carregados por reflexão
-keep class com.dfdx047.lsdelite.ai_engine.** { *; }
-keep class ai.mlc.mlcllm.** { *; }

# JNI QNN
-keepclasseswithmembernames class * { native <methods>; }

-dontwarn okhttp3.**
-dontwarn okio.**
