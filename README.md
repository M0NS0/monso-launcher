# Forja

Compilador de reglas de juego: de una frase en castellano a una regla ejecutable, probada y explicada.
Es la pieza común de La ley oculta, Un mundo con todos los géneros, El enemigo también programa y los
mundos bifurcables.

```
frase + esquema del mundo
  1 Interpretar   el modelo devuelve código, paráfrasis, supuestos y ejemplos    (hito 3)
  2 Comprobar     que la fuente es una sola función y que los efectos existen   ✓
  3 Ejecutar      aislada, con tope de cómputo, memoria y pila                   ✓
  4 Probar        cientos de mundos de prueba: fallos, repetibilidad, pureza     ✓
  5 Confirmar     ejemplos concretos para que el jugador diga «sí, eso quería»  (hito 3)
```

## Estado

| Hito | Qué | Estado |
| --- | --- | --- |
| 1 | Núcleo: mundo, física determinista y caja aislada | ✓ La misma simulación da la misma huella, bit a bit, en Node, en Chromium y en QuickJS haciendo de anfitrión (6 escenarios, 1.900 ticks) |
| 2 | Banco de pruebas: generador, invariantes y comparador | ✓ Detecta los 20 sabotajes, acepta los 10 equivalentes y da por buenas las 10 referencias, en unos 8 s |
| 3 | Compilador con Claude y banco de frases | Pendiente: necesita una clave de Claude |
| 4 | La ley oculta v0, el laboratorio en el navegador | Pendiente |
| 5 | Leyes generadas cada noche | Pendiente |

## Cómo funciona

**Lógica abierta, efectos cerrados.** Una regla es una sola función de JavaScript: `(mundo) => [efectos]`.
Dentro puede calcular lo que quiera, pero solo puede devolver cuatro efectos (`acelerar`, `fijar`,
`eliminar` y `crear`), que el motor valida uno a uno. Un ejemplo:

```js
// Los cuerpos rojos caen hacia arriba y todos los demás, hacia abajo.
(mundo) => mundo.cuerpos.map((c) => ({ tipo: "acelerar", id: c.id, ay: c.color === "rojo" ? 9.8 : -9.8 }))
```

El contrato completo del laboratorio (propiedades, rangos, efectos y condiciones) está en
`describirLaboratorio()`, en `src/mundo/esquema.ts`. Es el texto que leerá el modelo en el hito 3.

**La caja** (`src/caja/`). Cada regla corre en su propio runtime de QuickJS compilado a WebAssembly: sin
red, sin archivos, sin reloj, con tope de cómputo (100 unidades, unos 17 ms), de memoria (16 MB) y de
pila. `Math.random` funciona con una semilla que pone el mundo. Todo lo alcanzable está congelado, así
que una regla no puede guardar nada de una llamada a otra (las pruebas lo intentan de diez maneras).
Es la misma compilación en Node y en el navegador.

**El desenlace** (`src/mundo/efectos.ts`). Lo que de verdad va a pasar en un tick (aceleraciones
sumadas y limitadas, valores llevados a su rango, cuerpos creados hasta el máximo) se calcula en un solo
sitio, y lo usan tanto la simulación como el comparador.

**El comparador** (`src/banco/comparador.ts`). Ejecuta dos reglas sobre los mismos mundos de prueba y
devuelve el porcentaje de acuerdo y el contraejemplo más pequeño que encuentra, contado en castellano.
Por ejemplo: «cuerpo 11: color pasa a rojo con la referencia y a azul con el sabotaje; caso: un cuerpo
azul quieto a 500 grados». No interviene ningún modelo: es el veredicto de La ley oculta.

**El generador** (`src/banco/generador.ts`) no sabe nada de las reglas que prueba. Los casos raros
salen de sesgos genéricos (bordes de cada rango, números redondos, empates, cuerpos que se tocan) y de
los números que aparecen en la fuente de las reglas: si una regla dice `>= 500`, se prueba el 500.

## Uso

Necesita Node 22.18 o posterior (ejecuta TypeScript directamente, sin compilar).

```sh
npm ci
npm test          # 92 pruebas, unos 11 s
npm run banco     # el banco del hito 2, con el informe de cada ley
npm run paridad   # el hito 1: Node, Chromium y QuickJS (necesita Chromium de Playwright)
npm run tipos     # comprobación de tipos
```

Cada subida a GitHub ejecuta las cuatro cosas (`.github/workflows/forja.yml`).

## Carpetas

```
src/mundo/      esquema del laboratorio, efectos, física y simulación
src/caja/       la caja de QuickJS, su preludio y la comprobación de la fuente
src/banco/      generador, comparador, encogedor, revisión de una regla y el catálogo de leyes
src/paridad/    escenarios de la prueba de paridad y sus entradas para el navegador y QuickJS
src/util/       azar con semilla, texto canónico y huellas
pruebas/        pruebas automáticas (node --test)
herramientas/   banco y paridad desde la línea de órdenes
```

## Decisiones y límites conocidos

- **Determinismo.** El código del anfitrión que calcula estados solo usa `+ - * /` y `Math.sqrt`,
  `abs`, `min`, `max`, `floor`... que dan lo mismo en todos los motores. `pruebas/determinismo.test.ts`
  falla si alguien añade `Math.sin`, `Math.exp`, `**`, etc. Dentro de las reglas sí se pueden usar,
  porque siempre las calcula la misma compilación de QuickJS.
- **La paridad** solo se ha probado en Chromium y en QuickJS. Firefox y Safari deberían coincidir por
  lo anterior, pero no está comprobado.
- **El tope de cómputo** se cuenta en unidades de QuickJS, no en milisegundos, así que el resultado es
  el mismo en cualquier máquina. Es grueso: sirve como límite, todavía no como «maná».
- **El margen de comparación** es de 1e-6 más 1e-9 relativo, para que el redondeo de dos fórmulas
  equivalentes no cuente como diferencia.
- **Reglas con azar.** Dos reglas con azar solo coinciden si usan el azar igual. Para La ley oculta
  harán falta leyes sin azar o una comparación por distribuciones.
- **El catálogo** y sus sabotajes se escribieron a la vez que el generador, así que el banco no
  demuestra que encuentre cualquier error. El banco de frases del hito 3 lo pondrá a prueba con
  código escrito por otro: el modelo.

## Mover a su propio repositorio

Ahora vive en la rama `ccr-37f20a74-kxj5le` de `monso-launcher`, sin ningún archivo ni commit del
launcher. Para llevarla a un repositorio nuevo y vacío, con su historia:

```sh
git clone --branch ccr-37f20a74-kxj5le --single-branch https://github.com/M0NS0/monso-launcher.git forja
cd forja
git remote set-url origin https://github.com/M0NS0/forja.git
git push -u origin HEAD:main
```
