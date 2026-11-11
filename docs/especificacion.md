# Monso Launcher — Especificación y estado

*Actualizado: 4 de noviembre de 2026 · Estado: versión 0.1.56 publicada. Tras la segunda ronda de opiniones de quienes lo usan: fondos nuevos (el cuero amarillo, ahora con granulado de piel) y cualquier color, relojes de verdad distintos, concentración con la duración a mano, objetivos fijos (cada día, entre semana…), más de 7 favoritas, webs en el inicio, el resumen del día a la hora que se quiera y el tiempo de pantalla en el inicio. Sigue la conversación por voz en tiempo real, las órdenes dichas de cualquier forma al momento y la pregunta «¿a cuál?» con contactos parecidos. Probado en el emulador escribiendo, tocando y hablando*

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

### Hecho (0.1.56, probado en emulador con el APK optimizado y firmado; el cerebro, en el emulador con el procesador; la conversación hablada, con la versión de depuración)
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
  - **IA:** a elegir entre **el cerebro del propio móvil** (gratis, sin internet; ver abajo), Claude (Anthropic) y Gemini (Google). Para Claude y Gemini, la clave del cliente va cifrada en el móvil, con modelo rápido y modelo para usar apps configurables y un botón para probar la clave.
  - **Sin IA:** entiende frases sencillas (abrir apps, alarmas, temporizadores, llamar, escribir, agenda, concentración, objetivos, música, el tiempo, búsquedas, cálculos y conversiones).
  - **Herramientas:** abrir apps, llamar, mensajes (respondiendo al aviso, por WhatsApp o por SMS), leer, responder y descartar avisos, alarmas, temporizadores, eventos, recordatorios, agenda, búsqueda web, navegación, linterna, volumen, modo de sonido (normal, vibración, silencio), No molestar, brillo, interruptores (wifi, bluetooth, datos, modo avión, ubicación, rotación, ahorro de batería, punto de acceso y modo oscuro), acciones del sistema (bloquear, captura, notificaciones, ajustes rápidos, recientes, inicio y atrás), estado del móvil (batería, conexión, espacio y sonido), leer la pantalla, música, objetivos, espacios, concentración, límites, el tiempo, uso del móvil y ajustes.
  - Las herramientas y las instrucciones del cerebro del móvil están en `assets/cerebro` y son las mismas que prueba el banco del cerebro. Las fechas se pueden dar como las dice el cliente («mañana a las 5 de la tarde», «el viernes a las 10», «dentro de 20 minutos»).
  - **Control de otras apps** con el servicio de accesibilidad: lee la pantalla (y opcionalmente una captura), toca, escribe y desliza paso a paso, con una píldora de estado y un botón «Parar».
  - **Salvaguardas:** se para antes de pagar, no escribe contraseñas, PIN ni códigos, y no lee ni usa apps protegidas (banca y pagos detectadas solas, más las que elija el cliente).
  - Sigue trabajando aunque se cierre el panel; si no hay ninguna pantalla de Monso abierta, avisa con una notificación. Guarda un registro de lo que ha hecho.
