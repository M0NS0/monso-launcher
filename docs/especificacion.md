# Monso Launcher — Especificación y estado

*Actualizado: 29 de noviembre de 2026 · En preparación: más fluidez (abecedario, iconos en disco) y sin el cerebro dentro del móvil (Gemma), para que el móvil vaya ligero; ver «Fluidez y sin el cerebro del móvil». Publicada: la versión con Monso en tiempo real con Claude y Gemini (la anterior, 0.1.59, trajo las veinticinco mejoras). Tras la segunda ronda de opiniones de quienes lo usan: fondos nuevos (el cuero amarillo, ahora con granulado de piel) y cualquier color, relojes de verdad distintos, concentración con la duración a mano, objetivos fijos (cada día, entre semana…), más de 7 favoritas, webs en el inicio, el resumen del día a la hora que se quiera y el tiempo de pantalla en el inicio. Sigue la conversación por voz en tiempo real, las órdenes dichas de cualquier forma al momento y la pregunta «¿a cuál?» con contactos parecidos. Probado en el emulador escribiendo, tocando y hablando*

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

### Hecho (0.1.56, probado en emulador con el APK optimizado y firmado; la conversación hablada, con la versión de depuración)
- **Inicio:** hora y fecha, el tiempo (Open-Meteo, por ubicación o ciudad), próximo evento y música con controles. Objetivos del día en la cabecera, tiempo de pantalla de hoy (bienestar digital: tiempo, desbloqueos y la app que más; tocarlo abre el detalle), widgets del espacio, resumen de avisos (con IA si está activada), sugerencias por hora del día (con auriculares, primero la app de música) y favoritas con su aviso debajo (responder, descartar y abrir).
  - **Favoritas:** hasta 14 por espacio, apps y webs. Si no caben con el espacio entre apps elegido, se juntan un poco las filas y, si aún no caben, se ponen en dos columnas (con el número de avisos, sin la línea del aviso); antes, las que no cabían no salían.
  - **Webs en el inicio** sin pasar por Chrome: las de Google con un toque (Google, Gmail, Drive, Calendar, Classroom, Docs, Fotos, Traductor, Keep, Gemini) o cualquier dirección, desde Personalizar › Inicio o el menú de cualquier navegador. Se abren en el navegador; mantener pulsada una para cambiarla o quitarla.
- **Abecedario** en el borde con efecto ola y vibración. Ventana con las apps de la letra y cajón con todas las apps, con «Cerrar» siempre a la vista y que se cierra deslizando hacia abajo (en HyperOS el gesto de atrás no siempre llega a otro launcher, y antes la × se iba al saltar a una letra).
- **Espacios** Personal, Trabajo y Concentración, cada uno con sus favoritas (apps y webs, en el orden que se quiera), su filtro de avisos y sus widgets. Se cambia con dos dedos o tocando el nombre del espacio.
- **Concentración:** espacio propio, No molestar del sistema opcional y aviso al terminar. Al entrar desde el inicio pregunta cuánto tiempo (las típicas, o de 5 en 5 minutos hasta 12 horas; se puede quitar la pregunta) y, en marcha, tocar el nombre del espacio arriba deja alargarla (+15, +30, +1 h), acortarla o terminarla. Por voz, como antes («concéntrate dos horas»).
- **Gestos:** arriba → Monso; abajo → notificaciones (o Monso, o nada); a los lados → cámara, teléfono, Monso u otra app; doble toque en un hueco → bloquear pantalla o Monso (opcional); mantener pulsado → personalizar. Los gestos usan siempre los ajustes actuales y reconocen también los deslizamientos muy rápidos.
- **Menú de cada app:** accesos directos (primero los fijados), renombrar, estilo de icono, favorita, ocultar, widget, límite diario, información y desinstalar.
- **«Añadir a la pantalla de inicio» desde otras apps:** los accesos (un chat de WhatsApp, una web) quedan en el menú de su app y se pueden quitar; los widgets se añaden al espacio actual.
- **Asistente Monso:**
  - Se abre deslizando hacia arriba, con el botón de encendido (Monso como asistente digital), desde el botón de ajustes rápidos, con ASSIST o diciendo «Oye Monso».
  - Con el móvil bloqueado, pide desbloquear antes de enseñar o hacer nada.
  - Entiende texto y voz (reconocimiento del sistema) y responde hablando (síntesis de voz).
  - **IA:** Claude (Anthropic) o Gemini (Google), con la clave del cliente cifrada en el móvil, con modelo rápido y modelo para usar apps configurables y un botón para probar la clave. Sin conexión no hay IA: se hacen las órdenes al momento (ver abajo) y, para lo demás, Monso dice que necesita internet y qué sí puede hacer. El cerebro dentro del móvil (Gemma) se quitó el 29 de noviembre para que el móvil vaya fluido (ver «Fluidez»).
  - **Sin IA:** entiende frases sencillas (abrir apps, alarmas, temporizadores, llamar, escribir, agenda, concentración, objetivos, música, el tiempo, búsquedas, cálculos y conversiones).
  - **Herramientas:** abrir apps, llamar, mensajes (respondiendo al aviso, por WhatsApp o por SMS), leer, responder y descartar avisos, alarmas, temporizadores, eventos, recordatorios, agenda, búsqueda web, navegación, linterna, volumen, modo de sonido (normal, vibración, silencio), No molestar, brillo, interruptores (wifi, bluetooth, datos, modo avión, ubicación, rotación, ahorro de batería, punto de acceso y modo oscuro), acciones del sistema (bloquear, captura, notificaciones, ajustes rápidos, recientes, inicio y atrás), estado del móvil (batería, conexión, espacio y sonido), leer la pantalla, música, objetivos, espacios, concentración, límites, el tiempo, uso del móvil y ajustes.
  - Las herramientas que ven Claude y Gemini están en `assets/cerebro/herramientas.json`. Las fechas se pueden dar como las dice el cliente («mañana a las 5 de la tarde», «el viernes a las 10», «dentro de 20 minutos»).
  - **Control de otras apps** con el servicio de accesibilidad: lee la pantalla (y opcionalmente una captura), toca, escribe y desliza paso a paso, con una píldora de estado y un botón «Parar».
  - **Salvaguardas:** se para antes de pagar, no escribe contraseñas, PIN ni códigos, y no lee ni usa apps protegidas (banca y pagos detectadas solas, más las que elija el cliente).
  - Sigue trabajando aunque se cierre el panel; si no hay ninguna pantalla de Monso abierta, avisa con una notificación. Guarda un registro de lo que ha hecho.
