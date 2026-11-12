#!/bin/bash
# Prueba de humo en un emulador: instala Monso, lo pone como pantalla de inicio,
# recorre las pantallas principales y guarda capturas y errores en qa-out/.
set -u
OUT=qa-out
mkdir -p "$OUT"
exec > >(tee "$OUT/log.txt") 2>&1
PKG=com.monso.launcher
APK=${QA_APK:-app/build/outputs/apk/debug/app-debug.apk}
echo "APK: $APK"

shot() { adb exec-out screencap -p > "$OUT/$1.png"; echo "captura $1"; }

# Centro del primer elemento cuyo texto contiene $1 (según el árbol de accesibilidad).
find_text() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1
  cp "$OUT/ui.xml" "$OUT/ui-ultimo.txt" 2>/dev/null || true
  python3 tools/qa_find.py "$1" "$OUT/ui.xml"
}

# Toca ese elemento. En el emulador las listas siguen deslizándose un buen rato tras soltar
# (dibuja muy despacio), así que se espera a que su posición no cambie entre dos lecturas.
tap_text() {
  local xy prev=""
  for _ in 1 2 3 4 5 6 7 8; do
    xy=$(find_text "$1")
    if [ -n "$xy" ] && [ "$xy" = "$prev" ]; then break; fi
    prev="$xy"
    sleep 2
  done
  if [ -n "$xy" ]; then adb shell input tap $xy; echo "toque '$1' -> $xy"; else echo "NO ENCONTRADO: $1"; fi
}

# Cuántas veces sale un texto (expresión de grep) en la pantalla.
count_text() {
  adb shell rm -f /sdcard/ui.xml > /dev/null 2>&1
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb shell cat /sdcard/ui.xml 2>/dev/null | grep -oi -- "$1" | wc -l
}

# Comprueba si en pantalla hay un texto.
has_text() {
  # uiautomator a veces no consigue la pantalla «en reposo» a la primera: se reintenta.
  for _ in 1 2 3; do
    adb shell rm -f /sdcard/ui.xml > /dev/null 2>&1
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
    if adb shell cat /sdcard/ui.xml 2>/dev/null | grep -qi -- "$1"; then return 0; fi
    sleep 2
  done
  return 1
}

# Si Monso está cerrado: la pantalla se ha podido leer y no está su cuadro de búsqueda. Mientras el cerebro piensa,
# la animación de los pasos no deja a uiautomator leer la pantalla; entonces no se sabe y se deja estar (deslizar
# hacia arriba con Monso abierto movería la conversación y la respuesta nueva quedaría fuera de la pantalla).
monso_closed() {
  local xml
  for _ in 1 2 3; do
    adb shell rm -f /sdcard/ui.xml > /dev/null 2>&1
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
    xml=$(adb shell cat /sdcard/ui.xml 2>/dev/null)
    if grep -q "<hierarchy" <<<"$xml"; then
      if grep -qi "Busca o pide algo\|Habla ahora" <<<"$xml"; then return 1; else return 0; fi
    fi
    sleep 2
  done
  return 1
}