- **Cerebro en el móvil** (Personalizar › Monso › «En el móvil»):
  - Gemma 4 E2B de Google (licencia Apache 2.0) con LiteRT-LM 0.18.1, funcionando dentro del móvil: gratis, privado y sin conexión.
  - El archivo (2,6 GB) lo descarga el gestor de descargas de Android: sigue aunque se cierre Monso, se reanuda si se corta, espera al wifi salvo que se permitan los datos móviles, y se comprueba su huella SHA-256 antes de usarlo.
  - Usa la GPU (OpenCL) con decodificación especulativa (varias palabras de una vez) y, si no puede, el procesador (con 6 núcleos en el POCO). Si algo falla, lo va quitando por orden hasta la siguiente versión de Monso: primero la decodificación especulativa, luego el formato forzado de las llamadas y, por último, la GPU. Si Monso se cierra mientras carga con la GPU, a la primera se vuelve a intentar (pudo ser Android liberando memoria) y a la segunda se usa el procesador. En el emulador va siempre con el procesador.
  - En Personalizar › Monso se ve por qué no va con la GPU (el error exacto) y hay un botón «Probar con la GPU» que olvida el fallo y lo vuelve a cargar.
  - **Memoria (para que el móvil vaya fluido):** de serie se carga solo cuando hace falta (al empezar a hablarle o al pedirle algo que necesite pensar; las órdenes claras no lo necesitan) y se libera medio minuto después de dejar de usarlo (Monso cerrado, sin conversación ni peticiones), con una sola conversación en la memoria. Con «Tenerlo siempre listo» (Personalizar › Monso) se carga al abrir Monso, lee sus instrucciones mientras escribes o hablas y se queda en la memoria media hora: contesta antes, pero ocupa unos 2 GB mientras tanto. En los dos casos se libera si Android pide memoria. En Personalizar › Monso se ve si va con la GPU, cuánto tardó en cargarse y cuánto tardó la última respuesta, y hay un botón para cargarlo ya.
  - Mantiene viva la conversación para no releer lo ya dicho (y otra para el agente que usa apps): lo que haya pasado mientras tanto (órdenes hechas al momento, respuestas ya dichas) se le cuenta junto con la petición siguiente, en vez de empezar de nuevo. El contexto del momento (fecha y hora, espacio, próximo evento, tiempo, música, app delante y avisos) va delante de la petición, solo cuando ha cambiado.
  - Una orden sencilla que ha hecho el modelo se contesta en cuanto está hecha, con su resultado, sin esperar a que el modelo lo cuente. Si dice que hace algo sin hacerlo («pongo la alarma»), se le pide una vez que lo haga.
  - Solo busca en internet si se le pide («busca…») o si es algo de actualidad (resultados, noticias, precios, horarios); lo demás lo contesta él.
  - Al cambiar una alarma, el Reloj de Google se abre al quitar la anterior: Monso lo cierra solo en cuanto aparece.
  - Solo puede pedir herramientas y datos que existen (decodificación restringida), y respuestas de una o dos frases. Si escribe la llamada a una herramienta como texto, Monso la rescata.
  - Las órdenes claras del día a día se hacen al momento, sin pasar por el modelo (y quedan en la conversación): alarmas con hora y sus cambios («mejor a las 8»), temporizadores, música, volumen y brillo (también «al 50 %»), wifi, bluetooth, datos, modo avión, ubicación, rotación, ahorro de batería, punto de acceso, modo oscuro, No molestar, silencio y vibración, capturas, bloquear, notificaciones, ajustes rápidos, la batería, el tiempo, la agenda, leer los avisos, llamar, mensajes («dile a Laura que…»), rutas, búsquedas, concentración, objetivos, espacios, ajustes, la hora, la fecha, la linterna y abrir apps. «Pon una alarma» sin hora pregunta la hora. Si la frase dice varias cosas («y luego…»), la entiende el modelo.
  - **Dichas de otra forma, igual de rápido:** antes de buscar la orden, Monso lleva la frase a su forma de siempre («¿me pones el despertador a las 7?», «¿puedes subir el volumen, porfa?», «enciéndeme la linterna», «pásala», «quiero escuchar a Rosalía», «quiero hablar con Laura», «contéstale a Pablo que ahora voy», «¿hará frío mañana?», «quiero ir al Mercadona», «entra en WhatsApp»…), así que se hacen al momento, sin el modelo. Hay unas 250 formas probadas, y otras tantas que no son órdenes para ya («llama a Laura mañana», «cuando salga del trabajo…», «tengo que llamar al médico») siguen yendo al modelo. Lo que se dice en un mensaje queda tal cual, sin el «por favor» del final.
  - **Contactos parecidos:** al llamar o escribir, si varios contactos encajan igual («Laura» con cuatro Lauras), Monso no elige a ciegas: pregunta a cuál («Tengo 4 contactos que se parecen a «Laura»: Laura García, Laura Martín, Laura Pérez y Laura (Trabajo). ¿A cuál llamo?»), con las opciones para tocar y «Ninguno». Se contesta tocando o hablando («la segunda», «Laura Martín», «la del trabajo», «acabado en 4521», «ninguno»); si la respuesta aún vale para varios, vuelve a preguntar solo entre esos, y si se pide otra cosa, olvida la pregunta y atiende lo nuevo. Hablando, sigue escuchando la respuesta aunque no haya conversación seguida. Si uno encaja mejor que los demás («Laura Martín», o «Ana» con Ana López y Anabel), va directo. Con el mismo nombre se distinguen por el final del número; los favoritos salen primero; «mi madre» encuentra también «Mamá». Más de cinco: dice los primeros y pide el apellido.
  - Hablando, las órdenes que no suelen continuar («apaga el wifi», «sube el volumen») se hacen en cuanto se oyen, sin esperar a que acabe el reconocimiento de voz.
  - Copia horas, fechas y duraciones tal como se dicen y Monso las convierte («a las 6 y cuarto de la tarde», «dentro de 20 minutos», «media hora», «el viernes»).
  - El tiempo incluye la previsión de mañana, la probabilidad de lluvia y si conviene paraguas (lo decide Monso con los datos, no el modelo).
  - Si tras usar una herramienta no dice nada, Monso dice el resultado («Alarma puesta a las 7:00»).
  - Los mensajes solo se envían con lo que ha dicho el usuario: si el modelo se inventa el texto, Monso pregunta antes («¿le digo a Laura…?») y lo envía si dices que sí.
  - Pagos, Bizum y transferencias se rechazan siempre, antes de llegar al modelo.
  - Para usar otras apps ve una versión breve de la pantalla (hasta 70 elementos, sin coordenadas, con los campos «vacíos» o «con» su texto), la tarea y los pasos hechos, y decide sin pensar para ir rápido; solo piensa antes del paso (más lento, pero acierta más) cuando el anterior no ha funcionado o la pantalla no ha cambiado. Se para si repite lo mismo o falla tres veces seguidas. Los avisos de permiso del sistema los acepta él solo con lo justo («Solo esta vez» antes que «Mientras la app está en uso») y ante una pantalla con contraseña se para, porque iniciar sesión lo haces tú.
  - El resumen de avisos con IA queda para Claude y Gemini (con el cerebro del móvil gastaría batería con cada aviso).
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
- **Diagnóstico** (Personalizar › Monso, al final): «Compartir el diagnóstico» prepara un informe con la versión, el móvil y su chip, la memoria, cómo va el cerebro (GPU o procesador y por qué), si el móvil ofrece OpenCL, el reconocimiento de voz, las últimas órdenes sencillas que no se entendieron al momento y tuvo que hacer el cerebro (con lo que tardaron; sin llamadas, mensajes, citas, rutas ni búsquedas), para añadir esas formas y que vayan al momento, y el registro de Monso (Android solo deja leer el de la propia app; no lleva claves ni mensajes), y abre «Compartir» para mandarlo.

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

