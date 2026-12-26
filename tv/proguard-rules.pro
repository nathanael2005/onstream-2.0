# TV module R8 / ProGuard rules (Safe Shrinking + Optimization, Zero Reflection Breakage)
-dontobfuscate
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations,Exceptions

# Kotlin Metadata & Coroutines (required for Retrofit suspend functions, Hilt, Room, and Gson)
-keep class kotlin.Metadata { *; }
-keep class kotlin.coroutines.** { *; }
-keepclassmembers class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# Keep all app packages' reflection/serialization/DI classes intact while R8 shrinks unused third-party bloat
-keep class com.nate.core.data.** { *; }
-keep class com.nate.core.domain.** { *; }
-keep class com.nate.core.common.** { *; }
-keep class com.nate.core.di.** { *; }
-keep class com.nate.tv.presentation.player.extractor.** { *; }
-keep class com.nate.tv.updater.** { *; }

# Dagger Hilt & ViewModels
-keep class dagger.hilt.** { *; }
-keep class * extends dagger.hilt.internal.GeneratedComponent { *; }
-keep class * implements dagger.hilt.internal.GeneratedComponent { *; }
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }
-keep @dagger.hilt.android.lifecycle.HiltViewModel class * { *; }
-keep class * extends androidx.lifecycle.ViewModel { <init>(...); }
-keepclassmembers class * extends androidx.lifecycle.ViewModel { <init>(...); }

# Room Database
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao class * { *; }
-dontwarn androidx.room.**

# Retrofit, OkHttp, Okio & Gson
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}
-keep class com.google.gson.** { *; }
-keep class * extends com.google.gson.reflect.TypeToken { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
-keep class okhttp3.** { *; }
-keep class okio.** { *; }

# DataStore
-keep class androidx.datastore.** { *; }

# Media3 ExoPlayer, Cache, DataSource & UI
-dontwarn androidx.media3.**
-keep class androidx.media3.common.** { *; }
-keep class androidx.media3.exoplayer.** { *; }
-keep class androidx.media3.datasource.** { *; }
-keep class androidx.media3.database.** { *; }
-keep class androidx.media3.session.** { *; }
-keep class androidx.media3.ui.** { *; }

# Coil Image Loader
-dontwarn coil.**
-keep class coil.** { *; }

# WebKit Javascript Interface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
