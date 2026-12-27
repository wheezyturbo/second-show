# FFmpeg's side calls back into these by name.
-keep class io.github.anilbeesetti.nextlib.** { *; }
-dontwarn org.checkerframework.**
-dontwarn javax.annotation.**

# mpv's side calls back by name as well.
-keep class is.xyz.mpv.** { *; }

# smbj picks message handlers, ciphers and packets by reflection.
-dontobfuscate
-keep class com.hierynomus.** { *; }
-keep class net.engio.mbassy.** { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod
-dontwarn org.ietf.jgss.**
-dontwarn javax.el.**
-dontwarn org.slf4j.**
-dontwarn org.bouncycastle.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-keep class com.rapid7.client.dcerpc.** { *; }
-dontwarn org.apache.commons.**
-dontwarn com.google.errorprone.**
-dontwarn java.rmi.**
