# ---- kotlinx.serialization ----
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.eth3rain.customtailoring.**$$serializer { *; }
-keepclassmembers class com.eth3rain.customtailoring.** {
    *** Companion;
}
-keepclasseswithmembers class com.eth3rain.customtailoring.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ---- ONNX Runtime（JNI 回调）----
-keep class ai.onnxruntime.** { *; }

# ---- Filament / SceneView（JNI）----
-keep class com.google.android.filament.** { *; }
-keepclassmembers class * {
    @com.google.android.filament.utils.EntityInstance <methods>;
    @com.google.android.filament.utils.RemoveInstance <methods>;
    @com.google.android.filament.utils.Entity <methods>;
}
-keep class io.github.sceneview.node.** { *; }
-dontwarn io.github.sceneview.**