# Escribe en el cuadro que tenga el foco ($1 con «%s» por espacios). El teclado del emulador pierde letras si
# le llega una frase entera de golpe: se escribe palabra a palabra, con su espacio, y se espera a que esté entera.
escribir() {
  local palabra primera=1
  for palabra in ${1//%s/ }; do
    if [ $primera = 0 ]; then adb shell input keyevent 62; sleep 0.4; fi
    adb shell input text "$palabra"
    sleep 1.2
    primera=0
  done
  local ultima="${1##*%s}"
  for _ in 1 2 3; do
    sleep 3
    if has_text "${ultima}»"; then break; fi
  done
}

# Un contacto con teléfono, sin cuenta (como los guardados en el propio móvil). $1: nombre, $2: teléfono.
crear_contacto() {
  local id
  adb shell content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n: > /dev/null 2>&1
  id=$(adb shell content query --uri content://com.android.contacts/raw_contacts --projection _id --sort "_id\ DESC" 2>/dev/null \
    | head -1 | sed -n 's/.*_id=\([0-9]*\).*/\1/p')
  if [ -z "$id" ]; then echo "AVISO: no se ha podido crear el contacto $1"; return 0; fi
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$1'" > /dev/null 2>&1
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:$2 --bind data2:i:2" > /dev/null 2>&1
}

# A veces una app de Google del emulador se cuelga y su aviso («… isn't responding») tapa la pantalla: se cierra.
cerrar_cuelgues() {
  local i
  for i in 1 2 3; do
    if has_text "isn't responding\|no responde"; then
      tap_text "Close app" || true
      tap_text "Cerrar aplicación" || true
      sleep 2
    else
      return 0
    fi
  done
}

adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

# Un emulador recién arrancado pasa un rato ocupado con los servicios de Google:
# si se prueba enseguida, todo va a tirones y los gestos llegan mal.
echo "Esperando a que el emulador se calme…"
sleep 60

adb install -r -g "$APK" || { echo "FALLO AL INSTALAR"; exit 0; }
adb shell cmd notification allow_listener "$PKG/$PKG.service.MonsoNotificationListener" || true
adb shell appops set "$PKG" GET_USAGE_STATS allow || true
adb shell cmd package set-home-activity "$PKG/.MainActivity" || true
# Tres contactos que se parecen («Laura»), para ver que Monso pregunta a cuál en vez de elegir a ciegas.
crear_contacto "Laura Garcia" 600111222
crear_contacto "Laura Martin" 655334521
crear_contacto "Laura Perez" 611987654
adb shell content query --uri content://com.android.contacts/contacts --projection display_name > "$OUT/contactos.txt" 2>&1 || true
adb logcat -c

adb shell am start -W -n "$PKG/.MainActivity"
sleep 8
# La accesibilidad se activa con la app ya abierta: si el proceso muere después,
# Android la da por «averiada» y no la vuelve a conectar.
adb shell settings put secure enabled_accessibility_services "$PKG/$PKG.agent.MonsoAccessibility" || true
adb shell settings put secure accessibility_enabled 1 || true
sleep 3
cerrar_cuelgues
shot 01-bienvenida
tap_text "Empezar"
sleep 5
adb shell cmd notification post -S bigtext -t "Laura" "prueba1" "¿Te viene bien a las 21:00? He reservado en el italiano" > /dev/null 2>&1 || true
sleep 4
# Por la mañana sale la pregunta de los objetivos del día: se captura y se responde.
if has_text "Hoy no, gracias"; then
  shot 02-manana
  tap_text "Hoy no, gracias"
  sleep 3
fi
shot 02-inicio

# QA_PARTE=base prueba las pantallas y «Oye Monso»; QA_PARTE=cerebro, el cerebro del móvil (en otra máquina).
if [ "${QA_PARTE:-base}" = "base" ]; then
  # Abecedario: arrastrar por el borde derecho
  adb shell input swipe 1050 1500 1050 2000 900
  sleep 4
  shot 03-abecedario
  adb shell input keyevent KEYCODE_BACK
  sleep 3

  # Deslizar hacia arriba: Monso
  cerrar_cuelgues
  adb shell input swipe 540 1900 540 900 500
  sleep 5
  shot 04-monso
  # Al abrirse, Monso pone el cursor en el buscador y sale el teclado (el cursor parpadeando
  # impide a uiautomator leer la pantalla, así que se mira el teclado).
  if adb shell dumpsys input_method | grep -qE "mInputShown=true|isInputViewShown=true|mIsInputViewShown=true"; then
    echo "OK: Monso se abre deslizando hacia arriba"
  else
    echo "FALLO: deslizar hacia arriba no abre Monso"
  fi
  # «%s» es un espacio para «input text»: esto escribe «18% de 240».
  adb shell input text "18%%sde%s240"
  sleep 4
  shot 05-buscar
  if has_text "43,2" || has_text "43.2"; then echo "OK: calcula sin IA"; else echo "AVISO: no aparece el resultado del cálculo"; fi
  tap_text "Pedírselo a Monso"
  sleep 5
  shot 06-respuesta
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  adb shell input keyevent KEYCODE_BACK
  sleep 3

  # Mantener pulsado en un hueco: Personalizar
  adb shell input swipe 540 600 540 600 1200
  sleep 4
  cerrar_cuelgues
  shot 07-personalizar
  tap_text "Monso"
  sleep 3
  shot 08-ajustes-monso
  # Al final de la pestaña: compartir el diagnóstico abre «Compartir» con el informe.
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    if has_text "Compartir el diagnóstico"; then break; fi
    adb shell input swipe 540 1900 540 900 1500
    sleep 2
  done
  # Al final de la lista, el estiramiento del final (con las animaciones quitadas) deja el botón algo más arriba de
  # donde dice uiautomator: si el toque no acierta, se prueba un poco más arriba.
  compartido=no
  sleep 3
  xy=$(find_text "Compartir el diagnóstico")
  if [ -n "$xy" ]; then
    x=${xy% *}; y=${xy#* }
    for dy in 0 -100 -60 -140; do
      adb shell input tap "$x" $((y + dy))
      echo "toque diagnóstico -> $x $((y + dy))"
      sleep 6
      if adb shell dumpsys activity activities | grep -m1 "topResumedActivity" | grep -qi "chooser\|intentresolver\|resolver"; then compartido=si; break; fi
    done
  fi
  shot 08b-diagnostico
  if [ "$compartido" = si ]; then
    echo "OK: el diagnóstico se puede compartir"
  else
    echo "FALLO: compartir el diagnóstico no abre «Compartir» ($(adb shell dumpsys activity activities | grep -m1 topResumedActivity))"
  fi
  adb logcat -d | grep "MonsoDiagnostico" -A 3 > "$OUT/diagnostico-logcat.txt" || true
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  tap_text "Bienestar"
  sleep 4
  shot 09-bienestar
  adb shell input keyevent KEYCODE_BACK
  sleep 3

  # Pulsación larga en la primera favorita: menú de la app
  adb shell input swipe 300 1450 300 1450 1200
  sleep 4
  shot 10-menu-app
  adb shell input keyevent KEYCODE_BACK
  sleep 2

  # Abrir el asistente como lo haría el botón de encendido (con Monso como asistente elegido)
  adb shell am start -W -a android.intent.action.ASSIST -n "$PKG/.assist.AssistActivity"
  sleep 5
  shot 11-asistente-encima
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  adb shell input keyevent KEYCODE_HOME
  sleep 3
  shot 12-inicio-final

  # Manejar la app de delante con órdenes, sin IA (como Voice Access): en Ajustes, «toca Batería» entra en
  # esa opción y «atrás» vuelve. Monso se abre encima, como con el botón de encendido. (Se usa una opción que
  # se ve sin deslizar; el emulador puede estar en inglés.)
  adb shell am start -W -a android.settings.SETTINGS > /dev/null 2>&1
  sleep 6
  shot 12a-ajustes
  orden="toca%sbateria"
  dentro="Uso de batería\|Uso de la batería\|Ahorro de batería\|Porcentaje de batería"
  fuera="Red e Internet\|Dispositivos conectados"
  if has_text 'text="Battery"'; then
    orden="toca%sbattery"
    dentro="Battery usage\|Battery Saver\|Battery percentage"
    fuera="Connected devices\|Search settings"
  fi
  adb shell am start -W -n "$PKG/.assist.AssistActivity" > /dev/null 2>&1
  sleep 5
  escribir "$orden"
  tap_text "Pedírselo a Monso"
  sleep 6
  shot 12b-orden-toca
  if has_text "$dentro"; then echo "OK: «toca» entra en la opción de la app de delante"; else echo "FALLO: «toca» no ha entrado en la opción"; fi
  adb shell am start -W -n "$PKG/.assist.AssistActivity" > /dev/null 2>&1
  sleep 5
  escribir "atras"
  tap_text "Pedírselo a Monso"
  sleep 5
  shot 12c-orden-atras
  if has_text "$fuera"; then echo "OK: «atrás» vuelve en la app de delante"; else echo "AVISO: «atrás» no ha vuelto a la lista de Ajustes"; fi
  adb shell input keyevent KEYCODE_HOME
  sleep 3

  # Varios contactos parecidos: Monso pregunta a cuál, con las opciones para tocar, y entiende «la segunda». (Tras
  # pedir algo el cuadro de texto pierde el foco: para escribir otra cosa se vuelve a abrir Monso.)
  abrir_monso() {
    adb shell input keyevent KEYCODE_HOME
    sleep 2
    adb shell am start -W -n "$PKG/.assist.AssistActivity" > /dev/null 2>&1
    sleep 5
  }
  abrir_monso
  escribir "llama%sa%slaura"
  tap_text "Pedírselo a Monso"
  sleep 6
  shot 12d-a-cual-llamo
  if has_text "A cuál llamo" && has_text "Laura Martin"; then echo "OK: con varias Lauras pregunta a cuál llamar, con las opciones"; else echo "FALLO: con varias Lauras no pregunta a cuál llamar"; fi
  tap_text "Ninguno"
  sleep 4
  shot 12e-ninguno
  if has_text "no llamo a nadie"; then echo "OK: tocar «Ninguno» no llama a nadie"; else echo "FALLO: tocar «Ninguno» no cancela la llamada"; fi
  abrir_monso
  escribir "escribe%sa%slaura%sque%sllego%starde"
  tap_text "Pedírselo a Monso"
  sleep 6
  shot 12f-a-cual-envio
  if has_text "se lo envío"; then echo "OK: con varias Lauras pregunta a cuál enviar el mensaje"; else echo "FALLO: con varias Lauras no pregunta a cuál enviar"; fi
  abrir_monso
  escribir "la%ssegunda"
  tap_text "Pedírselo a Monso"
  sleep 8
  shot 12g-la-segunda
  if has_text "a Laura Martin"; then echo "OK: «la segunda» envía el mensaje a Laura Martin"; else echo "FALLO: «la segunda» no ha enviado el mensaje a la segunda Laura"; fi
  adb shell input keyevent KEYCODE_HOME
  sleep 3

  # ---------- Lo que pidieron quienes lo probaron ----------
  abrir_personalizar() {
    adb shell input keyevent KEYCODE_HOME
    sleep 2
    adb shell input swipe 540 600 540 600 1200
    sleep 4
  }
  bajar_hasta() {  # $1: texto (desliza la hoja hasta verlo)
    for _ in 1 2 3 4 5 6 7 8; do
      if has_text "$1"; then return 0; fi
      adb shell input swipe 540 1900 540 1000 1500
      sleep 2
    done
  }

  # Objetivos: el «+» abre una tarjeta en la que se puede escribir, y «Cada día» lo deja fijo.
  adb shell input keyevent KEYCODE_HOME
  sleep 3
  tap_text "Añadir un objetivo"
  sleep 3
  shot 15a-objetivo-nuevo
  escribir "Estudiar"
  tap_text "=Cada día"
  sleep 1
  tap_text "=Añadir"
  sleep 3
  shot 15b-objetivo-anadido
  if has_text "Estudiar"; then echo "OK: el «+» de objetivos deja escribir y lo añade"; else echo "FALLO: el «+» de objetivos no ha añadido el objetivo"; fi
  adb shell input keyevent KEYCODE_HOME
  sleep 2

  # Todas las apps: «Cerrar» siempre a la vista.
  adb shell input swipe 1050 1500 1050 2000 900
  sleep 4
  shot 15c-todas-las-apps
  tap_text "=Cerrar"
  sleep 3
  if has_text "Todas las apps"; then echo "FALLO: «Cerrar» no cierra la lista de todas las apps"; else echo "OK: la lista de todas las apps se cierra con «Cerrar»"; fi
  adb shell input keyevent KEYCODE_HOME
  sleep 2

  # Webs en el inicio sin pasar por Chrome: Personalizar › Inicio › Añadir una web › Classroom.
  abrir_personalizar
  tap_text "=Inicio"
  sleep 3
  bajar_hasta "Añadir una web"
  tap_text "Añadir una web"
  sleep 3
  shot 15d-web-nueva
  tap_text "=Classroom"
  sleep 1
  tap_text "Añadir al inicio"
  sleep 3
  # Y más de 7 favoritas: hasta 12, con cinco apps más en Personal.
  abrir_personalizar
  tap_text "=Inicio"
  sleep 3
  bajar_hasta "Favoritas por espacio"
  tap_text "=12"
  sleep 2
  tap_text "=Espacios"
  sleep 3
  tap_text "Añadir o quitar"
  sleep 4
  for app in Calendar Camera Clock Contacts Files; do tap_text "=$app"; sleep 1; done
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  adb shell input keyevent KEYCODE_HOME
  sleep 4
  shot 15e-inicio-favoritas-y-web
  if has_text "Classroom"; then echo "OK: la web añadida sale en el inicio"; else echo "FALLO: la web añadida no sale en el inicio"; fi
  if has_text "Files" && has_text "Maps"; then echo "OK: con más de 7 favoritas se ven todas (sin modo compacto)"; else echo "FALLO: no se ven todas las favoritas"; fi
  if has_text "desbloqueos\|Tiempo de pantalla"; then echo "OK: el tiempo de pantalla de hoy sale en el inicio"; else echo "FALLO: el tiempo de pantalla no sale en el inicio"; fi
  tap_text "=Classroom"
  sleep 8
  web=$(adb shell dumpsys activity activities | grep -m1 "topResumedActivity")
  echo "delante: $web"
  if echo "$web" | grep -qi "chrome\|browser"; then echo "OK: la web del inicio se abre en el navegador"; else echo "FALLO: la web del inicio no abre el navegador"; fi
  adb shell input keyevent KEYCODE_HOME
  sleep 3

  # Resumen del día a otra hora.
  abrir_personalizar
  tap_text "=Bienestar"
  sleep 3
  # Hasta que se vea lo que va justo debajo de las horas: así quedan en mitad de la pantalla.
  bajar_hasta "Recordatorio en apps de ocio"
  # La lista puede seguir moviéndose un poco tras deslizar (el emulador dibuja despacio): si el toque no acierta, se
  # vuelve a buscar el botón y a tocar.
  sleep 4
  # Al final de la lista, el estiramiento del final (con las animaciones quitadas en el emulador) deja los botones algo
  # más arriba de donde dice uiautomator, como con el diagnóstico: si el toque no acierta, se prueba un poco más arriba.
  resumen=no
  xy=$(find_text "=23:00")
  if [ -n "$xy" ]; then
    x=${xy% *}; y=${xy#* }
    for dy in 0 -100 -60 -140; do
      adb shell input tap "$x" $((y + dy))
      echo "toque 23:00 -> $x $((y + dy))"
      sleep 3
      if has_text "A las 23:00"; then resumen=si; break; fi
    done
  fi
  shot 15f-resumen-23
  if [ "$resumen" = si ]; then echo "OK: el resumen del día se puede poner a otra hora"; else echo "FALLO: no se ha cambiado la hora del resumen del día"; fi

  # Aspecto: cuero amarillo (con granulado), papel y el reloj grueso, para ver las capturas.
  abrir_personalizar
  tap_text "Cuero amarillo"
  sleep 2
  shot 16a-aspecto-cuero
  bajar_hasta "Apilado"
  tap_text "=Grueso"
  sleep 2
  shot 16b-relojes
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  shot 16c-inicio-cuero-grueso
  abrir_personalizar
  tap_text "=Papel"
  sleep 2
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  shot 16d-inicio-papel
  abrir_personalizar
  tap_text "Negro cálido"
  sleep 2
  bajar_hasta "Apilado"
  tap_text "=Condensado"
  sleep 2
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  shot 16e-inicio-condensado

  # Concentración: al entrar se elige cuánto; en marcha se alarga o se termina (tocando el espacio, arriba).
  adb shell input keyevent KEYCODE_HOME
  sleep 2
  tap_text "=Personal"
  sleep 3
  tap_text "=Trabajo"
  sleep 3
  shot 16f-concentracion-cuanto
  if has_text "Cuánto tiempo"; then echo "OK: al entrar en Concentración pregunta cuánto tiempo"; else echo "FALLO: no pregunta cuánto dura la concentración"; fi
  tap_text "=45 min"
  sleep 1
  tap_text "Empezar"
  sleep 4
  shot 16g-concentracion
  if has_text "45 min\|44 min"; then echo "OK: la concentración empieza con la duración elegida"; else echo "FALLO: la concentración no ha empezado con 45 min"; fi
  tap_text "Concentraci"
  sleep 3
  tap_text "=+15 min"
  sleep 3
  shot 16h-concentracion-alargada
  if has_text "Quedan 1 h\|Quedan 59 min"; then echo "OK: la concentración se alarga desde el inicio"; else echo "FALLO: no se ha alargado la concentración"; fi
  tap_text "Terminar ahora"
  sleep 3
  if has_text "Concentraci"; then echo "FALLO: «Terminar ahora» no termina la concentración"; else echo "OK: «Terminar ahora» termina la concentración"; fi
  adb shell input keyevent KEYCODE_HOME
  sleep 3

  # ---------- Las veinticinco mejoras de noviembre ----------
  # Bajo la hora, la batería cuando importa: el emulador está siempre enchufado («Cargada» o «Cargando»).
  shot 17a-inicio-linea-de-estado
  if has_text "Cargada\|Cargando"; then echo "OK: la batería sale bajo la hora al cargar"; else echo "FALLO: no sale la batería bajo la hora (el emulador está enchufado)"; fi
  # La búsqueda perdona erratas: «settigns» encuentra Settings.
  cerrar_cuelgues
  adb shell input swipe 540 1900 540 900 500
  sleep 5
  adb shell input text "settigns"
  sleep 4
  shot 17b-busqueda-errata
  if has_text 'text="Settings"\|text="Ajustes"'; then echo "OK: la búsqueda perdona erratas («settigns» → Settings)"; else echo "FALLO: «settigns» no encuentra Settings"; fi
  adb shell input keyevent KEYCODE_BACK
  sleep 1
  adb shell input keyevent KEYCODE_BACK
  sleep 3
  # Las hojas se cierran deslizando hacia abajo desde su contenido (no solo desde el asa).
  abrir_personalizar
  if has_text "Aspecto"; then
    adb shell input swipe 540 1100 540 2100 350
    sleep 3
    shot 17c-hoja-deslizada
    if has_text "Aspecto"; then
      echo "FALLO: Personalizar no se cierra deslizando hacia abajo"
      adb shell input keyevent KEYCODE_BACK
      sleep 2
    else
      echo "OK: Personalizar se cierra deslizando hacia abajo"
    fi
  else
    echo "AVISO: no se ha abierto Personalizar para probar a cerrarlo deslizando"
  fi
  # La lista de todas las apps sigue abriéndose desde el abecedario (con las etiquetas nuevas).
  adb shell input swipe 1050 1500 1050 2000 900
  sleep 4
  shot 17d-todas-las-apps
  adb shell input keyevent KEYCODE_HOME
  sleep 3

  # «Oye Monso»: activarlo descarga el modelo de voz, lo prepara y arranca la escucha.
  adb shell input swipe 540 600 540 600 1200
  sleep 4
  tap_text "Monso"
  sleep 3
  for _ in 1 2 3 4 5 6 7 8; do
    if has_text "Activar «Oye Monso»"; then break; fi
    # Despacio, para que la lista no siga deslizándose sola después.
    adb shell input swipe 540 1900 540 1000 1500
    sleep 2
  done
  sleep 3
  tap_text "Activar «Oye Monso»"
  sleep 3
  shot 13a-oye-monso-activado
  for _ in $(seq 1 45); do
    sleep 4
    if has_text "Escuchando"; then echo "OK: «Oye Monso» escuchando"; break; fi
  done
  shot 13-oye-monso
  adb shell dumpsys activity services "$PKG" | grep -iE "WakeWordService|isForeground|foregroundServiceType|types=" > "$OUT/servicio-voz.txt" || true
  adb shell input keyevent KEYCODE_BACK
  sleep 2
  adb shell input keyevent KEYCODE_HOME
  sleep 3
  shot 14-inicio-escuchando

fi

# ---------- Cerebro del móvil (Gemma 4 con LiteRT-LM) ----------
if [ "${QA_PARTE:-base}" = "cerebro" ]; then
  adb shell df -h /data > "$OUT/cerebro-disco-emulador.txt" 2>&1 || true
  adb shell cat /proc/meminfo | head -5 >> "$OUT/cerebro-disco-emulador.txt" 2>&1 || true
  # El modelo no se descarga en el emulador: se copia el mismo archivo (comprobado) y se le marca como listo.
  ask_monso() {  # $1 texto para «input text» (%s = espacio), $2 texto esperado en la respuesta, $3 nombre de la captura
    adb shell input swipe 540 1900 540 900 500
    sleep 5
    escribir "$1"
    tap_text "Pedírselo a Monso"
    local ok=no t0=$SECONDS
    # Leer la pantalla con uiautomator desconecta un momento la accesibilidad (con la que Monso, por ejemplo,
    # cierra el Reloj tras cambiar una alarma): se le deja trabajar un rato antes de empezar a mirar.
    sleep 12
    # Los errores de antes siguen en la lista: solo cuenta uno nuevo.
    local errores
    errores=$(count_text "ha fallado\|no ha podido arrancar\|no ha respondido")
    for _ in $(seq 1 40); do
      sleep 5
      if has_text "$2"; then ok=yes; break; fi
      if [ "$(count_text "ha fallado\|no ha podido arrancar\|no ha respondido")" -gt "$errores" ]; then ok=error; break; fi
      # Si Monso se ha cerrado (al cambiar una alarma se abre el Reloj y Monso lo cierra), se vuelve a abrir: la
      # respuesta sigue en la conversación.
      if monso_closed; then adb shell input swipe 540 1900 540 900 500; sleep 4; fi
    done
    # Con respuestas de minutos, en el emulador la conversación se queda abajo y la respuesta nueva fuera de la
    # pantalla: se vuelve a abrir Monso (empieza arriba) para mirar si ha contestado.
    local reabierto=""
    if [ "$ok" = no ]; then
      adb shell input keyevent KEYCODE_BACK
      sleep 1
      adb shell input keyevent KEYCODE_HOME
      sleep 3
      adb shell input swipe 540 1900 540 900 500
      sleep 5
      if has_text "$2"; then ok=yes; reabierto=", al volver a abrir Monso"; fi
    fi
    shot "$3"
    case "$ok" in
      yes) echo "OK: cerebro responde ($3) en $((SECONDS - t0)) s$reabierto" ;;
      error) echo "FALLO: el cerebro da error ($3) en $((SECONDS - t0)) s" ;;
      *) echo "FALLO: el cerebro no responde «$2» ($3)" ;;
    esac
    adb shell input keyevent KEYCODE_BACK
    sleep 1
    adb shell input keyevent KEYCODE_BACK
    sleep 1
    # Por si se ha quedado delante otra app (el Reloj, el navegador…): de vuelta al inicio.
    adb shell input keyevent KEYCODE_HOME
    sleep 2
  }
  if [ -n "${QA_MODELO:-}" ] && [ -f "${QA_MODELO}" ]; then
    echo "Cerebro: copiando el modelo al emulador…"
    DIR=/sdcard/Android/data/$PKG/files/cerebro
    adb shell mkdir -p "$DIR"
    adb push "$QA_MODELO" "$DIR/gemma-4-E2B-it.litertlm" > /dev/null 2>&1 && echo "modelo copiado"
    adb shell "printf %s 181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c > $DIR/gemma-4-E2B-it.litertlm.ok"
    adb shell ls -la "$DIR" > "$OUT/cerebro-archivos.txt" 2>&1
    adb shell input keyevent KEYCODE_HOME
    sleep 3
    adb shell input swipe 540 600 540 600 1200
    sleep 4
    tap_text "Monso"
    sleep 3
    tap_text "=En el móvil"
    sleep 5
    shot 15-cerebro-ajustes
    if has_text "Listo"; then echo "OK: cerebro listo en los ajustes"; else echo "AVISO: el cerebro no aparece listo"; fi
    adb shell input keyevent KEYCODE_BACK
    sleep 2
    adb shell input keyevent KEYCODE_HOME
    sleep 3
    ask_monso "cuanta%sbateria%sme%squeda" "100" 16-cerebro-bateria
    ask_monso "anade%sa%smis%sobjetivos%scomprar%span" "adido\|apuntad" 17-cerebro-objetivo
    # Orden clara (sin pasar por el modelo) y después una corrección que sí necesita recordar la conversación.
    ask_monso "pon%suna%salarma%sa%slas%s7%sy%smedia" "7:30" 18-cerebro-alarma
    ask_monso "mejor%sa%slas%s8" "8:00" 18b-cerebro-alarma-cambio
    # Estas sí pasan por el modelo (las de antes son órdenes claras que Monso hace al momento).
    ask_monso "cual%ses%sla%scapital%sde%sfrancia" "París" 18c-cerebro-pregunta
    ask_monso "recuerdame%sdentro%sde%sdiez%sminutos%ssacar%sla%sropa" "recordar" 18d-cerebro-recordatorio
    if has_text "comprar pan"; then echo "OK: el objetivo aparece en el inicio"; else echo "AVISO: el objetivo no aparece en el inicio"; fi
    # En el Reloj: la de las 8:00 puesta y la de las 7:30, quitada (apagada).
    adb shell am start -a android.intent.action.SHOW_ALARMS > /dev/null 2>&1
    sleep 6
    shot 20-reloj-alarmas
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
    adb pull /sdcard/ui.xml "$OUT/reloj.xml" > /dev/null 2>&1
    python3 - "$OUT/reloj.xml" <<'PY' || true
