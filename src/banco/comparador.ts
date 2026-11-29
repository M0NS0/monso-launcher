// El comparador ejecuta dos reglas sobre los mismos casos y dice en qué porcentaje coinciden, con el
// contraejemplo más pequeño que encuentre. No interviene ningún modelo: es el veredicto de La ley
// oculta y el juez del banco de frases. Dos reglas coinciden en un caso si su desenlace (lo que de
// verdad pasaría en el mundo) es el mismo, salvo ruido de redondeo.

import type { Ejecutor } from "../caja/ejecutor.ts";
import { numerosDeFuente } from "../caja/fuente.ts";
import { PROPIEDADES, type DatosCuerpo } from "../mundo/esquema.ts";
import { calcularDesenlace, validarEfectos, type Desenlace } from "../mundo/efectos.ts";
import { instantanea } from "../mundo/simulacion.ts";
import { generarCasos, type Caso } from "./generador.ts";
import { encoger } from "./encoger.ts";
import { describirNumero } from "./describir.ts";

export type Resultado =
  | { ok: true; desenlace: Desenlace; coste: number }
  | { ok: false; fallo: string; mensaje: string; coste: number };

/** Ejecuta una regla en un caso y valida lo que devuelve. */
export function evaluar(ejecutor: Ejecutor, caso: Caso): Resultado {
  const foto = instantanea(caso.mundo);
  const r = ejecutor.ejecutar(JSON.stringify(foto), caso.semilla);
  if (!r.ok) return { ok: false, fallo: r.fallo, mensaje: r.mensaje, coste: r.coste };
  const v = validarEfectos(r.salida, foto);
  if (!v.ok) return { ok: false, fallo: "efecto", mensaje: v.motivo, coste: r.coste };
  return { ok: true, desenlace: calcularDesenlace(v.efectos, foto), coste: r.coste };
}

/** Igualdad con margen para el redondeo: 1e-6 absoluto más 1e-9 relativo. */
export function casiIgual(x: number, y: number): boolean {
  return x === y || Math.abs(x - y) <= 1e-6 + 1e-9 * Math.max(Math.abs(x), Math.abs(y));
}

/** null si coinciden; si no, la primera diferencia contada en castellano. */
export function diferencia(a: Resultado, b: Resultado, nombres: readonly [string, string] = ["A", "B"]): string | null {
  const [na, nb] = nombres;
  if (!a.ok && !b.ok) return null;
  if (!a.ok) return `${na} falla (${a.mensaje}) y ${nb} no`;
  if (!b.ok) return `${nb} falla (${b.mensaje}) y ${na} no`;
  const da = a.desenlace;
  const db = b.desenlace;
  for (let i = 0; i < da.cuerpos.length; i++) {
    const x = da.cuerpos[i];
    const y = db.cuerpos[i];
    if (x === undefined || y === undefined) break;
    const id = x.id;
    if (x.eliminado !== y.eliminado) {
      return x.eliminado ? `${na} elimina el cuerpo ${id} y ${nb} no` : `${nb} elimina el cuerpo ${id} y ${na} no`;
    }
    if (x.eliminado) continue;
    if (!casiIgual(x.ax, y.ax) || !casiIgual(x.ay, y.ay)) {
      return `cuerpo ${id}: aceleración (${describirNumero(x.ax)}, ${describirNumero(x.ay)}) con ${na} y (${describirNumero(y.ax)}, ${describirNumero(y.ay)}) con ${nb}`;
    }
    for (const p of PROPIEDADES) {
      const vx = x.cuerpo[p];
      const vy = y.cuerpo[p];
      const iguales = typeof vx === "number" && typeof vy === "number" ? casiIgual(vx, vy) : vx === vy;
      if (!iguales) {
        const ver = (v: unknown) => (typeof v === "number" ? describirNumero(v) : String(v));
        return `cuerpo ${id}: ${p} pasa a ${ver(vx)} con ${na} y a ${ver(vy)} con ${nb}`;
      }
    }
  }
  const ca = ordenarCreados(da.creados);
  const cb = ordenarCreados(db.creados);
  if (ca.length !== cb.length) {
    return `${na} crea ${contar(ca.length)} y ${nb} ${ca.length === 0 || cb.length === 0 ? contar(cb.length) : cb.length}`;
  }
  for (let i = 0; i < ca.length; i++) {
    const x = ca[i] as DatosCuerpo;
    const y = cb[i] as DatosCuerpo;
    for (const p of PROPIEDADES) {
      const vx = x[p];
      const vy = y[p];
      const iguales = typeof vx === "number" && typeof vy === "number" ? casiIgual(vx, vy) : vx === vy;
      if (!iguales) {
        const ver = (v: unknown) => (typeof v === "number" ? describirNumero(v) : String(v));
        return `el cuerpo nuevo tiene ${p} = ${ver(vx)} con ${na} y ${ver(vy)} con ${nb}`;
      }
    }
  }
  return null;
}