- **Órdenes al momento** (sin internet y sin IA, y también con Claude o Gemini, para no esperar a la nube):
  - Al cambiar una alarma, el Reloj de Google se abre al quitar la anterior: Monso lo cierra solo en cuanto aparece.
  - Las órdenes claras del día a día se hacen al momento, sin pasar por la IA (y quedan en la conversación): alarmas con hora y sus cambios («mejor a las 8»), temporizadores, música, volumen y brillo (también «al 50 %»), wifi, bluetooth, datos, modo avión, ubicación, rotación, ahorro de batería, punto de acceso, modo oscuro, No molestar, silencio y vibración, capturas, bloquear, notificaciones, ajustes rápidos, la batería, el tiempo, la agenda, leer los avisos, llamar, mensajes («dile a Laura que…»), rutas, búsquedas, concentración, objetivos, espacios, ajustes, la hora, la fecha, la linterna y abrir apps. «Pon una alarma» sin hora pregunta la hora. Si la frase dice varias cosas («y luego…»), la entiende la IA.
  - **Dichas de otra forma, igual de rápido:** antes de buscar la orden, Monso lleva la frase a su forma de siempre («¿me pones el despertador a las 7?», «¿puedes subir el volumen, porfa?», «enciéndeme la linterna», «pásala», «quiero escuchar a Rosalía», «quiero hablar con Laura», «contéstale a Pablo que ahora voy», «¿hará frío mañana?», «quiero ir al Mercadona», «entra en WhatsApp»…), así que se hacen al momento, sin la IA. Hay unas 250 formas probadas, y otras tantas que no son órdenes para ya («llama a Laura mañana», «cuando salga del trabajo…», «tengo que llamar al médico») siguen yendo a la IA. Lo que se dice en un mensaje queda tal cual, sin el «por favor» del final.
  - **Contactos parecidos:** al llamar o escribir, si varios contactos encajan igual («Laura» con cuatro Lauras), Monso no elige a ciegas: pregunta a cuál («Tengo 4 contactos que se parecen a «Laura»: Laura García, Laura Martín, Laura Pérez y Laura (Trabajo). ¿A cuál llamo?»), con las opciones para tocar y «Ninguno». Se contesta tocando o hablando («la segunda», «Laura Martín», «la del trabajo», «acabado en 4521», «ninguno»); si la respuesta aún vale para varios, vuelve a preguntar solo entre esos, y si se pide otra cosa, olvida la pregunta y atiende lo nuevo. Hablando, sigue escuchando la respuesta aunque no haya conversación seguida. Si uno encaja mejor que los demás («Laura Martín», o «Ana» con Ana López y Anabel), va directo. Con el mismo nombre se distinguen por el final del número; los favoritos salen primero; «mi madre» encuentra también «Mamá». Más de cinco: dice los primeros y pide el apellido.
  - Hablando, las órdenes que no suelen continuar («apaga el wifi», «sube el volumen») se hacen en cuanto se oyen, sin esperar a que acabe el reconocimiento de voz.
  - Las horas, fechas y duraciones se entienden tal como se dicen («a las 6 y cuarto de la tarde», «dentro de 20 minutos», «media hora», «el viernes»).
  - El tiempo incluye la previsión de mañana, la probabilidad de lluvia y si conviene paraguas (lo decide Monso con los datos, no la IA).
  - Si tras usar una herramienta no dice nada, Monso dice el resultado («Alarma puesta a las 7:00»).
  - Pagos, Bizum y transferencias se rechazan siempre, antes de llegar a la IA.
