// Hito 2: el banco detecta los 20 sabotajes, acepta todas las versiones equivalentes y da por
// buenas todas las referencias. Además, el comparador encoge los contraejemplos hasta algo legible.

import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { cajaDe, cargarMotor } from "../src/caja/caja.ts";
import { aceptado, detectado, ejecutarBanco } from "../src/banco/banco.ts";
import { LEYES } from "../src/banco/catalogo.ts";
import { comparar } from "../src/banco/comparador.ts";
import { numerosDeFuente } from "../src/caja/fuente.ts";

describe("el banco de reglas", async () => {
  const resultado = ejecutarBanco(await cargarMotor());

  it("tiene 20 sabotajes", () => assert.equal(resultado.sabotajes, 20));

  for (const r of resultado.leyes) {
    it(`${r.ley.id}: la referencia sale limpia`, () => {
      assert.deepEqual(r.referencia.hallazgos.map((h) => `${h.tipo}: ${h.mensaje}`), []);
    });
    r.equivalentes.forEach((c, i) => {
      it(`${r.ley.id}: acepta el equivalente ${i + 1}`, () => {
        assert.ok(aceptado(c), c.contraejemplo?.diferencia ?? `fallos ${c.fallosA}/${c.fallosB}`);
      });
    });
    r.sabotajes.forEach((c, i) => {
      it(`${r.ley.id}: detecta el sabotaje «${r.ley.sabotajes[i]?.descripcion}»`, () => {
        assert.ok(detectado(c));
        assert.ok(c.contraejemplo !== null);
      });
    });
  }
});

describe("el comparador", () => {
  it("encoge el contraejemplo a lo mínimo", async () => {
    const ley = LEYES.find((l) => l.id === "gravedad-por-color");
    assert.ok(ley);
    const a = await cajaDe(ley.referencia);
    const b = await cajaDe(ley.sabotajes[1]?.fuente as string);
    const c = comparar(a, b, { casos: 200 });
    a.liberar();
    b.liberar();
    assert.equal(c.contraejemplo?.caso.mundo.cuerpos.length, 1);
    assert.equal(c.contraejemplo?.caso.mundo.cuerpos[0]?.color, "rojo");
  });

  it("saca de la fuente los números que conviene probar", () => {
    const n = numerosDeFuente(`(m) => m.cuerpos.filter((c) => c.temperatura >= 500).map((c) => ({ v: c.x * 0.5 }))`);
    assert.ok(n.includes(500) && n.includes(-500) && n.includes(0.5));
  });

  it("da el mismo veredicto con la misma semilla", async () => {
    const ley = LEYES.find((l) => l.id === "cargas");
    assert.ok(ley);
    const a = await cajaDe(ley.referencia);
    const b = await cajaDe(ley.sabotajes[0]?.fuente as string);
    const uno = comparar(a, b, { casos: 100, semilla: 5 });
    const dos = comparar(a, b, { casos: 100, semilla: 5 });
    a.liberar();
    b.liberar();
    assert.equal(uno.coincidencias, dos.coincidencias);
    assert.equal(uno.contraejemplo?.diferencia, dos.contraejemplo?.diferencia);
  });
});
