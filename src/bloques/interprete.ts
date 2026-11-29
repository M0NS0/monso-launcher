// Intérprete de leyes de bloques. Hace exactamente lo mismo que el código que genera compilar.ts,
// operación por operación y en el mismo orden, y solo usa aritmética exacta: da lo mismo en
// cualquier navegador.

import type { Ejecucion, Ejecutor } from "../caja/ejecutor.ts";
import type { Cuerpo, Evento, Instantanea } from "../mundo/esquema.ts";
import { NACIDO, type AccionChoque, type AccionCuerpo, type Condicion, type CondicionChoque, type CondicionCuerpo, type LeyDeBloques, type Uno } from "./lenguaje.ts";

type EfectoCrudo = Record<string, unknown>;

export function cumple(c: Condicion, cuerpo: Cuerpo): boolean {
  if (c.tipo === "color") return (cuerpo.color === c.color) === c.es;
  const v = cuerpo[c.propiedad];
  switch (c.comparador) {
    case "<":
      return v < c.valor;
    case "<=":
      return v <= c.valor;
    case "=":
      return v === c.valor;
    case ">=":
      return v >= c.valor;
    case ">":
      return v > c.valor;
    case "!=":
      return v !== c.valor;
  }
}

function cumpleCuerpo(c: CondicionCuerpo, cuerpo: Cuerpo, tick: number): boolean {
  return c.tipo === "cadaTicks" ? tick % c.ticks === 0 : cumple(c, cuerpo);
}

function cumpleChoque(c: CondicionChoque, a: Cuerpo, b: Cuerpo, tick: number): boolean {
  if (c.tipo === "cadaTicks") return tick % c.ticks === 0;
  const ca = cumple(c.condicion, a);
  const cb = cumple(c.condicion, b);
  return c.cuantos === "ambos" ? ca && cb : c.cuantos === "alguno" ? ca || cb : !ca && !cb;
}

/** El cuerpo elegido de una pareja (null si empatan). */
export function elegir(quien: Uno, a: Cuerpo, b: Cuerpo): Cuerpo | null {
  const propiedad = quien === "frio" || quien === "caliente" ? "temperatura" : "masa";
  if (a[propiedad] === b[propiedad]) return null;
  const menor = a[propiedad] < b[propiedad] ? a : b;
  const mayor = menor === a ? b : a;
  return quien === "frio" || quien === "ligero" ? menor : mayor;
}

function accionCuerpo(a: AccionCuerpo, c: Cuerpo, todos: readonly Cuerpo[], efectos: EfectoCrudo[]): void {
  switch (a.tipo) {
    case "empujar": {
      const m = a.porCada === undefined ? a.fuerza : a.fuerza * c[a.porCada];
      if (a.direccion === "arriba") efectos.push({ tipo: "acelerar", id: c.id, ax: 0, ay: m });
      else if (a.direccion === "abajo") efectos.push({ tipo: "acelerar", id: c.id, ax: 0, ay: -m });
      else if (a.direccion === "derecha") efectos.push({ tipo: "acelerar", id: c.id, ax: m, ay: 0 });
      else efectos.push({ tipo: "acelerar", id: c.id, ax: -m, ay: 0 });
      return;
    }
    case "colorear":
      efectos.push({ tipo: "fijar", id: c.id, propiedad: "color", valor: a.color });
      return;
    case "sumar":
      efectos.push({ tipo: "fijar", id: c.id, propiedad: a.propiedad, valor: c[a.propiedad] + a.cantidad });
      return;
    case "frenar": {
      const f = 1 - a.porcentaje / 100;
      efectos.push({ tipo: "fijar", id: c.id, propiedad: "vx", valor: c.vx * f });
      efectos.push({ tipo: "fijar", id: c.id, propiedad: "vy", valor: c.vy * f });
      return;
    }
    case "desaparecer":
      efectos.push({ tipo: "eliminar", id: c.id });
      return;
    case "atraer": {
      const s = a.repele ? -1 : 1;
      for (const o of todos) {
        if (o.id === c.id) continue;
        const dx = c.x - o.x;
        const dy = c.y - o.y;
        const d2 = dx * dx + dy * dy;
        if (d2 < 1e-6) continue;
        const d = Math.sqrt(d2);
        const k = (s * a.fuerza * c.masa) / d2;
        efectos.push({ tipo: "acelerar", id: o.id, ax: (k * dx) / d, ay: (k * dy) / d });
      }
      return;
    }
  }
}

function accionChoque(a: AccionChoque, x: Cuerpo, y: Cuerpo, efectos: EfectoCrudo[]): void {
  if (a.tipo === "nacer") {
    efectos.push({ tipo: "crear", cuerpo: { x: (x.x + y.x) / 2, y: (x.y + y.y) / 2, color: a.color, radio: NACIDO.radio, masa: NACIDO.masa } });
    return;
  }
  if (a.tipo === "tomarColor") {
    const elegido = elegir(a.quien, x, y);
    if (elegido === null) return;
    const otro = elegido === x ? y : x;
    efectos.push({ tipo: "fijar", id: elegido.id, propiedad: "color", valor: otro.color });
    return;
  }
  const quienes = a.quien === "ambos" ? [x, y] : [elegir(a.quien, x, y)].filter((c): c is Cuerpo => c !== null);
  for (const c of quienes) {
    if (a.tipo === "colorear") efectos.push({ tipo: "fijar", id: c.id, propiedad: "color", valor: a.color });
    else if (a.tipo === "sumar") efectos.push({ tipo: "fijar", id: c.id, propiedad: a.propiedad, valor: c[a.propiedad] + a.cantidad });
    else efectos.push({ tipo: "eliminar", id: c.id });
  }
}

export function efectosDeLey(ley: LeyDeBloques, foto: Instantanea): EfectoCrudo[] {
  const efectos: EfectoCrudo[] = [];
  const porId = new Map(foto.cuerpos.map((c) => [c.id, c]));
  for (const r of ley.reglas) {
    if (r.ambito === "cuerpo") {
      for (const c of foto.cuerpos) {
        if (r.si.every((k) => cumpleCuerpo(k, c, foto.tick))) accionCuerpo(r.haz, c, foto.cuerpos, efectos);
      }
    } else {
      for (const e of foto.eventos as Evento[]) {
        const x = porId.get(e.a);
        const y = porId.get(e.b);
        if (x === undefined || y === undefined) continue;
        if (r.si.every((k) => cumpleChoque(k, x, y, foto.tick))) accionChoque(r.haz, x, y, efectos);
      }
    }
  }
  return efectos;
}

/** Un Ejecutor (como la caja) que interpreta una ley de bloques. */
export function interpreteDe(ley: LeyDeBloques): Ejecutor {
  return {
    ejecutar(entrada: string): Ejecucion {
      const foto = JSON.parse(entrada) as Instantanea;
      return { ok: true, salida: efectosDeLey(ley, foto), coste: 0 };
    },
    liberar() {},
  };
}
