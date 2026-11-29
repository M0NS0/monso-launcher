// El banco del hito 2: pasa el catálogo entero por el comparador y la revisión.
// - Cada referencia tiene que salir limpia (sin fallos, repetible, pura, estable en simulación).
// - Cada equivalente tiene que coincidir con su referencia en el 100 % de los casos.
// - Cada sabotaje tiene que ser detectado: o no coincide en algún caso, o falla.

import type { QuickJSWASMModule } from "quickjs-emscripten-core";
import { Caja } from "../caja/caja.ts";
import { numerosDeFuente } from "../caja/fuente.ts";
import { LEYES, type Ley } from "./catalogo.ts";
import { comparar, type Comparacion } from "./comparador.ts";
import { revisarRegla, type Revision } from "./invariantes.ts";

export interface ResultadoLey {
  ley: Ley;
  referencia: Revision;
  equivalentes: Comparacion[];
  sabotajes: Comparacion[];
}

export interface ResultadoBanco {
  leyes: ResultadoLey[];
  referenciasLimpias: number;
  equivalentesAceptados: number;
  equivalentes: number;
  sabotajesDetectados: number;
  sabotajes: number;
  ms: number;
}

export interface OpcionesBanco {
  casos?: number;
  semilla?: number;
}

function cajaDeFuente(motor: QuickJSWASMModule, fuente: string): Caja {
  const r = Caja.crear(motor, fuente);
  if (!r.ok) throw new Error(`Una regla del catálogo no carga: ${r.motivo}\n${fuente}`);
  return r.caja;
}

export function ejecutarBanco(motor: QuickJSWASMModule, opciones: OpcionesBanco = {}, leyes: readonly Ley[] = LEYES): ResultadoBanco {
  const inicio = Date.now();
  const casos = opciones.casos ?? 400;
  const semilla = opciones.semilla ?? 1;
  const resultados: ResultadoLey[] = [];
  for (const ley of leyes) {
    const ref = cajaDeFuente(motor, ley.referencia);
    const referencia = revisarRegla(ref, { casos, semilla, fuente: ley.referencia });
    const equivalentes = ley.equivalentes.map((fuente) => {
      const otra = cajaDeFuente(motor, fuente);
      const c = comparar(ref, otra, { casos, semilla, valores: [...numerosDeFuente(ley.referencia), ...numerosDeFuente(fuente)], nombres: ["la referencia", "el equivalente"] });
      otra.liberar();
      return c;
    });
    const sabotajes = ley.sabotajes.map(({ fuente }) => {
      const otra = cajaDeFuente(motor, fuente);
      const c = comparar(ref, otra, { casos, semilla, valores: [...numerosDeFuente(ley.referencia), ...numerosDeFuente(fuente)], nombres: ["la referencia", "el sabotaje"] });
      otra.liberar();
      return c;
    });
    ref.liberar();
    resultados.push({ ley, referencia, equivalentes, sabotajes });
  }
  const todos = <T>(f: (r: ResultadoLey) => T[]) => resultados.flatMap(f);
  return {
    leyes: resultados,
    referenciasLimpias: resultados.filter((r) => r.referencia.hallazgos.length === 0).length,
    equivalentesAceptados: todos((r) => r.equivalentes).filter(aceptado).length,
    equivalentes: todos((r) => r.equivalentes).length,
    sabotajesDetectados: todos((r) => r.sabotajes).filter(detectado).length,
    sabotajes: todos((r) => r.sabotajes).length,
    ms: Date.now() - inicio,
  };
}

export function aceptado(c: Comparacion): boolean {
  return c.coincidencias === c.casos && c.fallosA === 0 && c.fallosB === 0;
}

export function detectado(c: Comparacion): boolean {
  return c.coincidencias < c.casos || c.fallosB > 0;
}
