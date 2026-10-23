# Monso Launcher

Launcher para Android, minimalista e inteligente, hecho a medida para un POCO X7 Pro (HyperOS).

- Pantalla de inicio con favoritas, abecedario en el borde y avisos bajo cada app.
- Cabecera con hora, agenda, tiempo y objetivos del día.
- Espacios (Personal, Trabajo, Concentración), cada uno con sus apps y sus avisos.
- Buscador universal: apps, contactos, ajustes, cálculos y conversiones.

## Instalar

Cada cambio en `main` se compila solo en GitHub Actions y publica una versión en
[Releases](../../releases) con el archivo `monso-launcher.apk`. Se instala encima de la
anterior sin perder la configuración.

## Desarrollo

- Kotlin + Jetpack Compose, minSdk 31, targetSdk 36.
- `./gradlew assembleRelease` genera el APK firmado con la clave de desarrollo de `app/`.

La clave de firma está en el repositorio porque es una app de uso personal. Si algún día se
publica, hay que sustituirla por una clave privada guardada en los secretos de GitHub.