- **Conversación por voz** (Personalizar › Monso › Voz › «Conversación seguida», encendida de serie):
  - Tras contestar en voz alta, Monso vuelve a escuchar; recuerda lo dicho («pon una alarma a las 7» → «mejor a las 7 y media» cambia esa alarma en vez de poner otra; si la app de reloj no deja quitar la anterior, lo dice).
  - **Escucha continua** (Android 13 o más, «Escucha continua», encendida de serie): el micrófono queda abierto toda la conversación, sin cortes entre frases, con cancelación de eco y supresión de ruido. Se le puede interrumpir: si le hablas mientras habla, se calla y te escucha (lo que queda de esa respuesta ya no lo dice); lo que digas mientras piensa lo atiende al acabar. Su propia voz colándose por el micrófono no cuenta como orden. Si el reconocimiento continuo no funciona en el móvil, vuelve solo a la escucha por turnos.
  - **Respuestas en tiempo real:** dice cada frase de la respuesta en cuanto el modelo la ha escrito, sin esperar al final, y en Monso se ve la respuesta mientras se escribe.
  - **La app de delante, con la voz y al momento** (sin modelo, como Voice Access): «toca Ajustes», «pulsa enviar», «entra en el chat de Laura», «escribe hola qué tal» (y «…y envíalo»), «envía», «baja», «sube», «desliza a la izquierda» y «atrás». Busca en la pantalla lo que más se parece a lo dicho; no toca botones de pago, no escribe contraseñas y no actúa en apps protegidas.
  - Termina al darle las gracias («gracias», «nada más», «ya está», «adiós»…), tras 30 segundos callado, con «Terminar» en el aviso fijo o cerrando Monso a mano.
  - Mientras habla, baja el volumen de la música (hasta que acaba de decirlo todo).
  - Si el móvil puede reconocer la voz por sí mismo, se usa ese reconocedor (sin internet); si no, el de Google.
- **Segundo plano:**
  - La conversación sigue aunque Monso se cierre para usar otra app o lo dejes: aparece una burbuja abajo, encima de cualquier app, con lo que oye o dice y una × para terminar (tocarla abre Monso). Un servicio en primer plano mantiene el micrófono disponible.
  - «Oye Monso» encima de otra app (con el móvil desbloqueado) empieza la conversación directamente en la burbuja, sin tapar lo que estás usando. En la pantalla de inicio se abre Monso entero.
  - Wifi, bluetooth, datos y demás interruptores se cambian desde los ajustes rápidos con el servicio de accesibilidad (Android no deja hacerlo a las apps directamente); si no lo encuentra, abre el ajuste para que lo cambies tú. El brillo y la rotación necesitan el permiso «Modificar ajustes del sistema».
  - La píldora y la burbuja dejan pasar los toques mientras Monso toca la pantalla y se esconden en las capturas.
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
  - Pregunta de objetivos por la mañana (se deja para luego tocando fuera o con «atrás»), recordatorios a las horas elegidas y resumen del día a la hora que se elija (21:30 de serie).
  - **Objetivos:** el «+» del inicio abre una tarjeta con el teclado listo (antes el cuadro no dejaba escribir). Pueden ser solo de hoy o **fijos**: cada día, entre semana, los fines de semana o los días que se elijan; se ponen solos su día sin escribirlos (Personalizar › Bienestar › Objetivos fijos). Mantener pulsado uno: quitarlo de hoy, dejar de repetirlo o hacer que se repita. También escrito o por voz: «añade estudiar a mis objetivos de lunes a viernes», «leer todos los días».
