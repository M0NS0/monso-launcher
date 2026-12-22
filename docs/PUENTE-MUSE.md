# Puente de Muse

Muse (el agente que vive en otra máquina) controla el móvil **a través de Monso**: lee la pantalla, toca,
escribe, desliza y abre apps. Sin modelo en el móvil y sin API de pago: el que piensa es Muse; Monso solo
hace lo que le piden, con los mismos límites que su propio asistente.

El puente es un pequeño servidor HTTP dentro de Monso (puerto **8765**) que solo atiende a aparatos de tu
red de **Tailscale** y solo con la **clave** que crea el móvil. Está apagado de serie.

## Emparejar

1. **Tailscale en el móvil**: instala Tailscale desde Play Store e inicia sesión con **la misma cuenta** que
   la máquina de Muse. Déjalo conectado (y con la batería «Sin restricciones» en HyperOS, si no lo corta).
2. **Servicio de accesibilidad de Monso** encendido (Personalizar › Monso › Usar otras apps por ti): sin él
   el puente contesta, pero no puede leer ni tocar la pantalla.
3. **Encender el puente**: Personalizar › Monso › Puente de Muse › «Encender el puente». Aparece un aviso fijo
   «Puente de Muse activo» (con «Apagar») y la línea de estado dice en qué IP de Tailscale escucha.
4. **Copiar la clave**: «Mostrar la clave» › «Copiar». En la máquina de Muse:

   ```sh
   export MONSO_MOVIL_HOST=100.x.y.z        # o el nombre de Tailscale del móvil
   export MONSO_MOVIL_TOKEN='la-clave'      # nunca en el código ni en un repositorio
   python3 tools/puente/movil.py estado
   ```

   «Nueva clave» invalida la anterior al momento (habrá que cambiarla también en Muse).

`tools/puente/movil.py` usa el proxy de Tailscale de la máquina: toma el host de `HTTPS_PROXY` y le pone el
puerto **3130** para las peticiones `http://`. Sin `HTTPS_PROXY` conecta directo (sirve en una LAN de pruebas o
si la máquina tiene Tailscale como VPN normal) y lo avisa.

## API

Todo con `Authorization: Bearer <clave>`. Respuestas JSON en UTF-8, siempre con `ok`. Una petición por
conexión (`Connection: close`). En los ejemplos:

```sh
M=http://$MONSO_MOVIL_HOST:8765
A="Authorization: Bearer $MONSO_MOVIL_TOKEN"
```

(Con el proxy de Tailscale, añade `-x http://<host del proxy>:3130` a cada `curl`.)

### `GET /estado`

```sh
curl -s -H "$A" $M/estado
```

```json
{"ok":true,"puente":true,"version":"0.1.123","accesibilidad":true,"ocupado":false,
 "app_delante":"WhatsApp","paquete_delante":"com.whatsapp","protegida":false,
 "pantalla_encendida":true,"bloqueado":false,"bateria":{"nivel":76,"cargando":false}}
```

`ocupado` es true si hay una acción del puente en marcha o el asistente de Monso está usando el móvil.

### `GET /pantalla?imagen=0|1&compacta=0|1`

```sh
curl -s -H "$A" "$M/pantalla"
curl -s -H "$A" "$M/pantalla?imagen=1" | python3 -c 'import sys,json,base64; d=json.load(sys.stdin); open("p.jpg","wb").write(base64.b64decode(d["imagen_base64"]))'
```

```json
{"ok":true,"paquete":"com.android.settings","app":"Ajustes","escala":0.4,"compacta":false,
 "descripcion":"App delante: Ajustes (com.android.settings). Pantalla de 492×1024.\nElementos ([id] tipo «texto» acciones @x,y):\n[1] lista desliza @246,560\n[2] texto «Wi-Fi» toca @120,210\n…"}
```

- `descripcion`: lo mismo que ve el agente de Monso. Cada elemento lleva su `[id]` y sus coordenadas `@x,y`
  en la escala de la descripción (`escala` = tamaño de la descripción / pantalla real; la captura usa la misma).
