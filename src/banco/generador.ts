// Generador de mundos de prueba. No sabe nada de las reglas que va a probar: los casos raros salen
// de sesgos genéricos (bordes de cada rango, números redondos, empates entre cuerpos, cuerpos
// que se tocan) y de los números que aparezcan en la fuente de las reglas (valores interesantes).
// Solo usa aritmética exacta (ver mundo/fisica.ts), así que genera lo mismo en cualquier motor.

import { crearAzar, semillaDe, type Azar } from "../util/azar.ts";
import {
  COLORES,
  LABORATORIO,
  nuevoCuerpo,
  type Color,
  type Cuerpo,
  type Mundo,
  type PropiedadNumerica,
} from "../mundo/esquema.ts";
import { solapes } from "../mundo/fisica.ts";

export interface Caso {
  mundo: Mundo;
  semilla: number;
}

export interface OpcionesGenerador {
  /** Número fijo de cuerpos; si no, se elige al azar (pocos, casi siempre). */
  cuerpos?: number;
  /** Números que conviene probar tal cual (por ejemplo, los que salen en la fuente de una regla). */
  valores?: readonly number[];
}

const VALORES_BASE = [0, 1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, -1, -2, -5, 0.5];
const CUANTOS = [0, 1, 1, 2, 2, 2, 3, 3, 4, 5, 6, 8, 12];

export function generarMundo(azar: Azar, opciones: OpcionesGenerador = {}): Mundo {
  const n = opciones.cuerpos ?? azar.elegir(CUANTOS);
  const valores = [...VALORES_BASE, ...(opciones.valores ?? [])];
  const unSoloColor: Color | null = azar.si(0.2) ? azar.elegir(COLORES) : null;
  const cuerpos: Cuerpo[] = [];
  let id = azar.entero(1, 3);
  for (let i = 0; i < n; i++) {
    const radio = numero(azar, "radio", valores);
    let x = azar.real(radio, LABORATORIO.ancho - radio);
    let y = azar.real(radio, LABORATORIO.alto - radio);
    if (cuerpos.length > 0 && azar.si(0.35)) {
      // Pegado a otro, para que haya choques.
      const otro = azar.elegir(cuerpos);
      const alcance = (otro.radio + radio) * 0.7;
      x = dentro(otro.x + azar.real(-alcance, alcance), radio, LABORATORIO.ancho - radio);
      y = dentro(otro.y + azar.real(-alcance, alcance), radio, LABORATORIO.alto - radio);
    }
    const c = nuevoCuerpo(id, {
      x,
      y,
      vx: velocidad(azar, valores),
      vy: velocidad(azar, valores),
      masa: numero(azar, "masa", valores),
      radio,
      color: unSoloColor ?? azar.elegir(COLORES),
      carga: numero(azar, "carga", valores),
      temperatura: numero(azar, "temperatura", valores),
    });
    if (cuerpos.length > 0 && azar.si(0.2)) {
      // Empate con otro cuerpo en una propiedad.
      const otro = azar.elegir(cuerpos);
      const propiedad = azar.elegir(["masa", "carga", "temperatura", "color"] as const);
      if (propiedad === "color") c.color = otro.color;
      else c[propiedad] = otro[propiedad];
    }
    cuerpos.push(c);
    id += azar.si(0.7) ? 1 : azar.entero(2, 5);
  }
  const enteros = valores.filter((v) => Number.isInteger(v) && v >= 0);
  const tick = azar.si(0.4) ? azar.entero(0, 20) : azar.si(0.5) ? azar.elegir(enteros) : azar.entero(0, 10000);
  return conChoques({ tick, siguienteId: id, cuerpos, choques: [] });
}

/** Los choques de un mundo de prueba son los cuerpos que se solapan. */
export function conChoques(mundo: Mundo): Mundo {
  return { ...mundo, choques: solapes(mundo.cuerpos) };
}

