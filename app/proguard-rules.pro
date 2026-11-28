# sshj / smbj / BouncyCastle use reflection and optional classes
-keep class net.schmizz.** { *; }
-keep class com.hierynomus.** { *; }
-keep class org.bouncycastle.** { *; }
-keep class com.github.mustachejava.** { *; }
-dontwarn net.schmizz.**
-dontwarn com.hierynomus.**
-dontwarn org.bouncycastle.**
-dontwarn org.slf4j.**
-dontwarn javax.el.**
-dontwarn org.ietf.jgss.**
-dontwarn sun.security.**
-dontwarn javax.naming.**
-dontwarn org.newsclub.**
-dontwarn com.jcraft.jzlib.**
-dontwarn org.joda.**
-dontwarn net.engio.mbassy.**
-keep class net.engio.mbassy.** { *; }
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-keep class fi.iki.elonen.** { *; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class it.ervisio.files.** {
    *** Companion;
}
-keepclasseswithmembers class it.ervisio.files.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Archives: libarchive is called through JNI; commons-compress/zip4j have optional codecs.
-keep class me.zhanghai.android.libarchive.** { *; }
-keep class org.apache.commons.compress.archivers.sevenz.** { *; }
-dontwarn org.apache.commons.compress.**
-dontwarn org.brotli.dec.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.objectweb.asm.**
-dontwarn org.tukaani.xz.**
-dontwarn net.lingala.zip4j.**
