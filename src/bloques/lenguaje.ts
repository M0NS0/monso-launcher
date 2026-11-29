// El lenguaje de bloques: leyes que se montan con piezas en vez de escribirse. Es el camino sin
// modelo: una ley de bloques se ejecuta con el intérprete (sin eval ni WebAssembly, así que sirve
// en cualquier página) o se compila a una regla de JavaScript para la caja. Las dos vías tienen
// que dar lo mismo; pruebas/bloques.test.ts lo comprueba con el comparador.
//
// Todas las reglas de una ley miran la misma instantánea. Sus efectos se juntan en orden: si dos
// reglas cambian la misma propiedad del mismo cuerpo, gana la última.

import { COLORES, LABORATORIO, esColor, type Color } from "../mundo/esquema.ts";

export const PROPIEDADES_BLOQUE = ["masa", "radio", "carga", "temperatura", "vx", "vy", "x", "y"] as const;
export type PropiedadBloque = (typeof PROPIEDADES_BLOQUE)[number];

export const SUMABLES = ["masa", "radio", "carga", "temperatura"] as const;
export type Sumable = (typeof SUMABLES)[number];

export const COMPARADORES = ["<", "<=", "=", ">=", ">", "!="] as const;
export type Comparador = (typeof COMPARADORES)[number];

export const DIRECCIONES = ["arriba", "abajo", "izquierda", "derecha"] as const;
export type Direccion = (typeof DIRECCIONES)[number];

/** Cuál de los dos cuerpos de un choque. "ambos" son los dos; el resto, uno (si empatan, ninguno). */
export const QUIENES = ["ambos", "frio", "caliente", "ligero", "pesado"] as const;
export type Quien = (typeof QUIENES)[number];
export type Uno = Exclude<Quien, "ambos">;

export type Condicion =
  | { tipo: "color"; es: boolean; color: Color }
  | { tipo: "numero"; propiedad: PropiedadBloque; comparador: Comparador; valor: number };

export type CondicionCuerpo = Condicion | { tipo: "cadaTicks"; ticks: number };

export type CondicionChoque =
  | { tipo: "pareja"; cuantos: "ambos" | "alguno" | "ninguno"; condicion: Condicion }
  | { tipo: "cadaTicks"; ticks: number };

export type AccionCuerpo =
  | { tipo: "empujar"; direccion: Direccion; fuerza: number; porCada?: PropiedadBloque }
  | { tipo: "colorear"; color: Color }
  | { tipo: "sumar"; propiedad: Sumable; cantidad: number }
  | { tipo: "frenar"; porcentaje: number }
  | { tipo: "desaparecer" }
  | { tipo: "atraer"; fuerza: number; repele: boolean };

export type AccionChoque =
  | { tipo: "tomarColor"; quien: Uno }
  | { tipo: "colorear"; quien: Quien; color: Color }
  | { tipo: "sumar"; quien: Quien; propiedad: Sumable; cantidad: number }
  | { tipo: "desaparecer"; quien: Quien }
  | { tipo: "nacer"; color: Color };

export type Regla =
  | { ambito: "cuerpo"; si: CondicionCuerpo[]; haz: AccionCuerpo }
  | { ambito: "choque"; si: CondicionChoque[]; haz: AccionChoque };

export interface LeyDeBloques {
  reglas: Regla[];
}

/** Lo que nace en un choque: pequeño y ligero, en el punto medio. */
export const NACIDO = { radio: 0.5, masa: 0.5 };

// --------------------------------------------------------------------------- validación

const esNumero = (v: unknown): v is number => typeof v === "number" && Number.isFinite(v);
const de = <T extends string>(lista: readonly T[], v: unknown): v is T => typeof v === "string" && (lista as readonly string[]).includes(v);

function validarCondicion(c: Condicion): string | null {
  if (c.tipo === "color") return esColor(c.color) && typeof c.es === "boolean" ? null : "color desconocido";
  if (!de(PROPIEDADES_BLOQUE, c.propiedad)) return `propiedad desconocida ${String(c.propiedad)}`;
  if (!de(COMPARADORES, c.comparador)) return `comparación desconocida ${String(c.comparador)}`;
  return esNumero(c.valor) ? null : "el valor tiene que ser un número";
}

