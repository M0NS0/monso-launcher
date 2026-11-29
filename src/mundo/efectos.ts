// Efectos: lo único que una regla puede pedirle al mundo. La lógica de la regla es libre, pero lo
// que devuelve se valida aquí contra una lista cerrada. El desenlace (lo que de verdad va a pasar
// este tick) se calcula una sola vez y lo usan tanto la simulación como el comparador, así que
// comparar dos reglas es comparar exactamente lo que harían en el mundo.

import {
  COLORES,
  LABORATORIO,
  PROPIEDADES,
  acotar,
  acotarAceleracion,
  completarDatos,
  copiarCuerpo,
  esColor,
  type Color,
  type Cuerpo,
  type DatosCuerpo,
  type Instantanea,
  type Propiedad,
} from "./esquema.ts";

export type Efecto =
  | { tipo: "acelerar"; id: number; ax: number; ay: number }
  | { tipo: "fijar"; id: number; propiedad: Propiedad; valor: number | Color }
  | { tipo: "eliminar"; id: number }
  | { tipo: "crear"; cuerpo: DatosCuerpo };

export type Validacion = { ok: true; efectos: Efecto[] } | { ok: false; motivo: string };

const CAMPOS: Record<Efecto["tipo"], readonly string[]> = {
  acelerar: ["tipo", "id", "ax", "ay"],
  fijar: ["tipo", "id", "propiedad", "valor"],
  eliminar: ["tipo", "id"],
  crear: ["tipo", "cuerpo"],
};

const CAMPOS_CUERPO = ["x", "y", "vx", "vy", "masa", "radio", "color", "carga", "temperatura"];

export function validarEfectos(salida: unknown, foto: Instantanea): Validacion {
  if (!Array.isArray(salida)) {
    return { ok: false, motivo: `La regla debe devolver una lista de efectos (devolvió ${describirValor(salida)})` };
  }
  if (salida.length > LABORATORIO.maxEfectos) {
    return { ok: false, motivo: `La regla devolvió ${salida.length} efectos; el máximo es ${LABORATORIO.maxEfectos}` };
  }
  const ids = new Set(foto.cuerpos.map((c) => c.id));
  const efectos: Efecto[] = [];
  for (let i = 0; i < salida.length; i++) {
    const r = validarEfecto(salida[i], ids);
    if (typeof r === "string") return { ok: false, motivo: `Efecto ${i + 1}: ${r}` };
    efectos.push(r);
  }
  return { ok: true, efectos };
}

function validarEfecto(e: unknown, ids: Set<number>): Efecto | string {
  if (!esObjeto(e)) return `debe ser un objeto como { tipo: "acelerar", id, ax, ay }, y es ${describirValor(e)}`;
  const tipo = e.tipo;
  if (typeof tipo !== "string" || !(tipo in CAMPOS)) {
    return `tipo desconocido ${describirValor(tipo)}; los tipos son "acelerar", "fijar", "eliminar" y "crear"`;
  }
  const t = tipo as Efecto["tipo"];
  const sobra = Object.keys(e).find((k) => !CAMPOS[t].includes(k));
  if (sobra !== undefined) {
    return `"${t}" no tiene el campo "${sobra}" (sus campos son ${CAMPOS[t].slice(1).join(", ")})`;
  }
  if (t === "crear") return validarCrear(e.cuerpo);

  const id = e.id;
  if (typeof id !== "number" || !ids.has(id)) return `no hay ningún cuerpo con id ${describirValor(id)}`;

  switch (t) {
    case "acelerar": {
      const ax = e.ax === undefined ? 0 : e.ax;
      const ay = e.ay === undefined ? 0 : e.ay;
      if (!esFinito(ax)) return `"acelerar" con ax = ${describirValor(ax)}${pista(ax)}`;
      if (!esFinito(ay)) return `"acelerar" con ay = ${describirValor(ay)}${pista(ay)}`;
      return { tipo: "acelerar", id, ax, ay };
    }
    case "fijar": {
      const propiedad = e.propiedad;
      if (typeof propiedad !== "string" || !(PROPIEDADES as readonly string[]).includes(propiedad)) {
        return `no se puede fijar la propiedad ${describirValor(propiedad)}; se pueden fijar ${PROPIEDADES.join(", ")}`;
      }
      const valor = e.valor;
      if (propiedad === "color") {
        if (!esColor(valor)) return `el color ${describirValor(valor)} no existe; los colores son ${COLORES.join(", ")}`;
        return { tipo: "fijar", id, propiedad, valor };
      }
      if (!esFinito(valor)) return `"fijar" ${propiedad} = ${describirValor(valor)}${pista(valor)}`;
      return { tipo: "fijar", id, propiedad: propiedad as Propiedad, valor };
    }
    case "eliminar":
      return { tipo: "eliminar", id };
  }
}