- **Personalización:**
  - **Aspecto:** fondos con muestra de cómo queda cada uno: negro cálido, negro puro, grafito, azul noche, verde bosque, burdeos, papel (claro), cuero amarillo (el del POCO, con granulado de piel), cuero negro, cuero marrón, un color propio y el fondo de pantalla del móvil (con cuánto oscurecerlo). Catorce acentos y cualquier otro color (tono, intensidad y claridad); en fondos claros, el acento se oscurece solo para que se lea. Cinco tipografías, cinco relojes (cada uno con su muestra; «Condensado» fino y «Grueso» negro: antes salían iguales porque las fuentes variables se dibujaban todas con el grosor normal, y ahora va un archivo por grosor), estilos de icono, packs de iconos de terceros, tamaño de texto, densidad y lado del abecedario.
  - **Inicio:** qué mostrar en la pantalla de inicio, número de favoritas (hasta 14) y webs en el inicio.
  - **Apps:** ocultas y renombradas.
  - **Copia de seguridad:** exportar e importar toda la configuración en un archivo.
  - **Permisos:** centro de permisos.
- **Bienvenida** en tres pasos: pantalla de inicio, notificaciones y permisos de información.
- **Diagnóstico** (Personalizar › Monso, al final): «Compartir el diagnóstico» prepara un informe con la versión, el móvil y su chip, la memoria (y cuánta ocupa Monso), la IA elegida, el reconocimiento de voz, las últimas órdenes sencillas que no se entendieron al momento y tuvo que hacer la IA (con lo que tardaron; sin llamadas, mensajes, citas, rutas ni búsquedas), para añadir esas formas y que vayan al momento, y el registro de Monso (Android solo deja leer el de la propia app; no lleva claves ni mensajes), y abre «Compartir» para mandarlo.

### Veinticinco mejoras tras la 0.1.56 (11 de noviembre)
- **Inicio, de un vistazo:**
  1. **Próxima alarma** bajo la hora («Alarma 07:30»), si suena en menos de un día; tocarla abre la alarma en su app. Se puede quitar en Personalizar › Inicio.
  2. **Batería cuando importa:** cargando, con cuánto le falta («Cargando 82 % · llena en 35 min»; «Cargada» al 100 %), o baja (20 % o menos, en el color de acento). Se puede quitar.
  3. **Lluvia:** «Lluvia 60 %» bajo la hora si la probabilidad de hoy es del 40 % o más (con el tiempo activado); tocarla abre el tiempo.
  4. **Próximo evento con el día bien dicho:** «mañana», «pasado mañana» o el día de la semana (antes todo lo que no era hoy salía «mañana»); en curso, «hasta las 11:30»; a menos de tres horas, en horas aunque sea pasada la medianoche; y «en 1 min» en vez de «en 0 min».
  5. **Música:** una línea fina en la tarjeta que avanza con la canción (si la app dice la duración).
  6. **Música en pausa:** desaparece de verdad a los 15 minutos (antes solo se miraba al cambiar algo en la sesión y se podía quedar para siempre).
  7. **Reloj de 12 horas** con «a. m.» / «p. m.» en pequeño.
- **Apps y búsqueda:**
  8. **Búsqueda que perdona erratas** («spotfy», «whatsaap», «instagarm», «calnedario»): una letra de más, de menos, cambiada o dos al revés. Puntúan poco, así que salen detrás y Monso nunca abre una app por una errata al hablarle.
  9. **Las apps renombradas se encuentran también por su nombre de siempre**, en el buscador de Monso y en los selectores de apps (que además ordenan por parecido).
  10. **Apps nuevas:** «nueva» junto al nombre los tres días después de instalarla, en la lista de todas las apps y en la ventana de la letra.
  11. **Avisos en la lista de todas las apps:** el número de avisos pendientes junto a cada app (los del espacio de ahora).
  12. **Apps duales de Xiaomi y espacio privado:** salen como «doble» (y un «2» en favoritas) o «privado» (con candado), en vez de todas como «trabajo» con el maletín.
  13. **Icono «letra»** con la inicial del nombre que le has puesto (antes, la del original).
  14. **Iconos al día:** al actualizar una app o un pack de iconos, su icono nuevo se ve ya, sin reiniciar Monso.
- **Hojas (Personalizar, Monso, selectores):**
  15. **Se cierran deslizando hacia abajo desde cualquier parte** de su contenido cuando está arriba del todo (no solo desde el asa): la hoja sigue al dedo y, al soltar, se cierra si ha bajado bastante o rápido, o vuelve a su sitio. Útil porque en HyperOS el gesto de «atrás» no siempre llega a otro launcher.
  16. **Se van bajando** al cerrarlas (tocando fuera, con «Cerrar», el asa o deslizando), en vez de desaparecer de golpe.
