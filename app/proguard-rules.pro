# ════════════════════════════════════════════════════════════════════════════
# AETHERNET+ PROGUARD RULES
# ════════════════════════════════════════════════════════════════════════════

# Keep application class
-keep class com.aethernet.app.AetherNetApp { *; }

# ════════════════════════════════════════════════════════════════════════════
# RETROFIT & OKHTTP
# ════════════════════════════════════════════════════════════════════════════
-keepattributes Signature
-keepattributes *Annotation*

-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}

-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep class okio.** { *; }

# ════════════════════════════════════════════════════════════════════════════
# GSON
# ════════════════════════════════════════════════════════════════════════════
-keepattributes Signature
-keepattributes *Annotation*
-dontwarn sun.misc.**
-keep class com.google.gson.** { *; }
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# ════════════════════════════════════════════════════════════════════════════
# KOTLINX SERIALIZATION
# ════════════════════════════════════════════════════════════════════════════
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.aethernet.**$$serializer { *; }
-keepclassmembers class com.aethernet.** {
    *** Companion;
}
-keepclasseswithmembers class com.aethernet.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ════════════════════════════════════════════════════════════════════════════
# ROOM
# ════════════════════════════════════════════════════════════════════════════
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# ════════════════════════════════════════════════════════════════════════════
# HILT
# ════════════════════════════════════════════════════════════════════════════
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ComponentSupplier { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }

# ════════════════════════════════════════════════════════════════════════════
# COMPOSE
# ════════════════════════════════════════════════════════════════════════════
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# ════════════════════════════════════════════════════════════════════════════
# COROUTINES
# ════════════════════════════════════════════════════════════════════════════
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# ════════════════════════════════════════════════════════════════════════════
# DATA CLASSES & MODELS
# ════════════════════════════════════════════════════════════════════════════
-keep class com.aethernet.model.** { *; }
-keep class com.aethernet.data.entities.** { *; }

# ════════════════════════════════════════════════════════════════════════════
# TIMBER
# ════════════════════════════════════════════════════════════════════════════
-dontwarn org.jetbrains.annotations.**

# ════════════════════════════════════════════════════════════════════════════
# PLAY SERVICES
# ════════════════════════════════════════════════════════════════════════════
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.android.gms.**
