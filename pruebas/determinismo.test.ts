// Guardia del determinismo: el código del anfitrión que calcula estados (mundo, generador, banco,
// utilidades) solo puede usar operaciones que dan el mismo resultado bit a bit en todos los
// motores. Math.sin, Math.exp, Math.log, Math.pow o ** pueden variar en el último decimal de un
// navegador a otro, y eso rompería la partida compartida o el veredicto del comparador.
// Dentro de las reglas sí se pueden usar: allí siempre las calcula la misma compilación de QuickJS.

import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";

const PERMITIDAS = new Set(["sqrt", "abs", "min", "max", "floor", "ceil", "round", "trunc", "sign", "imul"]);
const CARPETAS = ["src/mundo", "src/banco", "src/util", "src/bloques"];

function sinCadenas(fuente: string): string {
  // Fuera comentarios y textos (las fuentes de las reglas del catálogo van en plantillas).
  return fuente
    .replace(/`(?:\\[\s\S]|[^`\\])*`/g, "``")
    .replace(/"(?:\\.|[^"\\\n])*"/g, '""')
    .replace(/'(?:\\.|[^'\\\n])*'/g, "''")
    .replace(/\/\*[\s\S]*?\*\//g, "")
    .replace(/\/\/.*$/gm, "");
}

describe("el anfitrión solo usa aritmética exacta", () => {
  for (const carpeta of CARPETAS) {
    for (const archivo of readdirSync(carpeta).filter((a) => a.endsWith(".ts"))) {
      it(`${carpeta}/${archivo}`, () => {
        const codigo = sinCadenas(readFileSync(join(carpeta, archivo), "utf8"));
        const usadas = [...codigo.matchAll(/Math\.([a-zA-Z0-9]+)/g)].map((m) => m[1] as string);
        const prohibidas = usadas.filter((f) => !PERMITIDAS.has(f));
        assert.deepEqual(prohibidas, [], `usa Math.${prohibidas.join(", Math.")}`);
        assert.ok(!/\*\*/.test(codigo), "usa el operador **");
      });
    }
  }
});
