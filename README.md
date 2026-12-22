# Monso Launcher

Launcher para Android, minimalista e inteligente, hecho a medida para un POCO X7 Pro (HyperOS).
Negro y amarillo, pensado para ver lo importante de un vistazo y usar menos el móvil.

## Qué hace

- **Inicio**: hora, fecha, tiempo, próxima alarma, lluvia y batería cuando importan, próximo evento, música que
  suena (con su progreso) y objetivos del día.
  Favoritas con su último aviso debajo (leer, responder y descartar sin abrir la app).
- **Abecedario** en el borde con efecto ola; al soltar sobre una app, se abre. La lista de todas las apps marca las
  nuevas, las duales y sus avisos, y el buscador perdona erratas.
- **Espacios** (Personal, Trabajo, Concentración), cada uno con sus favoritas, sus avisos y sus widgets.
  Se cambia deslizando con dos dedos.
- **Monso, el asistente**: deslizando hacia arriba, con el botón de encendido, desde los ajustes rápidos
  o diciendo «Oye Monso» (opcional; se reconoce dentro del móvil, sin enviar audio a nadie).
  Entiende texto y voz y **conversa**: te contesta en voz alta y vuelve a escucharte hasta que le das las
  gracias, también encima de otras apps (en una burbuja).
  Con IA hace casi cualquier cosa: mensajes, llamadas, alarmas, eventos, recordatorios, música, wifi,
  bluetooth, brillo, modo silencio, capturas… y puede usar otras apps por ti tocando la pantalla.
  La IA puede ser Claude o Gemini con tu clave (lo más listo y rápido: contesta mientras escribe) o
  **el cerebro del propio móvil** (Gemma 4, gratis y sin internet); con Claude o Gemini, el cerebro del
  móvil se queda de reserva para cuando no hay conexión. Las órdenes claras se hacen al momento con
  cualquiera. Nunca paga, no escribe contraseñas ni códigos y no toca apps de banca.
- **Puente de Muse** (opcional, apagado de serie): Muse, el agente de otra máquina, usa el móvil a través de
  Monso por Tailscale y con una clave creada en el móvil, sin IA en el móvil ni API de pago; con los mismos
  límites que el asistente. Ver [docs/PUENTE-MUSE.md](docs/PUENTE-MUSE.md).
- **Bienestar**: uso del día, límites por app con aviso encima de la app, concentración con
  No molestar, pregunta de objetivos por la mañana, recordatorios y resumen por la noche.
- **Personalización**: fondo, color de acento, letra, reloj, iconos, tamaño, densidad, gestos, apps ocultas
  y renombradas, accesos directos y widgets de otras apps.

## Instalar

Cada cambio en `main` se compila solo en GitHub Actions y publica una versión en
[Releases](../../releases) con el archivo `monso-launcher.apk`. Se instala encima de la anterior
sin perder la configuración.

La firma se genera en cada compilación a partir del secreto `MONSO_SIGNING_PASSPHRASE`
(ver `tools/derive_keystore.py`): la misma frase da siempre la misma clave, y el repositorio no
contiene ninguna. Sin ese secreto el código se compila igual, pero el APK sale sin firmar.

## Primeros pasos en el móvil

1. Instala el APK y abre Monso. En la bienvenida, haz que sea la pantalla de inicio.
2. Da acceso a las notificaciones. Si Android dice que es un «ajuste restringido», abre la
   información de Monso, toca ⋮ y «Permitir ajustes restringidos».
3. En Personalizar › Monso: elige la IA (pega tu clave de Claude o Gemini; «En el móvil» o «Sin internet,
   el cerebro del móvil» descargan el cerebro, 2,6 GB, mejor con wifi), activa el servicio de accesibilidad (para usar apps, los interruptores y la
   burbuja de la conversación) y permite «Modificar ajustes del sistema» (brillo y rotación).
4. En Personalizar › Bienestar: da acceso al uso y pon tus límites.
5. Para «Oye Monso»: en Personalizar › Monso, actívalo (descarga el modelo de voz, 39 MB),
   toca «Enséñale cómo lo dices» y deja la batería de Monso «Sin restricciones».
6. Para que Muse use el móvil: en Personalizar › Monso › Puente de Muse (con Tailscale en el móvil); los pasos
   y la API están en [docs/PUENTE-MUSE.md](docs/PUENTE-MUSE.md), y el cliente en `tools/puente/movil.py`.

## Desarrollo

- Kotlin + Jetpack Compose, minSdk 31, targetSdk 36, compileSdk 37.
- `./gradlew assembleRelease` genera el APK (firmado si están `MONSO_KEYSTORE` y `MONSO_KEYSTORE_PASSWORD`).
- Pruebas unitarias: `./gradlew testDebugUnitTest` (se pasan también en cada compilación de `main`).
- Solo compilar, sin publicar versión: rama `claude/compilar` (resultado en la rama `ci-out`).
- Prueba en emulador: sube los cambios a la rama `claude/qa`; las capturas quedan en la rama `qa-out`.
- «Oye Monso»: el banco de voz (`tools/voz`) se lanza con la rama `claude/voz` y deja el informe en
  `voz-out`; `tools/voz/evaluar.py` mide el detector, que es el mismo que `voice/WakePhrase` en la app.
- Cerebro del móvil: las instrucciones y herramientas están en `app/src/main/assets/cerebro` y las usan tanto
  la app como el banco `tools/cerebro/banco.py` (Gemma 4 E2B con LiteRT-LM en el procesador del servidor).
  Se lanza con la rama `claude/cerebro` y deja el informe en `cerebro-out`.