function contar(n: number): string {
  return n === 0 ? "ninguno" : n === 1 ? "1 cuerpo" : `${n} cuerpos`;
}

function ordenarCreados(creados: readonly DatosCuerpo[]): DatosCuerpo[] {
  const clave = (c: DatosCuerpo) => [c.x, c.y, c.vx, c.vy, c.masa, c.radio, c.carga, c.temperatura];
  return [...creados].sort((a, b) => {
    const ka = clave(a);
    const kb = clave(b);
    for (let i = 0; i < ka.length; i++) {
      const d = (ka[i] as number) - (kb[i] as number);
      if (Math.abs(d) > 1e-6) return d;
    }
    return a.color < b.color ? -1 : a.color > b.color ? 1 : 0;
  });
}

export interface Contraejemplo {
  caso: Caso;
  a: Resultado;
  b: Resultado;
  diferencia: string;
}

export interface Comparacion {
  /** Casos evaluados (menos que los generados si la comparación se cortó). */
  casos: number;
  coincidencias: number;
  /** De 0 a 1. */
  acuerdo: number;
  fallosA: number;
  fallosB: number;
  /** Se cortó porque una regla se pasó del tope de cómputo o de memoria en demasiados casos. */
  cortada: boolean;
  contraejemplo: Contraejemplo | null;
}

/** Cortes (cómputo o memoria) a partir de los cuales no merece la pena seguir probando una regla. */
export const MAX_CORTES = 10;
/** Cómputo que se puede gastar encogiendo un contraejemplo (unas 50 llamadas que agotan el tope). */
export const COMPUTO_PARA_ENCOGER = 5000;

export function esCorte(r: Resultado): boolean {
  return !r.ok && (r.fallo === "presupuesto" || r.fallo === "memoria");
}

export interface OpcionesComparacion {
  /** Casos aleatorios, además de los de borde. */
  casos?: number;
  semilla?: number;
  /** Fuentes de las reglas, para sacar de ellas valores interesantes. */
  fuentes?: readonly string[];
  nombres?: readonly [string, string];
  /** Si el primer contraejemplo se reduce al más pequeño posible (por defecto sí). */
  encoger?: boolean;
}

export function comparar(a: Ejecutor, b: Ejecutor, opciones: OpcionesComparacion = {}): Comparacion {
  const nombres = opciones.nombres ?? ["A", "B"];
  const valores = (opciones.fuentes ?? []).flatMap(numerosDeFuente);
  const casos = generarCasos(opciones.semilla ?? 1, opciones.casos ?? 400, valores);
  let evaluados = 0;
  let coincidencias = 0;
  let fallosA = 0;
  let fallosB = 0;
  let cortesA = 0;
  let cortesB = 0;
  let primero: Caso | null = null;
  for (const caso of casos) {
    if (cortesA >= MAX_CORTES || cortesB >= MAX_CORTES) break;
    const ra = evaluar(a, caso);
    const rb = evaluar(b, caso);
    evaluados++;
    if (!ra.ok) fallosA++;
    if (!rb.ok) fallosB++;
    if (esCorte(ra)) cortesA++;
    if (esCorte(rb)) cortesB++;
    if (diferencia(ra, rb, nombres) === null) coincidencias++;
    else primero ??= caso;
  }
  let contraejemplo: Contraejemplo | null = null;
  if (primero !== null) {
    let gastado = 0;
    const difieren = (c: Caso) => {
      const ra = evaluar(a, c);
      const rb = evaluar(b, c);
      gastado += ra.coste + rb.coste;
      return diferencia(ra, rb, nombres) !== null;
    };
    const caso =
      opciones.encoger === false ? primero : encoger(primero, difieren, { agotado: () => gastado > COMPUTO_PARA_ENCOGER });
    const ra = evaluar(a, caso);
    const rb = evaluar(b, caso);
    contraejemplo = { caso, a: ra, b: rb, diferencia: diferencia(ra, rb, nombres) as string };
  }
  return {
    casos: evaluados,
    coincidencias,
    acuerdo: evaluados === 0 ? 1 : coincidencias / evaluados,
    fallosA,
    fallosB,
    cortada: evaluados < casos.length,
    contraejemplo,
  };
}
