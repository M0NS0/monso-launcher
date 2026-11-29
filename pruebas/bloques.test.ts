// El lenguaje de bloques: el intérprete y el código compilado tienen que dar lo mismo, y una ley de
// bloques tiene que coincidir con la regla escrita a mano que dice lo mismo.

import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { cajaDe } from "../src/caja/caja.ts";
import { comparar } from "../src/banco/comparador.ts";
import { LEYES } from "../src/banco/catalogo.ts";
import { revisarRegla } from "../src/banco/invariantes.ts";
import { compilarLey } from "../src/bloques/compilar.ts";
import { interpreteDe } from "../src/bloques/interprete.ts";
import { numerosDeLey, validarLey, type LeyDeBloques } from "../src/bloques/lenguaje.ts";
import { describirLey } from "../src/bloques/texto.ts";
import { LEYES_OCULTAS, leyDelDia } from "../src/juego/leyes.ts";

describe("las leyes ocultas", () => {
  LEYES_OCULTAS.forEach(({ ley }, i) => {
    const nombre = `ley ${i + 1}: ${describirLey(ley).join(" ")}`;

    it(`${nombre} · es válida`, () => assert.equal(validarLey(ley), null));

    it(`${nombre} · el intérprete y el código compilado coinciden`, async () => {
      const caja = await cajaDe(compilarLey(ley));
      const c = comparar(interpreteDe(ley), caja, { casos: 300, valores: numerosDeLey(ley), nombres: ["el intérprete", "el código"] });
      caja.liberar();
      assert.equal(c.coincidencias, c.casos, c.contraejemplo?.diferencia);
      assert.equal(c.fallosA + c.fallosB, 0);
    });

    it(`${nombre} · sale limpia en la revisión`, () => {
      const r = revisarRegla(interpreteDe(ley), { casos: 200, simulaciones: 2, ticks: 100 });
      assert.deepEqual(r.hallazgos.map((h) => h.mensaje), []);
    });
  });
});

describe("los bloques dicen lo mismo que el código a mano", () => {
  const mismas: [string, LeyDeBloques][] = [
    ["gravedad-por-color", LEYES_OCULTAS[0]!.ley],
    ["rojo-al-calentarse", LEYES_OCULTAS[1]!.ley],
    ["rozamiento-de-los-neutros", LEYES_OCULTAS[3]!.ley],
    ["nacimientos", LEYES_OCULTAS[4]!.ley],
    ["flotacion-por-calor", LEYES_OCULTAS[5]!.ley],
    ["enfriamiento-amarillo", LEYES_OCULTAS[6]!.ley],
    ["alternancia-de-color", LEYES_OCULTAS[7]!.ley],
    ["atraccion-de-los-pesados", LEYES_OCULTAS[8]!.ley],
  ];
  for (const [id, ley] of mismas) {
    it(id, async () => {
      const ref = LEYES.find((l) => l.id === id);
      assert.ok(ref);
      const caja = await cajaDe(ref.referencia);
      const c = comparar(caja, interpreteDe(ley), { casos: 300, valores: numerosDeLey(ley), nombres: ["el código a mano", "los bloques"] });
      caja.liberar();
      assert.equal(c.coincidencias, c.casos, c.contraejemplo?.diferencia);
    });
  }

  it("color-por-choque (también con empates de temperatura)", async () => {
    const ref = LEYES.find((l) => l.id === "color-por-choque");
    assert.ok(ref);
    const caja = await cajaDe(ref.referencia);
    const c = comparar(caja, interpreteDe(LEYES_OCULTAS[2]!.ley), { casos: 300 });
    caja.liberar();
    assert.equal(c.coincidencias, c.casos, c.contraejemplo?.diferencia);
  });
});

describe("el comparador como juez del juego", () => {
  it("una hipótesis casi buena no llega al 100 % y da un contraejemplo", () => {
    const real = LEYES_OCULTAS[1]!.ley;
    const casi: LeyDeBloques = {
      reglas: [{ ambito: "cuerpo", si: [{ tipo: "numero", propiedad: "temperatura", comparador: ">", valor: 500 }], haz: { tipo: "colorear", color: "rojo" } }],
    };
    const c = comparar(interpreteDe(casi), interpreteDe(real), { casos: 300, valores: numerosDeLey(casi), nombres: ["tu ley", "la ley real"] });
    assert.ok(c.coincidencias < c.casos);
    assert.match(c.contraejemplo?.diferencia ?? "", /temperatura|color/);
    assert.equal(c.contraejemplo?.caso.mundo.cuerpos[0]?.temperatura, 500);
  });

  it("cada día toca una ley, empezando por la 1", () => {
    assert.equal(leyDelDia(new Date(2026, 10, 29)).numero, 1);
    assert.equal(leyDelDia(new Date(2026, 11, 1)).numero, 3);
    assert.equal(leyDelDia(new Date(2026, 10, 29 + LEYES_OCULTAS.length)).oculta, LEYES_OCULTAS[0]);
  });
});
