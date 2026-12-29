# CrossProfile ProGuard / R8 rules
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Networking
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.shroud.crossprofile.core.model.**$$serializer { *; }
-keepclassmembers class com.shroud.crossprofile.core.model.** {
    *** Companion;
}

# Room Database entities & DAOs
-keep class com.shroud.crossprofile.data.db.** { *; }

# AI providers & data models
-keep class com.shroud.crossprofile.ai.** { *; }
-keep class com.shroud.crossprofile.core.model.** { *; }

# ONNX Runtime native bindings
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# WebView JavaScript interfaces
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