- **Más fluido:**
  17. **Avisos en ráfagas:** se leen como mucho una vez cada 150 ms, y si no cambia nada de lo que se ve (una descarga que avanza) el inicio no se redibuja.
  18. **Sugerencias** calculadas al cambiar algo o una vez por minuto, no en cada redibujado (miraban los auriculares cada vez).
  19. **Resumen de avisos con IA:** si se quita un aviso del que habla, el resumen deja de verse al momento (antes podía seguir hasta minuto y medio hablando de algo que ya no estaba).
- **Configuración a salvo:**
  20. **Copia de la última configuración buena** (`config.bueno.json`): si el archivo se estropea o una versión no lo entiende, se recupera de ella en vez de empezar de cero, y el archivo estropeado se aparta (`config.roto-….json`) en vez de pisarse.
  21. **Se revisa al cargarla y al restaurarla:** espacio activo fuera de rango, sin espacios, favoritas repetidas, número de favoritas, tamaño de letra, horas o límites imposibles… se arreglan sin tocar lo demás.
  22. **Restaurar solo acepta copias de Monso:** antes cualquier JSON valía («{}» lo dejaba todo de serie).
  23. **«Deshacer la restauración»** en Personalizar › Permisos › Copia de seguridad, durante un día.
  24. **La copia lleva la fecha en el nombre** (`monso-configuracion-2026-11-11.json`), para que una nueva no pise a la anterior.
- **Diagnóstico:**
  25. **Último cierre inesperado:** si Monso se cierra por un fallo, queda apuntado (versión, hilo y dónde falló, sin datos personales) y va en «Compartir el diagnóstico» aunque haya pasado tiempo; también dice si la configuración se cargó normal, de la copia o de serie.
- Pruebas unitarias nuevas: búsqueda con erratas, cuándo es un evento, textos de la línea de estado y revisión de la configuración.

### Monso en tiempo real con Claude y Gemini (12 de noviembre)
El cerebro del móvil ocupa unos 2 GB mientras está cargado y tarda en cargarse y en leer sus instrucciones, así que Monso pasa a usar Claude o Gemini siempre que hay internet y deja el cerebro del móvil solo para cuando no la hay. Lo elige el cliente en Personalizar › Monso.
- **Respuestas que se oyen mientras se escriben:** con Claude y Gemini la respuesta llega por partes (streaming) y Monso dice cada frase en cuanto está completa, como ya hacía con el cerebro del móvil.
- **Lo que no cambia, en caché:** las instrucciones de Monso y sus herramientas son siempre las mismas y van primero; el contexto del momento (fecha y hora, espacio, próximo evento, tiempo, música, app delante y avisos) va dentro de la petición y solo cuando ha cambiado. Así Claude guarda en caché todo lo anterior (prompt caching) y Gemini lo reaprovecha solo: cada petición lee de nuevo solo lo último, que es más rápido y más barato.
- **Conexión preparada:** al abrir Monso o empezar a hablarle se calienta la conexión y la caché (con Claude, una petición que no escribe nada; como mucho una cada 4 minutos), para que la primera respuesta no espere al saludo con el servidor.
- **Sin pensar de más:** Haiku contesta sin pensar antes (es lo más rápido); Sonnet y Opus piensan lo justo («effort» bajo) y lo que piensan se les devuelve tal cual en la conversación, como pide la API; Gemini 3 con el pensamiento al mínimo y Gemini 2.5 Flash sin él.
- **Órdenes claras al momento con cualquier IA:** antes, con Claude o Gemini, toda frase iba a la nube; ahora las órdenes claras del día a día (alarmas, volumen, wifi, llamar, mensajes…) se hacen al momento, sin internet, igual que con el cerebro del móvil, y quedan en la conversación para que la IA sepa lo que ha pasado.
- **Una vuelta menos:** una orden sencilla que hace la IA (una alarma, un recordatorio) se contesta con su resultado en cuanto está hecha, sin esperar a que la IA lo cuente.
- **Conversación más ligera:** tras 10 minutos sin hablar se empieza de cero, y como mucho se guardan los últimos 36 mensajes.
- **Sin conexión, el cerebro del móvil:** contestaba él cuando no había internet. Se quitó el 29 de noviembre (ver la sección siguiente).
- **Instrucciones nuevas para la nube:** Monso habla en español, corto y sin saludos ni «¿algo más?», decide lo que pueda sin preguntar, copia nombres y textos tal cual, contesta él las preguntas generales y solo busca en internet lo que cambia (resultados, noticias, precios, horarios); nunca paga ni toca la banca.
- Pruebas unitarias nuevas (`CloudStreamTest`): eventos de las respuestas por partes de Claude y Gemini (texto, herramientas, pensamiento, errores, rechazos y bloqueos), la caché y el pensamiento de cada modelo, y la petición que calienta la caché.

