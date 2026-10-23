buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // AGP 9 trae Kotlin integrado; fijamos la versión de Kotlin para que coincida
        // con la de los plugins de Compose y de serialización.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.4.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
}
