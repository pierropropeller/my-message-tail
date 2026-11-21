# OkHttp
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# Services are referenced from the manifest only
-keep class app.xiaoweiba.a11y.AutoSendService { *; }
-keep class app.xiaoweiba.collect.MediaListenerService { *; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class app.xiaoweiba.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.xiaoweiba.**$$serializer { *; }
