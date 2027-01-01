# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Preserve line numbers for readable stack traces
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions

# Native (JNI) methods and C++ DSP processors
-keepclasseswithmembers class * {
    native <methods>;
}
-keep class com.alananasss.kittytune.data.zapret.** { *; }
-keep class com.alananasss.kittytune.ui.player.audio.** { *; }
-keep class com.alananasss.kittytune.data.AudioScannerManager { *; }

# LiteRT / TensorFlow Lite (AI music detection / ArtifactNet)
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**

# Rive Android (SoundCloud Wrapped story engine)
-keep class app.rive.** { *; }
-dontwarn app.rive.**

# NewPipe Extractor
-keep class org.schabi.newpipe.extractor.** { *; }
-dontwarn org.schabi.newpipe.extractor.**
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**

# Subprojects / Modules
-keep class com.alananasss.lrclib.** { *; }
-keep class com.alananasss.shazamkit.** { *; }
-keep class com.zionhuang.innertube.** { *; }
-keep class com.zionhuang.kugou.** { *; }

# Gson & Serialization Models
-keep class com.google.gson.** { *; }
-dontwarn sun.misc.**
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keepclassmembers enum * { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
# R8 can otherwise merge/rewrite anonymous TypeToken subclasses and erase their
# generic superclass. Gson then falls back to raw types and returns LinkedTreeMap
# for List<Track>, which crashes when the queue is read back.
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# Together peers exchange Gson field names and message class names across platforms.
-keep class com.alananasss.kittytune.data.together.TogetherMessage$* { *; }
-keep class com.alananasss.kittytune.data.together.SharedTrack { *; }
-keep class com.alananasss.kittytune.data.together.SharedListener { *; }

# Paho MQTT (Listen Together & CloudMesh brokers): LoggerFactory, ResourceBundleCatalog,
# and ServiceLoader NetworkModuleFactory implementations are instantiated via reflection.
-keep class org.eclipse.paho.client.mqttv3.** { *; }
-keep class * implements org.eclipse.paho.client.mqttv3.spi.NetworkModuleFactory { *; }
-dontwarn org.eclipse.paho.client.mqttv3.**

# Kotlinx Serialization
-dontnote kotlinx.serialization.SerializationKt
-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class * { *; }
-keepclassmembers @kotlinx.serialization.Serializable class * { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}

# App Models, Entities & Providers
-keep class com.alananasss.kittytune.domain.** { *; }
-keep class com.alananasss.kittytune.data.model.** { *; }
-keep class com.alananasss.kittytune.data.remote.** { *; }
-keep class com.alananasss.kittytune.data.lyrics.models.** { *; }
-keep class com.alananasss.kittytune.data.yearlyplayback.** { *; }
-keep class com.alananasss.kittytune.data.musicimport.** { *; }
-keep class com.alananasss.kittytune.data.spotify.** { *; }
-keep class com.alananasss.kittytune.data.upload.** { *; }
-keep class com.alananasss.kittytune.data.vk.** { *; }
-keep class com.alananasss.kittytune.data.audio.** { *; }
-keep class com.alananasss.kittytune.data.network.** { *; }
# Read from JSON: renamed, the inbox and conversations could not be loaded in release builds.
-keep class com.alananasss.kittytune.data.messages.** { *; }
# Its field names are those of the backup file: renamed, a release build refused the backups it had just made.
-keep class com.alananasss.kittytune.data.FullBackupData { *; }
# Lists kept on disk as JSON: renamed differently in the next build, they could not be read after an update.
-keep class com.alananasss.kittytune.data.HeardStream { *; }
-keep class com.alananasss.kittytune.ui.widget.CommunityWidgetRepo$CommunityWidgetTrack { *; }
-keep class com.alananasss.kittytune.ui.widget.CommunityWidgetRepo$Source { *; }
-keep class com.alananasss.kittytune.data.sync.** { *; }
-keep class com.alananasss.kittytune.ui.player.** { *; }
-keep class com.alananasss.kittytune.ui.history.** { *; }
# Home feed cache is serialized with Gson. Keep its generic List<Track/Playlist/...>
# field signatures so a cached feed is not decoded as LinkedTreeMap.
-keep class com.alananasss.kittytune.ui.home.HomeCacheData { *; }
-keep class com.alananasss.kittytune.ui.library.LibraryUploadsSnapshot { *; }
-keep class com.alananasss.kittytune.ui.home.HomeSectionCache { *; }
-keep class com.alananasss.kittytune.ui.home.ChartRepository$CachedChart { *; }
-keep class com.alananasss.kittytune.ui.home.** { *; }
-keep class com.alananasss.kittytune.ui.profile.** { *; }
-keep class com.alananasss.kittytune.data.CachedArtistProfile { *; }
-keep class com.alananasss.kittytune.data.ArtistProfileCache** { *; }
-keep class com.alananasss.kittytune.data.search.** { *; }
-keep enum com.alananasss.kittytune.data.search.RecentVisits$Kind { *; }
-keep class com.alananasss.kittytune.domain.Safe*Adapter { *; }
-keep class com.alananasss.kittytune.ui.**.**Model* { *; }
-keep class com.alananasss.kittytune.audio.providers.** { *; }
-keep class com.alananasss.kittytune.data.SessionManager** { *; }
-keep class com.alananasss.kittytune.data.TokenManager** { *; }
-keep class com.alananasss.kittytune.data.AuthFlowManager** { *; }
-keep class com.alananasss.kittytune.data.PkceHelper** { *; }

# Room Database
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.alananasss.kittytune.data.local.** { *; }
-dontwarn androidx.room.paging.**

# Retrofit & OkHttp
-dontwarn retrofit2.**
-keep class retrofit2.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**

# Brotli
-keep class org.brotli.** { *; }
-dontwarn org.brotli.**

# AboutLibraries
-keep class com.mikepenz.aboutlibraries.** { *; }
-dontwarn com.mikepenz.aboutlibraries.**

# Coil
-dontwarn coil.**

# Compose
-dontwarn androidx.compose.**

# Lottie
-keep class com.airbnb.lottie.** { *; }

# OpenCC4J
-keep class com.github.houbb.opencc4j.** { *; }
-dontwarn com.github.houbb.opencc4j.**

# ZXing & Camera
-dontwarn com.google.zxing.**
-dontwarn androidx.camera.**

# Media3
-dontwarn androidx.media3.**

# WebKit & JavaScript Interface
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class * extends android.webkit.WebChromeClient {
    *;
}
-keepclassmembers class * extends android.webkit.WebViewClient {
    *;
}
-keep class androidx.webkit.** { *; }
-dontwarn androidx.webkit.**
-keep class org.chromium.support_lib_boundary.** { *; }
-dontwarn org.chromium.support_lib_boundary.**
-keep class com.alananasss.kittytune.ui.common.SafeWebView { *; }

# Accompanist Lyrics Core (Karaoke models)
-keep class com.mocharealm.accompanist.lyrics.core.** { *; }
-dontwarn com.mocharealm.accompanist.lyrics.core.**

# Core & dynamic strings resolution
-keep class com.alananasss.kittytune.core.** { *; }
-keep class com.alananasss.kittytune.data.lyrics.** { *; }

# Preserve R class fields for dynamic resource lookups
-keepclassmembers class **.R$* {
    public static <fields>;
}

# Wear OS Data Layer Integration (:app)
-keep class com.alananasss.kittytune.wear.** { *; }
-keepclassmembers class com.alananasss.kittytune.wear.** { *; }
-keep class * extends com.google.android.gms.wearable.WearableListenerService { *; }

# Java-WebSocket (LAN Connect server) logs through SLF4J; no binding is shipped.
-dontwarn org.slf4j.**
