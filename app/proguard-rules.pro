# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# ============================================
# MOVIETIME TRACKER - PRODUCTION PROGUARD RULES
# ============================================

# Keep line numbers for crash reports
-keepattributes SourceFile,LineNumberTable

# Retrofit suspend endpoints resolve Continuation<T> from generic signatures
# at runtime; R8 full mode strips them unless the API interface is fully kept.
-keepattributes Signature,InnerClasses,EnclosingMethod
-keep interface com.example.movietime.data.api.TmdbApi { *; }
-renamesourcefileattribute SourceFile

# ============================================
# RETROFIT / OKHTTP
# ============================================
-keepattributes Signature
-keepattributes *Annotation*

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# Retrofit
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }

# Gson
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

# ============================================
# API MODELS - KEEP FOR JSON SERIALIZATION
# ============================================
-keep class com.example.movietime.data.model.** { *; }
-keep class com.example.movietime.data.api.** { *; }

# ============================================
# ROOM DATABASE
# ============================================
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# ============================================
# FIREBASE
# ============================================
-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**

# ============================================
# HILT / DAGGER
# ============================================
-dontwarn dagger.hilt.**
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }

# ============================================
# COIL IMAGE LOADING
# ============================================
-dontwarn coil.**

# ============================================
# SECURITY - REMOVE DEBUG INFO
# ============================================
# Remove Log calls in release
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Remove BuildConfig.DEBUG checks
-assumevalues class com.example.movietime.BuildConfig {
    public static final boolean DEBUG return false;
}

# ============================================
# CRASH REPORTING - KEEP STACK TRACES
# ============================================
-keepattributes *Annotation*
-keepattributes SourceFile,LineNumberTable
-keep public class * extends java.lang.Exception

# ============================================
# ENUM SAFETY
# ============================================
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ============================================
# PARCELABLE
# ============================================
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator CREATOR;
}

# ============================================
# SERIALIZABLE
# ============================================
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}

# ============================================
# R8 FULL MODE COMPATIBILITY
# ============================================
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# R8 shrinking stays on, but class/member renaming is disabled at runtime:
# Retrofit/Gson/serialization resolve TMDB models reflectively and broke
# under obfuscation (empty search/details in release). Names are not the
# size/perf bottleneck for a personal app; correctness wins.
-dontobfuscate

# WorkManager workers are instantiated by name via WorkerFactory
-keep class * extends androidx.work.ListenableWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}

# MPAndroidChart (some reflective lookups inside the library)
-dontwarn com.github.mikephil.charting.**
-keep class com.github.mikephil.charting.** { *; }