### Pendiente
- Que el cliente pruebe a hablarle a su manera y la pregunta «¿a cuál?» con sus contactos; con su diagnóstico (la lista de órdenes que han tenido que pasar por el cerebro), añadir las formas que aún no vayan al momento.
- En el POCO ya carga con la GPU (con la 0.1.43), pero ocupaba casi toda la memoria mientras se quedaba cargado: comprobar que con el modo ligero el móvil va fluido y cuánto tarda en cargarse cuando hace falta.
- Probar en el POCO la escucha continua: que la cancelación de eco quite la voz de Monso por el altavoz (para poder interrumpirle) y que el reconocedor de HyperOS admita la sesión continua.
- Afinar «Oye Monso» con la voz real del cliente (con lo que diga en «Enséñale cómo lo dices»).
- Modo avanzado con Shizuku: usar apps de verdad en segundo plano (en una pantalla virtual, sin tapar lo que estás usando) y gestos de HyperOS.
- Si hace falta más cabeza para usar apps: Gemma 4 E4B (3,7 GB) como opción para móviles con 12 GB de RAM.

## 4. Dirección visual
Negro cálido #0B0B0A y superficies #141412 / #201F1C. Bordes #3A3832, texto #EFEBE1 y secundario #97928A. El acento por defecto es el amarillo POCO suave #E9C857, usado solo para lo importante. Etiquetas con letra matricial (Doto), reloj en Sofia Sans Condensed y texto en Hanken Grotesk. Iconos monocromos por defecto, para una pantalla tranquila. El icono de la app es una «M» de puntos amarillos.

