# V60 Cinema Pro - ProGuard / R8 Rules

# Keep Kotlin metadata and coroutines internals
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

# Keep ML Kit Selfie Segmentation & Vision classes
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**

# Keep DataStore Preferences & ExifInterface
-keep class androidx.datastore.** { *; }
-keep class androidx.exifinterface.** { *; }

# Keep Coil image loader components
-keep class coil.** { *; }
-dontwarn coil.**

# Keep native OpenGL / MediaCodec / Camera2 entry points inside our app
-keepclassmembers class com.example.camera.** { *; }
-keepclassmembers class com.example.filters.** { *; }
-keepclassmembers class com.example.video.** { *; }
