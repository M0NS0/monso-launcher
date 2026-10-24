# Modelos de configuración serializados con kotlinx.serialization
-keep,includedescriptorclasses class com.monso.launcher.data.config.**$$serializer { *; }
-keepclassmembers class com.monso.launcher.data.config.** {
    *** Companion;
}
-keepclasseswithmembers class com.monso.launcher.data.config.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-dontwarn org.jetbrains.annotations.**

# Vosk («Oye Monso») usa JNA, que enlaza las funciones nativas por nombre.
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keep class org.vosk.** { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**

# LiteRT-LM (cerebro del móvil): la parte nativa llama a sus clases y campos por nombre.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.gson.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn kotlin.reflect.**