import re, sys
xml = open(sys.argv[1], encoding="utf-8").read()
nodes = re.findall(r'<node [^>]*>', xml)
def estado(hora):
    # La hora y, después, el primer interruptor que la sigue en el árbol.
    for i, n in enumerate(nodes):
        if re.search(r'(text|content-desc)="%s' % re.escape(hora), n):
            for m in nodes[i + 1:i + 25]:
                if 'Switch' in m or 'checkable="true"' in m:
                    return "encendida" if 'checked="true"' in m else "apagada"
            return "sin interruptor"
    return "no está"
print("Reloj: 7:30 %s, 8:00 %s" % (estado("7:30"), estado("8:00")))
PY
    adb shell input keyevent KEYCODE_HOME
    sleep 3
    adb shell input swipe 540 600 540 600 1200
    sleep 4
    tap_text "Monso"
    sleep 4
    shot 19-cerebro-estado
    # Claude elegido (aquí sin clave): el cerebro del móvil queda de reserva y contesta él.
    tap_text "=Claude"
    sleep 4
    shot 21-reserva-ajustes
    if has_text "Sin internet, el cerebro del móvil"; then echo "OK: el cerebro de reserva aparece con Claude"; else echo "AVISO: no se ve «Sin internet, el cerebro del móvil»"; fi
    adb shell input keyevent KEYCODE_BACK
    sleep 2
    adb shell input keyevent KEYCODE_HOME
    sleep 3
    ask_monso "cual%ses%sla%scapital%sde%sitalia" "Roma" 22-reserva-pregunta
    ask_monso "pon%sun%stemporizador%sde%scinco%sminutos" "Temporizador de" 23-reserva-orden-clara
    adb logcat -d | grep -iE "MonsoCerebro|litert|tflite|liblitertlm|UnsatisfiedLink" | tail -200 > "$OUT/cerebro-logcat.txt" || true
  fi