### Fluidez y sin el cerebro del móvil (29 de noviembre)
Tras el análisis «¿por qué no ha funcionado?» (pre-mortem), el cliente pidió que el móvil vaya «como si estuviera deslizando fotos» y eligió quitar el cerebro del móvil y quedarse con la nube y las órdenes al momento.
- **Abecedario sin tirones:** al deslizar el dedo por las letras, solo se vuelven a dibujar las letras (la ola se calcula al dibujar) y la burbuja de la letra se mueve sin volver a componerse. Antes, cada movimiento del dedo volvía a componer toda la pantalla de inicio (reloj, favoritas, avisos y widgets) y las 28 letras.
- **Inicio que no rehace cuentas:** los avisos del espacio, los importantes y los agrupados por app se calculan solo cuando cambian (antes, en cada vuelta, también con el reloj de cada minuto).
- **Iconos guardados en disco:** cada icono, ya con su forma y su pack, se guarda en la caché de la app y se carga de ahí al arrancar, en segundo plano. Al abrir Monso tras cerrarlo Android, los iconos salen ya hechos en vez de dibujarse otra vez uno a uno. Se renuevan solos al actualizar la app o el pack, y si pasan de 1.500 se borran y se rehacen.
- **Sin el cerebro del móvil (Gemma):** la IA es Claude o Gemini con conexión; sin ella, las órdenes al momento y, para lo demás, Monso dice que necesita internet y qué sí puede hacer. Si la nube no responde (caída o saturada), lo mismo, con el motivo entre paréntesis.
  - El APK pasa de 38 MB a unos 16 MB (la librería del cerebro eran 22 MB) y Monso deja de tener que reservar unos 2 GB de memoria en el mismo proceso que la pantalla de inicio, que es lo que puede hacer que HyperOS lo cierre.
  - Quien tenía elegido «En el móvil» pasa solo a Claude o Gemini si tiene su clave (o a «Sin IA» si no). Al arrancar, en segundo plano, se borra el archivo descargado del cerebro (2,6 GB) y su descarga si estaba a medias.
  - Para que las órdenes de siempre vayan cada vez más al momento, se siguen apuntando las que han tenido que ir a la IA (en el diagnóstico) y se añaden sus formas. No se añaden mil órdenes a ciegas: las que de verdad dice el cliente.
- **Diagnóstico:** dice cuánta memoria ocupa Monso.
- **Medido en el emulador** (`qa.yml` con `app_de: main` para el antes, mismas pruebas): al deslizar por el abecedario, el trabajo de la app por fotograma baja de 11,5 ms a 5,1 ms de mediana y de 80 ms a 43 ms en el 10 % peor; los fotogramas que pasan de 16 ms, de 38 a 22 de 90. La memoria de Monso al empezar, igual (unos 44 MB). El emulador dibuja sin GPU, así que solo cuenta el trabajo del hilo de la app (`fluidez-abecedario.txt`); en el móvil, con la GPU, todo va más rápido.
- **Consejo para HyperOS** (no depende de Monso): en Opciones de desarrollador, poner las tres «Escala de animación» a 0,5x hace que abrir y cerrar apps se sienta el doble de rápido; esas animaciones son del sistema y un launcher no las puede cambiar.

### Pendiente
- Que el cliente ponga su clave de Claude (console.anthropic.com; con Haiku 5.5, lo más rápido y barato) o de Gemini en Personalizar › Monso y pruebe lo rápido que contesta.
- Un perfil de arranque propio (baseline profile) para que el inicio vaya fino desde el primer momento tras cada actualización.
- Que el cliente pruebe a hablarle a su manera y la pregunta «¿a cuál?» con sus contactos; con su diagnóstico (la lista de órdenes que han tenido que pasar por la IA), añadir las formas que aún no vayan al momento.
- Comprobar en el POCO que el abecedario y el inicio van fluidos con la versión nueva.
- Probar en el POCO la escucha continua: que la cancelación de eco quite la voz de Monso por el altavoz (para poder interrumpirle) y que el reconocedor de HyperOS admita la sesión continua.
- Afinar «Oye Monso» con la voz real del cliente (con lo que diga en «Enséñale cómo lo dices»).
- Modo avanzado con Shizuku: usar apps de verdad en segundo plano (en una pantalla virtual, sin tapar lo que estás usando) y gestos de HyperOS.