## 5. Arquitectura
- **Base:** Kotlin + Jetpack Compose. minSdk 31, targetSdk 36, compileSdk 37. AGP 9.4.1, Kotlin 2.4.21 y Gradle 9.8.2.
- **Datos:** configuración en un JSON con escritura atómica (`ConfigStore`) y claves de IA cifradas con el almacén seguro de Android (`SecretStore`).
- **Componentes:** `MainActivity` (HOME), `AssistActivity` (ASSIST), escucha de notificaciones (avisos y sesiones de música), servicio de accesibilidad (app delante, avisos encima de otras apps y control de apps), servicio de voz en primer plano para «Oye Monso» (`WakeWordService`, tipo micrófono), botón de ajustes rápidos, receptor de alarmas y arranque, y anfitrión de widgets.
- **IA:** cliente propio para las API de Anthropic (Messages, con uso de herramientas) y de Gemini (generateContent, con llamadas a funciones), sin librerías externas.
- **Voz sin conexión:** Vosk 0.3.75 (con JNA) solo para arm64, modelo `vosk-model-small-es-0.42`.
- **Cerebro del móvil:** LiteRT-LM 0.18.1 (`com.google.ai.edge.litertlm:litertlm-android`) con Gemma 4 E2B (`gemma-4-E2B-it.litertlm`, 2 588 147 712 bytes, SHA-256 `181938…a63c`, de `litert-community` en Hugging Face fijado a una versión). `BrainModel` (descarga y huella), `LocalBrain` (motor en un único hilo, GPU con reserva en procesador, conversaciones vivas, descarga de memoria) y un proveedor más de `AiProvider`, así que el asistente y el agente funcionan igual con cualquier IA.
- **Conversación:** `Talk` (escuchar → pensar → hablar → escuchar) con `TalkService` (primer plano, tipo micrófono) y la burbuja del servicio de accesibilidad.
  - `LiveListener`: escucha continua con la sesión segmentada del reconocedor de Android 13 (`EXTRA_SEGMENTED_SESSION`), alimentada con audio propio (`AudioRecord` de comunicación con `AcousticEchoCanceler` y `NoiseSuppressor`, por una tubería). Si en 5 segundos no arranca, o si oye voz sin entender nada, prueba con el reconocedor de Google y, si tampoco, vuelve a la escucha por turnos.
  - `SentenceStream`: corta en frases lo que el modelo escribe (sin cortar en «3.5», «p. m.» o «p. ej.», y sin leer nunca una llamada escrita como texto) para decir cada una en cuanto está completa; `Speaker` las pone en cola y avisa cuando acaba todo.
  - `ScreenCommands`: las órdenes de pantalla y el elemento que mejor encaja con lo dicho (igual, empieza igual, contiene esas palabras…).
- **Compilación y pruebas (GitHub Actions):**
  - `main` compila, pasa las pruebas unitarias y publica la versión en Releases. La firma se deriva del secreto `MONSO_SIGNING_PASSPHRASE` (siempre la misma clave, que nunca está en el repositorio).
  - `claude/compilar` solo comprueba que compila; `claude/qa` prueba el APK firmado en un emulador (capturas, errores y activación de «Oye Monso»).
  - `claude/voz` es el banco de pruebas de la frase: voces sintéticas en español (Piper) a varias velocidades y con ruido contra el mismo modelo; `tools/voz/evaluar.py` mide aciertos y falsas alarmas del detector.
  - Resultado del banco con la regla de la app: detecta el 85 % de los «Oye Monso» de las voces buenas, con un 3,3 % de falsas alarmas en frases hechas para confundirlo («Oye, Montse», «Oye, mozo», «Hoy en Monzón…»).
  - `claude/cerebro` es el banco del cerebro: Gemma 4 con LiteRT-LM en el procesador del servidor, con las mismas instrucciones y herramientas de la app, contra órdenes en español (`tools/cerebro/casos.json`, también conversaciones de varios turnos) y pantallas de apps (`tools/cerebro/pantallas.json`). Se reparte en tres máquinas a la vez y deja el informe en `cerebro-out`.
  - La prueba en emulador va en tres máquinas: una con las pantallas, las órdenes de pantalla escritas («toca Batería», «atrás») y «Oye Monso» (`qa-out`); otra que copia el modelo al emulador, elige «En el móvil» y le pide por escrito la batería, un objetivo, una alarma y después cambiarla («mejor a las 8»), una pregunta y un recordatorio, y mira el Reloj (`qa-cerebro-out`); y otra con una conversación hablada de verdad (`qa-voz-out`): frases en español sintetizadas con Piper que Monso oye con la escucha continua, sin tocar nada entre una y otra («pon una alarma a las siete y media», «¿me pones el despertador a las ocho y cuarto?», «llama a Laura» → «ninguna, déjalo», «abre los ajustes», «toca Google», «vuelve atrás», «muchas gracias»). La primera también prueba, con tres contactos «Laura», que pregunte a cuál llamar o escribir, que tocar «Ninguno» cancele y que «la segunda» envíe el mensaje a la segunda; y lo de la segunda semana de uso: un objetivo fijo con el «+», cerrar la lista de apps, una web en el inicio que abre el navegador, 11 favoritas a la vista, el tiempo de pantalla, el resumen a las 23:00, la concentración (cuánto, alargarla y terminarla) y capturas de los fondos y relojes. En el emulador el modelo va con el procesador y tarda de 10 s a minuto y medio por petición; en el móvil, con la GPU, son segundos.
  - El emulador deja mudo el micrófono, así que para la conversación hablada se usa la versión de depuración, que puede «oír» las frases desde archivos (`TestMic`, que no existe en la versión publicada); el reconocedor de voz del sistema, la conversación, las órdenes y la voz de Monso son los de verdad. Con ella salió que «a las 7:30» escrito con cifras (como lo pone el reconocedor) ponía la alarma a las 7:00. También se prueba una orden dicha de otra forma («¿Me pones el despertador a las ocho y cuarto?») y, con tres contactos «Laura» creados en el emulador, que pregunte a cuál y entienda la respuesta (escrita, tocada y hablada). Se puede lanzar solo una parte (`gh workflow run qa.yml -f partes='["voz"]'`).
  - Resultado del banco (24 de octubre, Gemma 4 E2B): 56 de 60 turnos de conversación bien (93 %); los cuatro que fallan («para la música», «pon una alarma» sin hora, «a las seis y cuarto de la tarde» y «ahora pon algo de música») los hacen las órdenes claras de la app sin pasar por el modelo. Usando otras apps, 11 de 15 pasos bien pensando antes de cada paso (9 de 15 sin pensar); de los cuatro fallos, el pago, el permiso y el inicio de sesión los resuelve la app por su cuenta.
  - Tiempo real por voz, lo investigado (25 de octubre): la voz en directo de Gemini (Live API) no es una opción gratis aquí, porque sus condiciones solo permiten los servicios de pago a quien da servicio a usuarios del Espacio Económico Europeo, Suiza o el Reino Unido; LiteRT no sabe usar la NPU del Dimensity 8400 del POCO (su lista de MediaTek tiene los Dimensity 7300, 8300 y de 9000 a 9500, y para modelos de lenguaje solo da los 9300 y 9400); y los reconocedores de voz continuos libres para el español (Kroko) fallan en torno a una de cada cinco palabras, así que se usa el reconocimiento del propio móvil. Por eso el tiempo real se ha hecho con lo que ya hay en el móvil: órdenes al momento sin modelo, escucha continua con cancelación de eco, poder interrumpirle y respuestas dichas frase a frase mientras se escriben.
  - Otros modelos (24 de octubre, rama `claude/modelos`, informe en `modelos-out`): Qwen3 0.6B, LFM2.5 1.2B y LFM2.5 230M no pueden con las instrucciones de Monso (31 herramientas, unas 3.500 fichas): no les caben en la memoria de conversación de sus archivos para LiteRT-LM, y el único que llegó a contestar (Qwen3) tardó 86 s en el mismo procesador en el que Gemma 4 E2B tarda 23 s, y se equivocó. Según las pruebas publicadas, Gemma 4 E2B con la GPU es además igual o más rápido que ellos (en un Galaxy S26 Ultra empieza a responder en 0,3 s y escribe 52 fichas por segundo), así que se queda Gemma 4 E2B.

