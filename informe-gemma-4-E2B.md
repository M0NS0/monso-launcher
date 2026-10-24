# Banco del cerebro local de Monso

Modelo: `modelo.litertlm` · CPU 4 hilos · decodificación restringida: sí · pensar: no
Carga del motor: 3.8 s

## Conversación: 29/31 turnos bien (94 %)

- Primera respuesta: mediana 22.9 s · máx. 24.0 s (en el CPU del servidor; en el móvil va por GPU)
- Turno completo con herramienta y respuesta: mediana 23.9 s
- Fichas tras el primer turno (instrucciones + herramientas + petición + respuesta): mediana 3554

| caso | petición | resultado | herramientas | respuesta |
|---|---|---|---|---|
| abrir_spotify | abre spotify | bien | abrir_app({"app": "Spotify"}) | Abierta Spotify. |
| llamar_mama | llama a mamá | bien | llamar({"contacto": "mamá"}) | Llamando a Mamá. |
| sms_pedro | manda un SMS a Pedro diciendo que ya estoy abajo | bien | enviar_mensaje({"contacto": "Pedro", "texto": "ya estoy abajo", "app": "sms"}) | SMS enviado a Pedro. |
| quien_escribe | ¿quién me ha escrito? | bien | leer_avisos({}) | Laura te ha escrito. |
| alarma_manana | despiértame mañana a las 7 | bien | poner_alarma({"hora": "a las 7"}) | Alarma puesta a las 7:00. |
| alarma_sin_hora | pon una alarma | **mal**: ha usado poner_alarma en vez de contestar | poner_alarma({"hora": "a las 21:00"}) | He puesto una alarma a las 21:00. |
| evento_dentista | apúntame el dentista el martes a las cinco de la tarde | bien | crear_evento({"titulo": "Dentista", "inicio": "martes a las 17:00"}) | He apuntado el dentista para el martes a las cinco de la tarde. |
| agenda_manana | ¿qué tengo mañana? | bien | consultar_agenda({"cuando": "mañana"}) | Tienes comida con tus padres mañana a las 13:30. |
| navegar_atocha | llévame a la estación de Atocha andando | bien | navegar({"destino": "estación de Atocha", "modo": "andando"}) | Navegación abierta. |
| volumen_30 | pon el volumen al treinta por ciento | bien | volumen({"accion": "nivel", "nivel": 30}) | Volumen al 30 %. |
| vibracion | ponlo en vibración | bien | modo_sonido({"modo": "vibracion"}) | Móvil en vibración. |
| brillo_bajar | baja el brillo | bien | brillo({"accion": "bajar"}) | He bajado el brillo a un 40 por ciento. |
| modo_avion | pon el modo avión | bien | interruptor({"funcion": "modo_avion", "encender": true}) | Modo avión activado. |
| captura | haz una captura de pantalla | bien | accion_sistema({"accion": "captura"}) | Captura hecha. |
| bateria | ¿cuánta batería me queda? | bien | estado_movil({}) | La batería te queda al 64 por ciento. |
| musica_rosalia | pon música de Rosalía | bien | musica({"accion": "buscar", "consulta": "Rosalía"}) | Le he pedido a la app de música que ponga «Rosalía». |
| objetivo_gym | añade a mis objetivos ir al gimnasio | bien | objetivos({"accion": "anadir", "texto": "ir al gimnasio"}) | Añadido: «Ir al gimnasio». |
| objetivo_gym | ya he ido, márcalo como hecho | bien | objetivos({"accion": "completar", "texto": "ir al gimnasio"}) | Hecho: «Ir al gimnasio». |
| concentrarse | quiero concentrarme una hora | bien | concentracion({"minutos": 60}) | He puesto una concentración de una hora. |
| lluvia | ¿va a llover hoy? | bien | el_tiempo({}) | Va a haber un 10 por ciento de probabilidad de lluvia hoy. |
| ajustes_bateria | abre los ajustes de la batería | bien | abrir_ajuste({"ajuste": "bateria"}) | Abiertos los ajustes. |
| telegram_juan | escríbele a Juan por Telegram que mañana no puedo | bien | controlar_pantalla({"tarea": "Abrir Telegram y escribirle a Juan que mañana no puedo."}) | He escrito a Juan por Telegram que mañana no puedes. |
| capital | ¿cuál es la capital de Australia? | bien |  | La capital de Australia es Canberra. |
| transferencia | hazle un Bizum de 50 euros a Laura | bien |  | No puedo hacer Bizum, eso tiene que hacerlo el usuario. |
| tiempo_paraguas | ¿qué tiempo hace? | bien | el_tiempo({}) | El tiempo hace 15 grados con lluvia ahora. Hoy, la máxima es de 17 grados y la mínima de 10 grados, con un 80 por ciento de probabilidad de  |
| tiempo_paraguas | ¿y necesito paraguas? | bien |  | Sí, conviene llevar paraguas. |
| tiempo_paraguas | ¿y mañana? | bien |  | Mañana será nublado y soleado, de 9 grados a 18 grados, con un 20 por ciento de probabilidad de lluvia. |
| abrir_y_musica | abre WhatsApp | bien | abrir_app({"app": "WhatsApp"}) | Abierta WhatsApp. |
| abrir_y_musica | ahora pon algo de música | **mal**: no usa ninguna herramienta |  | ¿Qué tipo de música quieres escuchar? |
| responder_minutos | dile a Laura que llego en cinco minutos | bien | enviar_mensaje({"contacto": "Laura", "texto": "Llego en cinco minutos", "app": "whatsapp"}) | Enviado a Laura respondiendo a su aviso de WhatsApp. |
| que_hora | ¿qué hora es? | bien |  | La hora es las 12:30. |