## 4. Dirección visual
Negro cálido #0B0B0A y superficies #141412 / #201F1C. Bordes #3A3832, texto #EFEBE1 y secundario #97928A. El acento por defecto es el amarillo POCO suave #E9C857, usado solo para lo importante. Etiquetas con letra matricial (Doto), reloj en Sofia Sans Condensed y texto en Hanken Grotesk. Iconos monocromos por defecto, para una pantalla tranquila. El icono de la app es una «M» de puntos amarillos.

## 5. Arquitectura
- **Base:** Kotlin + Jetpack Compose. minSdk 31, targetSdk 36, compileSdk 37. AGP 9.4.1, Kotlin 2.4.21 y Gradle 9.8.2.
- **Datos:** configuración en un JSON con escritura atómica (`ConfigStore`) y claves de IA cifradas con el almacén seguro de Android (`SecretStore`).
- **Componentes:** `MainActivity` (HOME), `AssistActivity` (ASSIST), escucha de notificaciones (avisos y sesiones de música), servicio de accesibilidad (app delante, avisos encima de otras apps y control de apps), servicio de voz en primer plano para «Oye Monso» (`WakeWordService`, tipo micrófono), botón de ajustes rápidos, receptor de alarmas y arranque, y anfitrión de widgets.
- **IA:** cliente propio para las API de Anthropic (Messages, con uso de herramientas) y de Gemini (generateContent, con llamadas a funciones), sin librerías externas.
  - Respuestas por partes con server-sent events (`Http.stream`, `SseReader`): `AnthropicStream` junta los eventos de Claude (texto, llamadas, pensamiento con su firma) y `GeminiStream` los trozos de `streamGenerateContent` (con la firma del pensamiento en cada llamada).
  - `AnthropicApi.body` marca para caché el sistema y el último mensaje y elige el pensamiento según el modelo (`thinkingFor`); `GeminiApi.body` hace lo mismo para Gemini. `warm()` calienta conexión y caché.
  - En el asistente, sin internet validado no se llama a la nube: se hacen las órdenes al momento y se dice qué sí se puede hacer (`Assistant.OFFLINE`).
- **Voz sin conexión:** Vosk 0.3.75 (con JNA) solo para arm64, modelo `vosk-model-small-es-0.42`.
- **Iconos:** `IconCache` guarda en memoria (LRU) y en disco (`cache/iconos`, PNG por app, forma y pack, con la versión de la app y del pack en el nombre).
- **Conversación:** `Talk` (escuchar → pensar → hablar → escuchar) con `TalkService` (primer plano, tipo micrófono) y la burbuja del servicio de accesibilidad.
  - `LiveListener`: escucha continua con la sesión segmentada del reconocedor de Android 13 (`EXTRA_SEGMENTED_SESSION`), alimentada con audio propio (`AudioRecord` de comunicación con `AcousticEchoCanceler` y `NoiseSuppressor`, por una tubería). Si en 5 segundos no arranca, o si oye voz sin entender nada, prueba con el reconocedor de Google y, si tampoco, vuelve a la escucha por turnos.
  - `SentenceStream`: corta en frases lo que el modelo escribe (sin cortar en «3.5», «p. m.» o «p. ej.», y sin leer nunca una llamada escrita como texto) para decir cada una en cuanto está completa; `Speaker` las pone en cola y avisa cuando acaba todo.
  - `ScreenCommands`: las órdenes de pantalla y el elemento que mejor encaja con lo dicho (igual, empieza igual, contiene esas palabras…).