function validarTicks(ticks: unknown): string | null {
  return Number.isInteger(ticks) && (ticks as number) >= 1 && (ticks as number) <= 1000 ? null : "cada cuántos ticks: un entero de 1 a 1000";
}

/** null si la ley es válida; si no, qué falla. */
export function validarLey(ley: LeyDeBloques): string | null {
  if (!Array.isArray(ley.reglas)) return "la ley necesita una lista de reglas";
  if (ley.reglas.length > 20) return "como mucho 20 reglas";
  for (const [i, r] of ley.reglas.entries()) {
    const fallo = validarRegla(r);
    if (fallo !== null) return `regla ${i + 1}: ${fallo}`;
  }
  return null;
}

function validarRegla(r: Regla): string | null {
  if (r.ambito === "cuerpo") {
    for (const c of r.si) {
      const f = c.tipo === "cadaTicks" ? validarTicks(c.ticks) : validarCondicion(c);
      if (f !== null) return f;
    }
    const a = r.haz;
    switch (a.tipo) {
      case "empujar":
        if (!de(DIRECCIONES, a.direccion)) return "dirección desconocida";
        if (a.porCada !== undefined && !de(PROPIEDADES_BLOQUE, a.porCada)) return "propiedad desconocida";
        return esNumero(a.fuerza) ? null : "la fuerza tiene que ser un número";
      case "colorear":
        return esColor(a.color) ? null : "color desconocido";
      case "sumar":
        return de(SUMABLES, a.propiedad) && esNumero(a.cantidad) ? null : "sumar necesita una propiedad y un número";
      case "frenar":
        return esNumero(a.porcentaje) && a.porcentaje >= 0 && a.porcentaje <= 100 ? null : "frenar: un porcentaje de 0 a 100";
      case "desaparecer":
        return null;
      case "atraer":
        return esNumero(a.fuerza) && typeof a.repele === "boolean" ? null : "la fuerza tiene que ser un número";
    }
    return "acción desconocida";
  }
  if (r.ambito === "choque") {
    for (const c of r.si) {
      if (c.tipo === "cadaTicks") {
        const f = validarTicks(c.ticks);
        if (f !== null) return f;
      } else {
        if (!de(["ambos", "alguno", "ninguno"] as const, c.cuantos)) return "¿los dos, alguno o ninguno?";
        const f = validarCondicion(c.condicion);
        if (f !== null) return f;
      }
    }
    const a = r.haz;
    switch (a.tipo) {
      case "tomarColor":
        return de(QUIENES, a.quien) && (a.quien as string) !== "ambos" ? null : "¿cuál de los dos toma el color?";
      case "colorear":
        return de(QUIENES, a.quien) && esColor(a.color) ? null : "colorear necesita quién y un color";
      case "sumar":
        return de(QUIENES, a.quien) && de(SUMABLES, a.propiedad) && esNumero(a.cantidad) ? null : "sumar necesita quién, una propiedad y un número";
      case "desaparecer":
        return de(QUIENES, a.quien) ? null : "¿cuál desaparece?";
      case "nacer":
        return esColor(a.color) ? null : "color desconocido";
    }
    return "acción desconocida";
  }
  return "ámbito desconocido";
}

/** Números que aparecen en la ley: el comparador los prueba tal cual (si una ley dice ≥ 500, el 500). */
export function numerosDeLey(ley: LeyDeBloques): number[] {
  const n = new Set<number>();
  const condicion = (c: Condicion) => {
    if (c.tipo === "numero") n.add(c.valor);
  };
  for (const r of ley.reglas) {
    for (const c of r.si) {
      if (c.tipo === "cadaTicks") n.add(c.ticks);
      else if (c.tipo === "pareja") condicion(c.condicion);
      else condicion(c);
    }
    const a = r.haz;
    if ("fuerza" in a) n.add(a.fuerza);
    if ("cantidad" in a) n.add(a.cantidad);
  }
  return [...n].flatMap((v) => [v, -v]);
}

export const LIMITES_BLOQUE = LABORATORIO.rangos;
export { COLORES };