function validarCrear(cuerpo: unknown): Efecto | string {
  if (!esObjeto(cuerpo)) return `"crear" necesita cuerpo: { x, y, ... }, y recibió ${describirValor(cuerpo)}`;
  if ("id" in cuerpo) return `"crear" no lleva id: el id lo pone el mundo`;
  const sobra = Object.keys(cuerpo).find((k) => !CAMPOS_CUERPO.includes(k));
  if (sobra !== undefined) return `un cuerpo no tiene la propiedad "${sobra}"`;
  for (const k of CAMPOS_CUERPO) {
    const v = cuerpo[k];
    if (v === undefined) {
      if (k === "x" || k === "y") return `"crear" necesita ${k}`;
      continue;
    }
    if (k === "color") {
      if (!esColor(v)) return `el color ${describirValor(v)} no existe; los colores son ${COLORES.join(", ")}`;
    } else if (!esFinito(v)) {
      return `"crear" con ${k} = ${describirValor(v)}${pista(v)}`;
    }
  }
  return { tipo: "crear", cuerpo: completarDatos(cuerpo as Partial<DatosCuerpo> & { x: number; y: number }) };
}

export interface DesenlaceCuerpo {
  id: number;
  eliminado: boolean;
  /** Aceleración total de este tick, ya limitada. */
  ax: number;
  ay: number;
  /** Valores tras los efectos "fijar", ya dentro de su rango. */
  cuerpo: Cuerpo;
}

export interface Desenlace {
  /** Uno por cuerpo de la instantánea, en el mismo orden. */
  cuerpos: DesenlaceCuerpo[];
  /** Cuerpos nuevos, en orden y ya recortados al máximo de cuerpos. */
  creados: DatosCuerpo[];
}

export function calcularDesenlace(efectos: readonly Efecto[], foto: Instantanea): Desenlace {
  const porId = new Map<number, DesenlaceCuerpo>();
  for (const c of foto.cuerpos) {
    porId.set(c.id, { id: c.id, eliminado: false, ax: 0, ay: 0, cuerpo: copiarCuerpo(c) });
  }
  const creados: DatosCuerpo[] = [];
  for (const e of efectos) {
    if (e.tipo === "crear") {
      creados.push(e.cuerpo);
      continue;
    }
    const d = porId.get(e.id) as DesenlaceCuerpo;
    if (e.tipo === "acelerar") {
      d.ax += e.ax;
      d.ay += e.ay;
    } else if (e.tipo === "fijar") {
      if (e.propiedad === "color") d.cuerpo.color = e.valor as Color;
      else d.cuerpo[e.propiedad] = acotar(e.propiedad, e.valor as number);
    } else {
      d.eliminado = true;
    }
  }
  let vivos = 0;
  const original = new Map(foto.cuerpos.map((c) => [c.id, c]));
  for (const d of porId.values()) {
    if (d.eliminado) {
      // Lo que se le hiciera a un cuerpo eliminado no se ve: se deja como estaba.
      d.ax = 0;
      d.ay = 0;
      d.cuerpo = copiarCuerpo(original.get(d.id) as Cuerpo);
    } else {
      vivos++;
      d.ax = acotarAceleracion(d.ax);
      d.ay = acotarAceleracion(d.ay);
    }
  }
  const cupo = Math.max(0, LABORATORIO.maxCuerpos - vivos);
  return { cuerpos: [...porId.values()], creados: creados.slice(0, cupo) };
}

// --------------------------------------------------------------------------- utilidades

function esObjeto(v: unknown): v is Record<string, unknown> {
  return typeof v === "object" && v !== null && !Array.isArray(v);
}

function esFinito(v: unknown): v is number {
  return typeof v === "number" && Number.isFinite(v);
}

/** La caja marca así lo que JSON no puede llevar (NaN, Infinity, undefined, funciones...). */
const MARCA = /^⟪(.*)⟫$/;

export function describirValor(v: unknown): string {
  if (typeof v === "string") {
    const m = MARCA.exec(v);
    return m ? (m[1] as string) : JSON.stringify(v);
  }
  if (v === null) return "null";
  if (Array.isArray(v)) return "una lista";
  if (typeof v === "object") return "un objeto";
  return String(v);
}

function pista(v: unknown): string {
  const d = describirValor(v);
  if (d === "NaN" || d === "Infinity" || d === "-Infinity") return " (¿una división entre cero?)";
  if (d === "undefined") return " (¿una propiedad que no existe?)";
  return " (debe ser un número finito)";
}