- **Compilación y pruebas (GitHub Actions):**
  - `main` compila, pasa las pruebas unitarias y publica la versión en Releases. La firma se deriva del secreto `MONSO_SIGNING_PASSPHRASE` (siempre la misma clave, que nunca está en el repositorio).
  - `claude/compilar` solo comprueba que compila; `claude/qa` prueba el APK firmado en un emulador (capturas, errores y activación de «Oye Monso»).
  - `claude/voz` es el banco de pruebas de la frase: voces sintéticas en español (Piper) a varias velocidades y con ruido contra el mismo modelo; `tools/voz/evaluar.py` mide aciertos y falsas alarmas del detector.
  - Resultado del banco con la regla de la app: detecta el 85 % de los «Oye Monso» de las voces buenas, con un 3,3 % de falsas alarmas en frases hechas para confundirlo («Oye, Montse», «Oye, mozo», «Hoy en Monzón…»).
  - La prueba en emulador va en dos máquinas: una con la fluidez del abecedario y la memoria, las pantallas, las órdenes de pantalla escritas («toca Batería», «atrás») y «Oye Monso» (`qa-out`); y otra con una conversación hablada de verdad (`qa-voz-out`): frases en español sintetizadas con Piper que Monso oye con la escucha continua, sin tocar nada entre una y otra («pon una alarma a las siete y media», «¿me pones el despertador a las ocho y cuarto?», «llama a Laura» → «ninguna, déjalo», «abre los ajustes», «toca Google», «vuelve atrás», «muchas gracias»). La primera también prueba, con tres contactos «Laura», que pregunte a cuál llamar o escribir, que tocar «Ninguno» cancele y que «la segunda» envíe el mensaje a la segunda; y lo de la segunda semana de uso: un objetivo fijo con el «+», cerrar la lista de apps, una web en el inicio que abre el navegador, 11 favoritas a la vista, el tiempo de pantalla, el resumen a las 23:00, la concentración (cuánto, alargarla y terminarla) y capturas de los fondos y relojes.
  - El emulador deja mudo el micrófono, así que para la conversación hablada se usa la versión de depuración, que puede «oír» las frases desde archivos (`TestMic`, que no existe en la versión publicada); el reconocedor de voz del sistema, la conversación, las órdenes y la voz de Monso son los de verdad. Con ella salió que «a las 7:30» escrito con cifras (como lo pone el reconocedor) ponía la alarma a las 7:00. También se prueba una orden dicha de otra forma («¿Me pones el despertador a las ocho y cuarto?») y, con tres contactos «Laura» creados en el emulador, que pregunte a cuál y entienda la respuesta (escrita, tocada y hablada). Se puede lanzar solo una parte (`gh workflow run qa.yml -f partes='["voz"]'`).
  - Tiempo real por voz, lo investigado (25 de octubre): la voz en directo de Gemini (Live API) no es una opción gratis aquí, porque sus condiciones solo permiten los servicios de pago a quien da servicio a usuarios del Espacio Económico Europeo, Suiza o el Reino Unido; LiteRT no sabe usar la NPU del Dimensity 8400 del POCO (su lista de MediaTek tiene los Dimensity 7300, 8300 y de 9000 a 9500, y para modelos de lenguaje solo da los 9300 y 9400); y los reconocedores de voz continuos libres para el español (Kroko) fallan en torno a una de cada cinco palabras, así que se usa el reconocimiento del propio móvil. Por eso el tiempo real se ha hecho con lo que ya hay en el móvil: órdenes al momento sin modelo, escucha continua con cancelación de eco, poder interrumpirle y respuestas dichas frase a frase mientras se escriben.

## 6. Limitaciones conocidas
- **HyperOS y gestos:** con un launcher de terceros, Xiaomi puede limitar la navegación por gestos. Las animaciones de cerrar apps y la pantalla de Recientes son las del sistema.
- **Ajustes restringidos:** al instalar el APK a mano, hay que permitir los ajustes restringidos para el acceso a notificaciones y la accesibilidad.
- **Batería en Xiaomi:** hay que permitir el inicio automático, «Mostrar ventanas emergentes en segundo plano» y, para «Oye Monso», batería «Sin restricciones».
- **IA:** con Claude o Gemini necesita internet y la clave del cliente; el coste depende del uso (la caché lo abarata). Usar apps por el cliente es la función que más gasta. Sin conexión solo van las órdenes al momento.
  - Android no deja que una app use otra en segundo plano mientras tú usas una tercera en la misma pantalla: para eso haría falta el modo con Shizuku.
- **Conversación:** el reconocimiento de voz es el del sistema (gratis; el de Google necesita internet salvo que tenga el español sin conexión). Mientras dura, Android muestra el aviso fijo y el punto verde del micrófono. Con la escucha continua, interrumpirle con el altavoz alto depende de lo bien que cancele el eco el móvil (con auriculares no hay problema).
- **Botón de encendido:** que abra Monso depende de que HyperOS respete el asistente digital elegido.
- **«Oye Monso»:**
  - Android exige un aviso fijo y enseña el punto verde del micrófono mientras escucha.
  - Solo puede empezar a escuchar con Monso a la vista, así que tras reiniciar el móvil empieza al volver al inicio.
  - Gasta algo de batería con ruido de fondo, y bastante si se deja escuchando con la pantalla apagada.
  - Es un modelo pequeño: puede fallar o confundirse alguna vez, sobre todo con ruido.
