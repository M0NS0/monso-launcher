// La simulación: en cada tick, cada regla ve la misma instantánea, sus efectos se validan por
// separado (una regla que falla ese tick no cuenta, y no estropea las demás) y el desenlace
// conjunto mueve el mundo un paso.

import { semillaDe } from "../util/azar.ts";
import type { Ejecutor } from "../caja/ejecutor.ts";
import { LABORATORIO, copiarCuerpo, type Instantanea, type Mundo } from "./esquema.ts";
import { calcularDesenlace, validarEfectos, type Efecto } from "./efectos.ts";
import { paso } from "./fisica.ts";

export interface Regla {
  nombre: string;
  ejecutor: Ejecutor;
}

export interface Incidencia {
  tick: number;
  regla: string;
  motivo: string;
}

export function instantanea(mundo: Mundo): Instantanea {
  return {
    tick: mundo.tick,
    ancho: LABORATORIO.ancho,
    alto: LABORATORIO.alto,
    dt: LABORATORIO.dt,
    cuerpos: mundo.cuerpos.map(copiarCuerpo),
    eventos: mundo.choques.map(([a, b]) => ({ tipo: "choque", a, b })),
  };
}

export function avanzar(
  mundo: Mundo,
  reglas: readonly Regla[],
  semilla: number,
): { mundo: Mundo; incidencias: Incidencia[] } {
  const foto = instantanea(mundo);
  const entrada = JSON.stringify(foto);
  const efectos: Efecto[] = [];
  const incidencias: Incidencia[] = [];
  reglas.forEach((regla, i) => {
    const r = regla.ejecutor.ejecutar(entrada, semillaDe(semilla, mundo.tick, i));
    if (!r.ok) {
      incidencias.push({ tick: mundo.tick, regla: regla.nombre, motivo: `${r.fallo}: ${r.mensaje}` });
      return;
    }
    const v = validarEfectos(r.salida, foto);
    if (!v.ok) {
      incidencias.push({ tick: mundo.tick, regla: regla.nombre, motivo: v.motivo });
      return;
    }
    efectos.push(...v.efectos);
  });
  return { mundo: paso(mundo, calcularDesenlace(efectos, foto)), incidencias };
}

export function simular(
  mundo: Mundo,
  reglas: readonly Regla[],
  ticks: number,
  semilla: number,
  alPaso?: (mundo: Mundo) => void,
): { mundo: Mundo; incidencias: Incidencia[] } {
  const incidencias: Incidencia[] = [];
  let actual = mundo;
  for (let t = 0; t < ticks; t++) {
    const r = avanzar(actual, reglas, semilla);
    actual = r.mundo;
    incidencias.push(...r.incidencias);
    alPaso?.(actual);
  }
  return { mundo: actual, incidencias };
}
