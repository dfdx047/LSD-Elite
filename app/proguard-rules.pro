# JNI QNN bridge native method signatures
-keepclasseswithmembernames class * { native <methods>; }

# ──────────────────────────────────────────────────────────────────────────────
# GenieX SDK — keep all public API classes referenced by GenieXLlmEngine.kt
# Evidence: imports in app/src/main/java/com/dfdx047/lsdelite/ai_engine/GenieXLlmEngine.kt lines 6-14:
#   com.geniex.sdk.GenieXSdk (init + InitCallback)
#   com.geniex.sdk.LlmWrapper (generateStreamFlow, applyChatTemplate, stopStream, destroy)
#   com.geniex.sdk.ModelManagerWrapper (getPaths)
#   com.geniex.sdk.bean.{ChatMessage,ComputeUnitValue,GenerationConfig,LlmCreateInput,LlmStreamResult,ModelConfig}
# The SDK is a third-party AAR; R8 would otherwise strip classes not directly reachable from our source.
-keep class com.geniex.sdk.** { *; }
-keepclassmembers class com.geniex.sdk.** { *; }

# ──────────────────────────────────────────────────────────────────────────────
# JNI callback interface: QnnDiffusionEngine.StepCallback
# Evidence: declared in app/src/main/java/com/dfdx047/lsdelite/ai_engine/QnnDiffusionEngine.kt line 70 (fun interface)
# Called from native C++ at native/lsd_qnn_sd.cpp line 747:
#   env->CallVoidMethod(callback, onStep, step + 1, steps);
# The callback is passed as a Java object to JNI; R8 must not rename or remove it.
-keepclassmembers class com.dfdx047.lsdelite.ai_engine.QnnDiffusionEngine$StepCallback {
    public void onStep(int, int);
}

# ──────────────────────────────────────────────────────────────────────────────
# Enums used via ModelKind.valueOf() at runtime (RemoteCatalog.kt:104)
# Evidence: RemoteCatalog.kt line 104 — parse() reads "kind" from JSON and calls ModelKind.valueOf()
# Also Role and ChatMode are stored as String in Room entities and restored by name.
-keepclassmembers enum com.dfdx047.lsdelite.model.ModelKind {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.dfdx047.lsdelite.model.Role {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.dfdx047.lsdelite.model.ChatMode {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.dfdx047.lsdelite.model.AttachmentKind {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keepclassmembers enum com.dfdx047.lsdelite.model.ModelChannel {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ──────────────────────────────────────────────────────────────────────────────
# Room DAO constructor keep — @Dao interface methods are called via reflection proxy
# Evidence: androidx.room.Dao annotation processing generates implementation classes
# that call query/insert/update/delete methods; the -keepclassmembers with annotations
# above protects method signatures but Room's generated DAO impl also needs the
# no-arg constructor (Kotlin data class / @Dao interface).
-keepclassmembers class * {
    public <init>();
}

# ──────────────────────────────────────────────────────────────────────────────
# Sealed interfaces and their subtypes — used in type-safe pattern matching
# Evidence: ai_engine/Engines.kt (ContentPart, DiffusionEvent), model/AiModel.kt (ModelSource),
# data/repository/ModelStatus.kt (ModelStatus) — all are Kotlin sealed interfaces with
# data class / object subtypes. R8 may strip unused subtypes if not referenced directly;
# keeping the whole package ensures runtime when-exhaustive checks work correctly.
-keep class com.dfdx047.lsdelite.ai_engine.** { *; }
-keep class com.dfdx047.lsdelite.data.repository.ModelStatus { *; }

# ──────────────────────────────────────────────────────────────────────────────
# JSON model classes used for AiModel catalog and RemoteCatalog parsing
-keep class com.dfdx047.lsdelite.model.** { *; }
-keep class com.dfdx047.lsdelite.data.model.** { *; }

# ──────────────────────────────────────────────────────────────────────────────
# Room / Kotlin metadata — database version 3 (AppDatabase.kt line 140)
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
# Room DAOs and methods (reflection-based annotation processing)
-keepclassmembers class * {
    @androidx.room.Dao <methods>;
    @androidx.room.Insert <methods>;
    @androidx.room.Update <methods>;
    @androidx.room.Delete <methods>;
    @androidx.room.Query <methods>;
    @androidx.room.RawQuery <methods>;
}

# ──────────────────────────────────────────────────────────────────────────────
# OkHttp / Okio — third-party libraries; suppress warnings for internal API changes
-dontwarn okhttp3.**
-dontwarn okio.**