## 6. Limitaciones conocidas
- **HyperOS y gestos:** con un launcher de terceros, Xiaomi puede limitar la navegación por gestos. Las animaciones de cerrar apps y la pantalla de Recientes son las del sistema.
- **Ajustes restringidos:** al instalar el APK a mano, hay que permitir los ajustes restringidos para el acceso a notificaciones y la accesibilidad.
- **Batería en Xiaomi:** hay que permitir el inicio automático, «Mostrar ventanas emergentes en segundo plano» y, para «Oye Monso», batería «Sin restricciones».
- **IA:** con Claude o Gemini necesita internet y la clave del cliente; el coste depende del uso. Usar apps por el cliente es la función que más gasta.
- **Cerebro del móvil:**
  - Ocupa 2,6 GB de almacenamiento y unos 2 GB de memoria mientras está cargado; la primera carga tarda más (prepara la GPU) y las siguientes son más rápidas.
  - Es un modelo pequeño: va muy bien con órdenes del día a día, pero en tareas largas dentro de otras apps se equivoca más que Claude o Gemini.
  - Android no deja que una app use otra en segundo plano mientras tú usas una tercera en la misma pantalla: para eso haría falta el modo con Shizuku.
- **Conversación:** el reconocimiento de voz es el del sistema (gratis; el de Google necesita internet salvo que tenga el español sin conexión). Mientras dura, Android muestra el aviso fijo y el punto verde del micrófono. Con la escucha continua, interrumpirle con el altavoz alto depende de lo bien que cancele el eco el móvil (con auriculares no hay problema).
- **Botón de encendido:** que abra Monso depende de que HyperOS respete el asistente digital elegido.
- **«Oye Monso»:**
  - Android exige un aviso fijo y enseña el punto verde del micrófono mientras escucha.
  - Solo puede empezar a escuchar con Monso a la vista, así que tras reiniciar el móvil empieza al volver al inicio.
  - Gasta algo de batería con ruido de fondo, y bastante si se deja escuchando con la pantalla apagada.
  - Es un modelo pequeño: puede fallar o confundirse alguna vez, sobre todo con ruido.
