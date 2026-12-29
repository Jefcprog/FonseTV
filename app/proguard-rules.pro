-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.minimaltv.launcher.data.tmdb.**$$serializer { *; }
-keepclassmembers class com.minimaltv.launcher.data.tmdb.** {
    *** Companion;
}
-keepclasseswithmembers class com.minimaltv.launcher.data.tmdb.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.minimaltv.launcher.data.media.**$$serializer { *; }
-keepclassmembers class com.minimaltv.launcher.data.media.** {
    *** Companion;
}
-keepclasseswithmembers class com.minimaltv.launcher.data.media.** {
    kotlinx.serialization.KSerializer serializer(...);
}
