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

# Toca el primer elemento cuyo texto contiene $1 (según el árbol de accesibilidad).
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1
  local xy
  xy=$(python3 - "$1" "$OUT/ui.xml" <<'PY'
import re, sys
text, path = sys.argv[1], sys.argv[2]
xml = open(path, encoding="utf-8", errors="ignore").read()
for m in re.finditer(r'<node [^>]*>', xml):
    node = m.group(0)
    t = re.search(r' text="([^"]*)"', node)
    d = re.search(r' content-desc="([^"]*)"', node)
    label = (t.group(1) if t else "") + " " + (d.group(1) if d else "")
    if text.lower() in label.lower():
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        if b:
            x1, y1, x2, y2 = map(int, b.groups())
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.stderr.write("nodo: " + label.strip()[:80] + " " + b.group(0) + "\n")
            break
PY
)
  cp "$OUT/ui.xml" "$OUT/ui-ultimo.txt" 2>/dev/null || true
  if [ -n "$xy" ]; then adb shell input tap $xy; echo "toque '$1' -> $xy"; else echo "NO ENCONTRADO: $1"; fi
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
adb logcat -c

adb shell am start -W -n "$PKG/.MainActivity"
sleep 8
# La accesibilidad se activa con la app ya abierta: si el proceso muere después,
# Android la da por «averiada» y no la vuelve a conectar.
adb shell settings put secure enabled_accessibility_services "$PKG/$PKG.agent.MonsoAccessibility" || true
adb shell settings put secure accessibility_enabled 1 || true
sleep 3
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

# Abecedario: arrastrar por el borde derecho
adb shell input swipe 1050 1500 1050 2000 900
sleep 4
shot 03-abecedario
adb shell input keyevent KEYCODE_BACK
sleep 3

# Deslizar hacia arriba: Monso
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
shot 07-personalizar
tap_text "Monso"
sleep 3
shot 08-ajustes-monso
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

adb shell dumpsys accessibility | grep -iE "monso|Bound services|Enabled services" > "$OUT/accesibilidad.txt" || true
adb shell dumpsys gfxinfo "$PKG" | grep -E "Total frames|Janky|percentile" > "$OUT/fluidez.txt" || true
adb logcat -d > "$OUT/logcat.txt"
grep -nE "FATAL EXCEPTION|ANR in $PKG|Process: $PKG, PID" "$OUT/logcat.txt" -A 25 > "$OUT/crash.txt" || true
adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" > "$OUT/top.txt" || true
echo "QA terminado"
exit 0
