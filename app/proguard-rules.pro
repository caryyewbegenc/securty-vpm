# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.securevpn.client.**$$serializer { *; }
-keepclassmembers class com.securevpn.client.data.model.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# AndroidX Security Crypto
-keep class androidx.security.crypto.** { *; }
-dontwarn com.google.crypto.tink.**

# Uncomment if embedding libv2ray.aar or libbox.aar
# -keep class libv2ray.** { *; }
# -keep class go.** { *; }
# -keep class io.nekohasekai.libbox.** { *; }
