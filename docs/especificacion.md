# Monso Launcher — Especificación y estado

*Actualizado: 24 de octubre de 2026 · Estado: versión 0.1.10 publicada (con «Oye Monso»); pendiente de probarlo con la voz real del cliente*

## 1. Visión
Launcher para Android, minimalista e inteligente, al estilo de Niagara, hecho a medida para el POCO X7 Pro del cliente. Pantalla de inicio limpia en negro y amarillo, información útil de un vistazo y el asistente «Monso»: entiende voz y texto, controla el móvil, resume las notificaciones y ayuda a cumplir los objetivos del día y a usar menos el móvil.

## 2. Contexto
| | |
|---|---|
| Dispositivo | POCO X7 Pro, edición de cuero negro y amarillo (HyperOS) |
| Uso | Personal. APK instalado a mano desde GitHub Releases, sin Google Play |
| Prioridades | 1) Personalización y usar menos el móvil · 2) Información de un vistazo · 3) Uso a una mano (secundario) |
| Repositorio | github.com/M0NS0/monso-launcher (privado) |

## 3. Estado

### Hecho (0.1.10, probado en emulador con el APK optimizado y firmado)
- **Inicio:** hora y fecha, el tiempo (Open-Meteo, por ubicación o ciudad), próximo evento y música con controles. Objetivos del día en la cabecera, widgets del espacio, resumen de avisos (con IA si está activada), sugerencias por hora del día (con auriculares, primero la app de música) y favoritas con su aviso debajo (responder, descartar y abrir).
- **Abecedario** en el borde con efecto ola y vibración. Ventana con las apps de la letra y cajón con todas las apps.
- **Espacios** Personal, Trabajo y Concentración, cada uno con sus favoritas, su filtro de avisos y sus widgets. Se cambia con dos dedos o tocando el nombre del espacio.
- **Concentración:** espacio propio con duración configurable, No molestar del sistema opcional y aviso al terminar.
- **Gestos:** arriba → Monso; abajo → notificaciones (o Monso, o nada); a los lados → cámara, teléfono, Monso u otra app; doble toque en un hueco → bloquear pantalla o Monso (opcional); mantener pulsado → personalizar. Los gestos usan siempre los ajustes actuales y reconocen también los deslizamientos muy rápidos.
- **Menú de cada app:** accesos directos (primero los fijados), renombrar, estilo de icono, favorita, ocultar, widget, límite diario, información y desinstalar.
- **«Añadir a la pantalla de inicio» desde otras apps:** los accesos (un chat de WhatsApp, una web) quedan en el menú de su app y se pueden quitar; los widgets se añaden al espacio actual.
- **Asistente Monso:**
  - Se abre deslizando hacia arriba, con el botón de encendido (Monso como asistente digital), desde el botón de ajustes rápidos, con ASSIST o diciendo «Oye Monso».
  - Con el móvil bloqueado, pide desbloquear antes de enseñar o hacer nada.
  - Entiende texto y voz (reconocimiento del sistema) y responde hablando (síntesis de voz).
  - **IA:** a elegir entre Claude (Anthropic) y Gemini (Google), con la clave del cliente cifrada en el móvil. Modelo rápido y modelo para usar apps configurables, con un botón para probar la clave.
  - **Sin IA:** entiende frases sencillas (abrir apps, alarmas, temporizadores, llamar, escribir, agenda, concentración, objetivos, música, el tiempo, búsquedas, cálculos y conversiones).
  - **Herramientas:** abrir apps, llamar, mensajes (respondiendo al aviso, por WhatsApp o por SMS), leer, responder y descartar avisos, alarmas, temporizadores, eventos, recordatorios, agenda, búsqueda web, navegación, linterna, volumen, No molestar, música, objetivos, espacios, concentración, límites, el tiempo, uso del móvil y ajustes.
  - **Control de otras apps** con el servicio de accesibilidad: lee la pantalla (y opcionalmente una captura), toca, escribe y desliza paso a paso, con una píldora de estado y un botón «Parar».
  - **Salvaguardas:** se para antes de pagar, no escribe contraseñas, PIN ni códigos, y no lee ni usa apps protegidas (banca y pagos detectadas solas, más las que elija el cliente).
  - Sigue trabajando aunque se cierre el panel; si no hay ninguna pantalla de Monso abierta, avisa con una notificación. Guarda un registro de lo que ha hecho.
- **«Oye Monso»** (opcional, apagado de serie; en Personalizar › Monso, junto a la voz):
  - Reconocimiento dentro del móvil con Vosk y el modelo pequeño en español (39 MB, se descarga al activarlo y se comprueba su huella). El audio nunca sale del móvil.
  - Solo reconoce cuando hay sonido y deja de hacerlo en charlas largas sin «oye»; se pausa con la pantalla apagada (salvo que se elija lo contrario), en llamadas y con Monso abierto.
  - «Monso» no está en el vocabulario del modelo: se compara cómo suena lo entendido («oye monzón», «oye mons o», «oye manso»…) y se miran las cinco lecturas alternativas del reconocedor.
  - «Enséñale cómo lo dices»: tres muestras con la voz del cliente para aprender cómo la entiende.
  - «Oye Monso, pon una alarma…» de corrido hace la orden directamente solo cuando la frase se ha oído con claridad; si no, abre Monso escuchando.
