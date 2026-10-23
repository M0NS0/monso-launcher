#!/bin/bash
# Prueba de humo en un emulador: instala Monso, lo pone como pantalla de inicio,
# recorre las pantallas principales y guarda capturas y errores en qa-out/.
set -u
OUT=qa-out
mkdir -p "$OUT"
PKG=com.monso.launcher
APK=app/build/outputs/apk/debug/app-debug.apk

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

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
            break
PY
)
  if [ -n "$xy" ]; then adb shell input tap $xy; echo "tap '$1' -> $xy"; else echo "NO ENCONTRADO: $1"; fi
}

adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

adb install -r -g "$APK" || { echo "FALLO AL INSTALAR"; exit 0; }
adb shell cmd notification allow_listener "$PKG/$PKG.service.MonsoNotificationListener" || true
adb shell appops set "$PKG" GET_USAGE_STATS allow || true
adb shell settings put secure enabled_accessibility_services "$PKG/$PKG.agent.MonsoAccessibility" || true
adb shell settings put secure accessibility_enabled 1 || true
adb shell cmd package set-home-activity "$PKG/.MainActivity" || true
adb logcat -c

adb shell am start -W -n "$PKG/.MainActivity"
sleep 6
shot 01-bienvenida
tap_text "Empezar"
sleep 4
adb shell cmd notification post -S bigtext -t "Laura" "prueba1" "¿Te viene bien a las 21:00? He reservado en el italiano" > /dev/null 2>&1 || true
sleep 3
shot 02-inicio

# Abecedario: arrastrar por el borde derecho
adb shell input swipe 1050 1500 1050 2000 900
sleep 2
shot 03-abecedario
adb shell input keyevent KEYCODE_BACK
sleep 2

# Deslizar hacia arriba: Monso
adb shell input swipe 540 1900 540 900 200
sleep 3
shot 04-monso
adb shell input text "18%%20de%20240" 2>/dev/null || adb shell input text "18%de240"
sleep 2
shot 05-buscar
tap_text "Pedírselo a Monso"
sleep 3
shot 06-respuesta
adb shell input keyevent KEYCODE_BACK
sleep 1
adb shell input keyevent KEYCODE_BACK
sleep 2

# Mantener pulsado en un hueco: Personalizar
adb shell input swipe 540 600 540 600 1200
sleep 3
shot 07-personalizar
tap_text "Monso"
sleep 2
shot 08-ajustes-monso
tap_text "Bienestar"
sleep 3
shot 09-bienestar
adb shell input keyevent KEYCODE_BACK
sleep 2

# Pulsación larga en la primera favorita: menú de la app
adb shell input swipe 300 1450 300 1450 1200
sleep 3
shot 10-menu-app
adb shell input keyevent KEYCODE_BACK
sleep 1

# Abrir el asistente como lo haría el botón de encendido
adb shell am start -W -a android.intent.action.ASSIST
sleep 4
shot 11-asistente-encima
adb shell input keyevent KEYCODE_BACK
sleep 2
adb shell input keyevent KEYCODE_HOME
sleep 2
shot 12-inicio-final

adb logcat -d > "$OUT/logcat.txt"
grep -nE "FATAL EXCEPTION|AndroidRuntime|ANR in|Process: $PKG" "$OUT/logcat.txt" -A 25 > "$OUT/crash.txt" || true
adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" > "$OUT/top.txt" || true
echo "QA terminado"
exit 0
