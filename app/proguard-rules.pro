# R8 full mode is on by default. Add keep rules here when media/reflection libraries are added.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# OkHttp (WebDAV client) optionally uses these TLS providers when present.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# SMBJ (SMB network sources): its packet classes are built reflectively, its event bus (mbassador) finds
# @Handler methods by reflection, and it optionally references JDK-only Kerberos/GSS and logging classes.
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-keepclassmembers class * {
    @net.engio.mbassy.listener.Handler <methods>;
}
-dontwarn org.ietf.jgss.**
-dontwarn javax.security.auth.kerberos.**
-dontwarn javax.security.auth.login.**
-dontwarn javax.el.**
-dontwarn java.lang.management.**
-dontwarn org.slf4j.impl.**
-dontwarn org.bouncycastle.**
-dontwarn sun.security.**

# Apache Commons Net (FTP/FTPS network sources): the LIST parsers are chosen by server type, and the library
# optionally references JDK classes that Android does not have.
-keep class org.apache.commons.net.ftp.parser.** { *; }
-dontwarn org.apache.commons.net.**

# VOD spider jars (type 3 sites) are loaded at run time and extend / call these by their original names.
-keep class com.github.catvod.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-dontwarn com.github.catvod.**
# Spider jars resolve Gson from the app class loader: the app never calls it, so R8 would otherwise strip or rename it.
-keep class com.google.gson.** { *; }
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod
-dontwarn com.google.gson.**
-dontwarn sun.misc.**

# AndroidSVG (Dolby badges on video cards).
-dontwarn com.caverock.androidsvg.**

# Media3 FFmpeg audio decoder: DefaultRenderersFactory loads FfmpegAudioRenderer by reflection and the library calls JNI.
-keep class androidx.media3.decoder.ffmpeg.** { *; }
-dontwarn androidx.media3.decoder.ffmpeg.**

# QuickJS (MusicFree plugins): the native library calls back into these classes by name, and the host object
# handed to the scripts is bound through reflection on its interface methods.
-keep class app.cash.quickjs.** { *; }
-keep interface com.rosenii.player.network.MusicHost { *; }
-dontwarn app.cash.quickjs.**