- `compacta=1`: menos elementos y sin coordenadas (la que usa el cerebro del móvil).
- `imagen=1`: añade `imagen_base64` (JPEG). Si Android no la da (ventana segura, pantalla apagada), sale
  `imagen_error`.
- Con una **app protegida** delante: `403 {"ok":false,"error":"protegida","paquete":…,"app":…}`, sin
  descripción ni captura.

Los `[id]` valen para la **siguiente** acción: se refieren a la última pantalla que se te ha dado (la de
`/pantalla` o la que vuelve con cada acción).

### `POST /accion`

```sh
curl -s -H "$A" -H 'Content-Type: application/json' -d '{"tipo":"tocar","id":2}' $M/accion
curl -s -H "$A" -H 'Content-Type: application/json' -d '{"tipo":"escribir","texto":"Llego en 10 min","enviar":true,"imagen":true}' "$M/accion"
```

| tipo | campos | qué hace |
|---|---|---|
| `tocar` | `id` | toca el elemento `[id]` de la última pantalla |
| `tocar_en` | `x`, `y` | toca un punto, en coordenadas de la descripción o la captura |
| `escribir` | `texto`, `id`?, `enviar`? | escribe en el campo `[id]` (o en el que tiene el foco); `enviar` pulsa Intro |
| `desplazar` | `direccion` (`abajo`·`arriba`·`izquierda`·`derecha`, de serie `abajo`) | desliza para ver más |
| `deslizar` | `x1`,`y1`,`x2`,`y2`, `duracion_ms`? (50–5000, de serie 380) | gesto libre, en coordenadas de la descripción |
| `volver` · `inicio` · `recientes` · `notificaciones` · `bloquear` | — | botones del sistema; `bloquear` apaga la pantalla |
| `abrir_app` | `app` (nombre, p. ej. «WhatsApp») | abre la app que mejor encaja |
| `esperar` | `segundos` (0–8, admite decimales; de serie 2) | espera |

Tras la acción espera a que la pantalla se calme y devuelve la nueva:

```json
{"ok":true,"tipo":"tocar","mensaje":"Tocado.","pantalla":{"ok":true,"paquete":"…","descripcion":"…"}}
```

La captura solo va si se pide (`?imagen=1` o `"imagen":true` en el cuerpo); `?compacta=1` también vale.

Códigos: `200` hecho (o intentado: mira `ok` y `mensaje`), `400` acción mal escrita, `401` sin clave o
clave mala, `403` lo impiden los límites (`error`: `protegida`, `pago`, `sensible`), `409` ocupado, `503`
accesibilidad apagada.

### `POST /acciones` (macro)

```sh
curl -s -H "$A" -H 'Content-Type: application/json' \
  -d '{"acciones":[{"tipo":"inicio"},{"tipo":"abrir_app","app":"Reloj"},{"tipo":"esperar","segundos":1}],"imagen":false}' \
  $M/acciones
```

Hasta **30** acciones, que se validan todas antes de empezar (una mal escrita: `400` diciendo cuál). Se hacen
en orden; entre paso y paso Monso espera a que la pantalla se calme y la **vuelve a leer** (sin captura), así
que los `id` del segundo paso en adelante se buscan en la pantalla de ese momento (el primero usa la última que
viste). Se para en cuanto un paso falla, choca con un límite, la app de delante pasa a ser protegida o se toca
«Parar» en el móvil.

```json
{"ok":false,"hechos":1,"total":3,"mensaje":"Paso 2 (abrir_app): No encuentro la app «Relojj».",
 "pasos":[{"paso":1,"tipo":"inicio","ok":true,"mensaje":"En el inicio."},
          {"paso":2,"tipo":"abrir_app","ok":false,"mensaje":"No encuentro la app «Relojj»."}],
 "pantalla":{…}}
```

Una macro siempre contesta `200` (aunque pare a medias): el resultado está en `ok`, `error` y `pasos`.

### Con `tools/puente/movil.py`

