// Ejecutor directo: evalúa el mismo preludio en el motor donde ya estamos, sin una caja aparte.
// Solo sirve para la prueba de paridad, cuando todo el motor corre dentro de QuickJS: así se
// comprueba que la física da lo mismo en V8 (Node y Chromium) que en un motor distinto.
// No tiene límites de cómputo ni de memoria: no se usa con reglas desconocidas.

import type { Ejecucion, Ejecutor } from "./ejecutor.ts";
import { PRELUDIO } from "./preludio.ts";

interface Preludio {
  preparar(regla: unknown): unknown;
  ejecutar(regla: unknown, entrada: string, semilla: number): string;
}

// El preludio borra eval del mundo, así que se guarda antes una referencia (eval indirecto).
const evaluar = globalThis.eval;
let preludio: Preludio | undefined;

export function crearEjecutorDirecto(fuente: string): Ejecutor {
  preludio ??= evaluar(PRELUDIO) as Preludio;
  const p = preludio;
  const regla = p.preparar(evaluar("(" + fuente + "\n)"));
  return {
    ejecutar(entrada: string, semilla: number): Ejecucion {
      const texto = p.ejecutar(regla, entrada, semilla >>> 0);
      if (texto.startsWith("!")) return { ok: false, fallo: "lanza", mensaje: texto.slice(1), coste: 0 };
      return { ok: true, salida: JSON.parse(texto) as unknown, coste: 0 };
    },
    liberar() {},
  };
}
