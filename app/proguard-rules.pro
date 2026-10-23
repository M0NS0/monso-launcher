# Modelos de configuración serializados con kotlinx.serialization
-keep,includedescriptorclasses class com.monso.launcher.data.config.**$$serializer { *; }
-keepclassmembers class com.monso.launcher.data.config.** {
    *** Companion;
}
-keepclasseswithmembers class com.monso.launcher.data.config.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-dontwarn org.jetbrains.annotations.**