function numero(azar: Azar, propiedad: PropiedadNumerica, valores: readonly number[]): number {
  const [min, max] = LABORATORIO.rangos[propiedad];
  const r = azar.numero();
  if (r < 0.12) return azar.si(0.5) ? min : max;
  if (r < 0.32) {
    const dentroDelRango = valores.filter((v) => v >= min && v <= max);
    if (dentroDelRango.length > 0) return azar.elegir(dentroDelRango);
  }
  if (r < 0.47) return azar.entero(Math.ceil(min), Math.floor(max));
  if (propiedad === "masa") {
    // Repartida por décadas (0,1-1, 1-10, 10-100), sin logaritmos.
    const decada = azar.elegir([0.1, 1, 10]);
    return dentro(azar.real(decada, decada * 10), min, max);
  }
  return azar.real(min, max);
}

function velocidad(azar: Azar, valores: readonly number[]): number {
  const [min, max] = LABORATORIO.rangos.vx;
  const r = azar.numero();
  if (r < 0.25) return 0;
  if (r < 0.3) return azar.si(0.5) ? min : max;
  if (r < 0.45) {
    const dentroDelRango = valores.filter((v) => v >= min && v <= max);
    if (dentroDelRango.length > 0) return azar.elegir(dentroDelRango);
  }
  return azar.real(-20, 20);
}

function dentro(v: number, min: number, max: number): number {
  return v < min ? min : v > max ? max : v;
}

/** Mundos de borde que se prueban siempre, sin azar. */
export function mundosDeBorde(): Mundo[] {
  const L = LABORATORIO;
  const d = L.porDefecto;
  const base = { vx: 0, vy: 0, masa: d.masa, radio: d.radio, carga: d.carga, temperatura: d.temperatura };
  const mundos: Mundo[] = [];
  mundos.push({ tick: 0, siguienteId: 1, cuerpos: [], choques: [] });
  for (const color of COLORES) {
    mundos.push({ tick: 0, siguienteId: 2, cuerpos: [nuevoCuerpo(1, { ...base, x: 50, y: 50, color })], choques: [] });
  }
  // Dos cuerpos que se tocan, iguales en todo menos en el color.
  mundos.push(
    conChoques({
      tick: 1,
      siguienteId: 3,
      cuerpos: [
        nuevoCuerpo(1, { ...base, x: 50, y: 50, color: "rojo" }),
        nuevoCuerpo(2, { ...base, x: 51, y: 50, color: "azul" }),
      ],
      choques: [],
    }),
  );
  const extremo = (lado: 0 | 1): Cuerpo =>
    nuevoCuerpo(1, {
      x: 50,
      y: 50,
      vx: L.rangos.vx[lado],
      vy: L.rangos.vy[lado],
      masa: L.rangos.masa[lado],
      radio: L.rangos.radio[lado],
      color: lado === 0 ? "rojo" : "amarillo",
      carga: L.rangos.carga[lado],
      temperatura: L.rangos.temperatura[lado],
    });
  mundos.push({ tick: 0, siguienteId: 2, cuerpos: [extremo(0)], choques: [] });
  mundos.push({ tick: 0, siguienteId: 2, cuerpos: [extremo(1)], choques: [] });
  // El mundo lleno.
  const azar = crearAzar(7);
  mundos.push(generarMundo(azar, { cuerpos: L.maxCuerpos }));
  return mundos;
}

/** Los casos de una prueba: primero los de borde y después los aleatorios. */
export function generarCasos(semilla: number, aleatorios: number, valores: readonly number[] = []): Caso[] {
  const casos: Caso[] = mundosDeBorde().map((mundo, i) => ({ mundo, semilla: semillaDe(semilla, 0xb0, i) }));
  const azar = crearAzar(semilla);
  for (let i = 0; i < aleatorios; i++) {
    casos.push({ mundo: generarMundo(azar, { valores }), semilla: semillaDe(semilla, i) });
  }
  return casos;
}