```sh
python3 tools/puente/movil.py estado
python3 tools/puente/movil.py pantalla --compacta
python3 tools/puente/movil.py pantalla --imagen --guardar-imagen /tmp/movil.jpg
python3 tools/puente/movil.py accion '{"tipo":"abrir_app","app":"Ajustes"}'
python3 tools/puente/movil.py macro '[{"tipo":"inicio"},{"tipo":"abrir_app","app":"Reloj"}]'
echo '[{"tipo":"volver"},{"tipo":"volver"}]' | python3 tools/puente/movil.py macro -
```

Imprime el JSON legible; la captura no se vuelca entera salvo con `--imagen-cruda`. Sale con código 0 si `ok`.

## En el móvil, mientras Muse trabaja

Arriba aparece la píldora de Monso, «Muse · …», con lo que está haciendo y un botón **Parar**: la acción en
curso termina (o la espera se corta) y no se hace ningún paso más de la macro. Al acabar desaparece.

Una cosa a la vez: si ya hay una acción o macro del puente en marcha, o el asistente de Monso está usando el
móvil, el puente contesta `409 ocupado` al momento (no hace cola). Si el asistente empieza a usar el móvil
**en medio** de una macro de Muse, los dos comparten la píldora: el «Parar» seguirá parando a Muse, y la
píldora puede quitarse cuando acabe el primero. Mejor no mezclarlos.

## Seguridad

- **Solo Tailscale**: se aceptan conexiones de `100.64.0.0/10` (las IP de Tailscale) y del propio móvil
  (`127.0.0.1`/`::1`). Cualquier otra (la wifi de casa, una red pública) se cierra sin respuesta.
- **Clave obligatoria**: 24 bytes al azar creados en el móvil (base64url, 32 caracteres), guardada cifrada con
  el almacén seguro de Android como las claves de la IA. No entra en la copia de la configuración. Se compara
  en tiempo constante. Sin clave o con una mala: `401`.
- **Topes**: cuerpo de 256 KB, cabeceras de 8 KB por línea y 64 como mucho, 15 s para recibir la petición,
  8 conexiones a la vez.
- Apagado de serie. Se apaga desde Personalizar o con «Apagar» en el aviso; al apagarlo se cierra el puerto.
- Cualquiera con la clave y dentro de tu Tailscale puede usar el móvil como Muse: trátala como una contraseña y
  cámbiala («Nueva clave») si se ha visto donde no debía.

## Lo que no puede hacer

Los límites son los del agente de Monso (el mismo código, `agent/ScreenGuards.kt`):

- **Apps protegidas** (banca, pagos, cripto y las que marques en Personalizar › Monso): ni se leen ni se
  tocan. Con una delante, `/pantalla` da `403` y solo se admiten `inicio`, `bloquear` y `esperar` (para salir).
  `abrir_app` no abre una protegida.
- **Contraseñas y códigos**: no escribe en campos de contraseña, PIN, código, tarjeta o IBAN, ni textos que
  parezcan un código (de 4 a 8 cifras).
- **Pagos**: no toca botones de pagar, comprar, confirmar pedido, suscribirse, Bizum o transferir.
- **Móvil bloqueado**: con la pantalla de bloqueo no puede desbloquear (no escribe el PIN). `/estado` dice si
  está bloqueado.
- Ventanas seguras (p. ej. algunas apps de vídeo o de banca): Android no deja capturarlas.

## Límites de Android

- El puente es un servicio en primer plano de tipo `dataSync`. **Desde Android 15** (el POCO X7 Pro con
  HyperOS 2 lo es):
  - puede estar como mucho **6 horas al día** en primer plano; el contador se reinicia cada vez que abres
    Monso. Al llegar al tope Android lo para; se vuelve a encender solo al ir al inicio.
  - **no puede arrancar al encender el móvil** (BOOT_COMPLETED ya no deja arrancar `dataSync`): se enciende en
    cuanto aparece el inicio de Monso tras desbloquear.
- Si Android no deja arrancarlo (por estar en segundo plano), el estado lo dice y se reintenta al volver al
  inicio.
- En HyperOS conviene dejar la batería de Monso «Sin restricciones» e «Inicio automático» activado.
