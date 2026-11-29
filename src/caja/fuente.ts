// Antes de cargar una regla en la caja se comprueba que su fuente es exactamente una función
// (ni una llamada que devuelva una función, ni una función seguida de más código), y se sacan
// sus números literales: el banco los usa como valores interesantes para los casos de prueba.

import { parseExpressionAt, tokenizer, type Node } from "acorn";

export type Comprobacion = { ok: true } | { ok: false; motivo: string };

const OPCIONES = { ecmaVersion: 2023 } as const;

function analizar(fuente: string): Node | string {
  let nodo: Node;
  try {
    nodo = parseExpressionAt(fuente, 0, OPCIONES);
  } catch (e) {
    return `no se entiende el código: ${(e as Error).message}`;
  }
  try {
    const resto = tokenizer(fuente.slice(nodo.end), OPCIONES).getToken();
    if (resto.type.label !== "eof") return "después de la función hay más código; la regla debe ser una sola función";
  } catch (e) {
    return `no se entiende el código: ${(e as Error).message}`;
  }
  return nodo;
}

export function comprobarFuente(fuente: string): Comprobacion {
  const nodo = analizar(fuente);
  if (typeof nodo === "string") return { ok: false, motivo: nodo };
  if (nodo.type !== "FunctionExpression" && nodo.type !== "ArrowFunctionExpression") {
    return { ok: false, motivo: "la regla debe ser una sola función: function (mundo) { ... } o (mundo) => ..." };
  }
  const f = nodo as Node & { async?: boolean; generator?: boolean };
  if (f.async) return { ok: false, motivo: "la regla no puede ser async: tiene que devolver los efectos al momento" };
  if (f.generator) return { ok: false, motivo: "la regla no puede ser una función generadora (function*)" };
  return { ok: true };
}

/** Números que aparecen en la fuente, con su signo contrario. */
export function numerosDeFuente(fuente: string): number[] {
  const nodo = analizar(fuente);
  if (typeof nodo === "string") return [];
  const numeros = new Set<number>();
  const visitar = (n: unknown): void => {
    if (Array.isArray(n)) {
      for (const h of n) visitar(h);
      return;
    }
    if (typeof n !== "object" || n === null || typeof (n as Node).type !== "string") return;
    const nodo = n as Node & { value?: unknown };
    if (nodo.type === "Literal" && typeof nodo.value === "number" && Number.isFinite(nodo.value)) {
      numeros.add(nodo.value);
      numeros.add(-nodo.value);
    }
    for (const [clave, valor] of Object.entries(nodo)) {
      if (clave !== "loc" && clave !== "range") visitar(valor);
    }
  };
  visitar(nodo);
  return [...numeros];
}