- **Bienestar:**
  - Uso del día por app (solo apps que se pueden abrir) y desbloqueos.
  - Límites diarios por app, con aviso encima de la app y las opciones «Salir» y «5 minutos más».
  - Recordatorio de objetivos tras 10 minutos en apps de ocio.
  - Pregunta de objetivos por la mañana (se deja para luego tocando fuera o con «atrás»), recordatorios a las horas elegidas y resumen por la noche.
- **Personalización:**
  - **Aspecto:** fondo (negro cálido, negro puro, grafito, cuero amarillo o fondo de pantalla), ocho acentos, cinco tipografías, cinco relojes, estilos de icono, packs de iconos de terceros, tamaño de texto, densidad y lado del abecedario.
  - **Inicio:** qué mostrar en la pantalla de inicio y número de favoritas.
  - **Apps:** ocultas y renombradas.
  - **Copia de seguridad:** exportar e importar toda la configuración en un archivo.
  - **Permisos:** centro de permisos.
- **Bienvenida** en tres pasos: pantalla de inicio, notificaciones y permisos de información.

### Pendiente
- Afinar «Oye Monso» con la voz real del cliente (con lo que diga en «Enséñale cómo lo dices»).
- Modo avanzado con Shizuku (tareas invisibles en segundo plano y gestos de HyperOS).

## 4. Dirección visual
Negro cálido #0B0B0A y superficies #141412 / #201F1C. Bordes #3A3832, texto #EFEBE1 y secundario #97928A. El acento por defecto es el amarillo POCO suave #E9C857, usado solo para lo importante. Etiquetas con letra matricial (Doto), reloj en Sofia Sans Condensed y texto en Hanken Grotesk. Iconos monocromos por defecto, para una pantalla tranquila. El icono de la app es una «M» de puntos amarillos.

## 5. Arquitectura
- **Base:** Kotlin + Jetpack Compose. minSdk 31, targetSdk 36, compileSdk 37. AGP 9.4.1, Kotlin 2.4.21 y Gradle 9.8.2.
- **Datos:** configuración en un JSON con escritura atómica (`ConfigStore`) y claves de IA cifradas con el almacén seguro de Android (`SecretStore`).
- **Componentes:** `MainActivity` (HOME), `AssistActivity` (ASSIST), escucha de notificaciones (avisos y sesiones de música), servicio de accesibilidad (app delante, avisos encima de otras apps y control de apps), servicio de voz en primer plano para «Oye Monso» (`WakeWordService`, tipo micrófono), botón de ajustes rápidos, receptor de alarmas y arranque, y anfitrión de widgets.
- **IA:** cliente propio para las API de Anthropic (Messages, con uso de herramientas) y de Gemini (generateContent, con llamadas a funciones), sin librerías externas.
- **Voz sin conexión:** Vosk 0.3.75 (con JNA) solo para arm64, modelo `vosk-model-small-es-0.42`.
- **Compilación y pruebas (GitHub Actions):**
  - `main` compila, pasa las pruebas unitarias y publica la versión en Releases. La firma se deriva del secreto `MONSO_SIGNING_PASSPHRASE` (siempre la misma clave, que nunca está en el repositorio).
  - `claude/compilar` solo comprueba que compila; `claude/qa` prueba el APK firmado en un emulador (capturas, errores y activación de «Oye Monso»).
  - `claude/voz` es el banco de pruebas de la frase: voces sintéticas en español (Piper) a varias velocidades y con ruido contra el mismo modelo; `tools/voz/evaluar.py` mide aciertos y falsas alarmas del detector.
  - Resultado del banco con la regla de la app: detecta el 85 % de los «Oye Monso» de las voces buenas, con un 3,3 % de falsas alarmas en frases hechas para confundirlo («Oye, Montse», «Oye, mozo», «Hoy en Monzón…»).

## 6. Limitaciones conocidas
- **HyperOS y gestos:** con un launcher de terceros, Xiaomi puede limitar la navegación por gestos. Las animaciones de cerrar apps y la pantalla de Recientes son las del sistema.
- **Ajustes restringidos:** al instalar el APK a mano, hay que permitir los ajustes restringidos para el acceso a notificaciones y la accesibilidad.
- **Batería en Xiaomi:** hay que permitir el inicio automático, «Mostrar ventanas emergentes en segundo plano» y, para «Oye Monso», batería «Sin restricciones».
- **IA:** necesita internet y la clave del cliente; el coste depende del uso. Usar apps por el cliente es la función que más gasta.
- **Botón de encendido:** que abra Monso depende de que HyperOS respete el asistente digital elegido.
- **«Oye Monso»:**
  - Android exige un aviso fijo y enseña el punto verde del micrófono mientras escucha.
  - Solo puede empezar a escuchar con Monso a la vista, así que tras reiniciar el móvil empieza al volver al inicio.
  - Gasta algo de batería con ruido de fondo, y bastante si se deja escuchando con la pantalla apagada.
  - Es un modelo pequeño: puede fallar o confundirse alguna vez, sobre todo con ruido.
