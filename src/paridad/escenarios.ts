// Escenarios de la prueba de paridad (hito 1): varias leyes a la vez durante cientos de ticks, con
// choques en cadena, raíces cuadradas, nacimientos, eliminaciones y azar. Cualquier diferencia de
// un solo bit en un motor se amplifica y cambia la huella. Cada entorno (Node, Chromium, QuickJS)
// ejecuta exactamente este código y compara su huella con la de los demás.

import type { Ejecutor } from "../caja/ejecutor.ts";
import { LEYES } from "../banco/catalogo.ts";
import { generarMundo } from "../banco/generador.ts";
import { crearAzar } from "../util/azar.ts";
import { canonico, huella } from "../util/canonico.ts";
import { COLORES, type Mundo } from "../mundo/esquema.ts";
import { avanzar, type Regla } from "../mundo/simulacion.ts";

const ley = (id: string): string => {
  const l = LEYES.find((x) => x.id === id);
  if (!l) throw new Error(`No hay ninguna ley ${id}`);
  return l.referencia;
};

/** Los cuerpos verdes tiemblan: aceleraciones al azar (prueba el azar con semilla). */
const TEMBLOR = `(m) => m.cuerpos
  .filter((c) => c.color === "verde")
  .map((c) => ({ tipo: "acelerar", id: c.id, ax: (Math.random() - 0.5) * 80, ay: (Math.random() - 0.5) * 80 }))`;

/** Un remolino con funciones trigonométricas (prueba la matemática de la caja, que es la de QuickJS). */
const REMOLINO = `function (m) {
  return m.cuerpos.map((c) => {
    const angulo = Math.atan2(c.y - 50, c.x - 50) + Math.PI / 2;
    const fuerza = 3 * Math.exp(-Math.hypot(c.x - 50, c.y - 50) / 40) * (1 + Math.sin(m.tick / 7));
    return { tipo: "acelerar", id: c.id, ax: fuerza * Math.cos(angulo), ay: fuerza * Math.sin(angulo) ** 3 };
  });
}`;

export interface Escenario {
  nombre: string;
  reglas: string[];
  semilla: number;
  cuerpos: number;
  ticks: number;
}

export const ESCENARIOS: Escenario[] = [
  { nombre: "gravedad y cargas", reglas: [ley("gravedad-por-color"), ley("cargas")], semilla: 11, cuerpos: 24, ticks: 400 },
  {
    nombre: "calor y color",
    reglas: [ley("flotacion-por-calor"), ley("color-por-choque"), ley("rojo-al-calentarse"), ley("enfriamiento-amarillo")],
    semilla: 12,
    cuerpos: 20,
    ticks: 300,
  },
  {
    nombre: "nacimientos",
    reglas: [ley("nacimientos"), ley("alternancia-de-color"), ley("gravedad-por-color")],
    semilla: 13,
    cuerpos: 16,
    ticks: 300,
  },
  { nombre: "pesados y rozamiento", reglas: [ley("atraccion-de-los-pesados"), ley("rozamiento-de-los-neutros")], semilla: 14, cuerpos: 20, ticks: 300 },
  { nombre: "azar", reglas: [TEMBLOR, ley("cargas")], semilla: 15, cuerpos: 16, ticks: 300 },
  { nombre: "remolino", reglas: [REMOLINO, ley("nacimientos")], semilla: 16, cuerpos: 16, ticks: 300 },
];

export interface ResultadoEscenario {
  nombre: string;
  huella: string;
  cuerposAlFinal: number;
  incidencias: number;
}

export function ejecutarEscenarios(crear: (fuente: string) => Ejecutor): ResultadoEscenario[] {
  return ESCENARIOS.map((e) => {
    const reglas: Regla[] = e.reglas.map((fuente, i) => ({ nombre: `regla ${i + 1}`, ejecutor: crear(fuente) }));
    // Los colores, repartidos: así todas las leyes tienen con quién actuar.
    const inicial = generarMundo(crearAzar(e.semilla), { cuerpos: e.cuerpos });
    let mundo: Mundo = { ...inicial, tick: 0, cuerpos: inicial.cuerpos.map((c, i) => ({ ...c, color: COLORES[i % COLORES.length] as (typeof COLORES)[number] })) };
    let h = huella(canonico(mundo));
    let incidencias = 0;
    for (let t = 0; t < e.ticks; t++) {
      const r = avanzar(mundo, reglas, e.semilla);
      mundo = r.mundo;
      incidencias += r.incidencias.length;
      h = huella(h + canonico(mundo));
    }
    for (const r of reglas) r.ejecutor.liberar();
    return { nombre: e.nombre, huella: h, cuerposAlFinal: mundo.cuerpos.length, incidencias };
  });
}