fi

# ---------- Conversación hablada de verdad ----------
# Frases sintetizadas (tools/qa_frases.py) que Monso oye con la escucha continua, sin tocar nada entre una y
# otra, como en el móvil. El emulador no deja pasar el audio del ordenador a su micrófono, así que la versión
# de depuración de Monso las «oye» de archivos (TestMic): todo lo demás (reconocedor de voz del sistema,
# conversación, órdenes y voz de Monso) es lo de verdad.
if [ "${QA_PARTE:-base}" = "voz" ]; then
  MIC=/sdcard/Android/data/$PKG/files/microfono
  adb shell mkdir -p "$MIC"
  n=0
  decir() {  # $1: nombre de la frase (QA_FRASES/$1.pcm)
    n=$((n + 1))
    echo "digo: $(sed -n "s/^$1: «\(.*\)».*/\1/p" "$OUT/frases.txt" 2>/dev/null)"
    adb push "${QA_FRASES:-/tmp/frases}/$1.pcm" "$MIC/subiendo" > /dev/null 2>&1 \
      && adb shell mv "$MIC/subiendo" "$MIC/$(printf %02d $n)-$1.pcm" \
      || echo "AVISO: no se ha podido pasar $1 al micrófono de prueba"
  }
  hablando() { adb shell dumpsys activity services "$PKG" | grep -q "TalkService"; }
  # La pantalla de delante sin uiautomator (que mientras lee la pantalla desconecta los servicios de accesibilidad,
  # y Monso los necesita para tocar).
  delante() { adb shell dumpsys activity activities | grep -m1 "topResumedActivity" | sed 's/.* u0 //; s/ .*//'; }
  # Monso hablando (como con el botón de encendido): empieza la conversación con la escucha continua.
  adb shell am start -W -a android.intent.action.ASSIST -n "$PKG/.assist.AssistActivity"
  sleep 8
  shot 30-voz-escuchando
  decir alarma
  sleep 10
  shot 31-voz-alarma
  if has_text "puesta a las 7:30"; then echo "OK: por voz, alarma a las 7:30"; else echo "FALLO: por voz no ha puesto la alarma"; fi
  # Sin tocar nada: sigue escuchando tras contestar. Dicho de otra forma, igual de rápido (sin el modelo).
  sleep 7
  decir despertador
  sleep 10
  shot 31b-voz-despertador
  if has_text "puesta a las 8:15"; then echo "OK: por voz, «¿me pones el despertador…?» pone la alarma"; else echo "FALLO: por voz, «¿me pones el despertador…?» no ha puesto la alarma"; fi
  sleep 7
  # Varias Lauras: pregunta a cuál, y sigue escuchando la respuesta.
  decir laura
  sleep 10
  shot 31c-voz-a-cual
  if has_text "A cuál llamo"; then echo "OK: por voz, con varias Lauras pregunta a cuál llamar"; else echo "FALLO: por voz, con varias Lauras no pregunta a cuál"; fi
  sleep 6
  decir ninguno
  sleep 8
  shot 31d-voz-ninguno
  if has_text "no llamo a nadie"; then echo "OK: por voz, «ninguno» no llama a nadie"; else echo "FALLO: por voz, «ninguno» no ha cancelado la llamada"; fi
  sleep 4
  decir ajustes
  sleep 10
  shot 32-voz-ajustes
  ajustes=$(delante)
  echo "delante: $ajustes"
  if echo "$ajustes" | grep -qi "settings"; then echo "OK: por voz, abre Ajustes (sigue escuchando tras contestar)"; else echo "FALLO: por voz no ha abierto Ajustes"; fi
  # Ya con Monso en la burbuja, encima de Ajustes: manejar la app con la voz.
  decir google
  sleep 10
  shot 33-voz-toca
  dentro=$(delante)
  echo "delante: $dentro"
  if [ -n "$dentro" ] && [ "$dentro" != "$ajustes" ]; then echo "OK: por voz, «toca Google» entra en la opción"; else echo "FALLO: por voz, «toca Google» no ha entrado"; fi
  decir atras
  sleep 8
  shot 34-voz-atras
  vuelta=$(delante)
  echo "delante: $vuelta"
  if [ "$vuelta" = "$ajustes" ]; then echo "OK: por voz, «atrás» vuelve"; else echo "AVISO: por voz, «atrás» no ha vuelto a Ajustes"; fi
  if hablando; then
    decir gracias
    sleep 8
    shot 35-voz-gracias
    if hablando; then echo "FALLO: la conversación sigue tras «gracias»"; else echo "OK: «gracias» termina la conversación"; fi
  else
    echo "FALLO: la conversación ya había terminado antes de decir «gracias»"
  fi
  adb logcat -d | grep -E "MonsoEscucha|SpeechRecogni|RecognitionService|SodaSpeech|NetworkSpeech|AiAiSpeech|AudioRecord|audio_hw|AudioFlinger.*record" | tail -400 > "$OUT/voz-logcat.txt" || true
  adb shell input keyevent KEYCODE_HOME
  sleep 2
fi

adb shell dumpsys accessibility | grep -iE "monso|Bound services|Enabled services" > "$OUT/accesibilidad.txt" || true
adb shell dumpsys gfxinfo "$PKG" | grep -E "Total frames|Janky|percentile" > "$OUT/fluidez.txt" || true
adb logcat -d > "$OUT/logcat.txt"
grep -nE "FATAL EXCEPTION|ANR in $PKG|Process: $PKG, PID" "$OUT/logcat.txt" -A 25 > "$OUT/crash.txt" || true
adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" > "$OUT/top.txt" || true
echo "QA terminado"
exit 0
