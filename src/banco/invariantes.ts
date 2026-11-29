// Revisión de una regla sola, sin compararla con nada: que no falle en ningún caso, que sea
// repetible y pura (que no dependa de lo que se ejecutó antes) y que en una simulación larga el
// mundo no se salga de sus límites. Es la fase "Probar" del compilador.

import type { Ejecutor } from "../caja/ejecutor.ts";
import { numerosDeFuente } from "../caja/fuente.ts";
import { crearAzar, semillaDe } from "../util/azar.ts";
import { canonico } from "../util/canonico.ts";
import { COLORES, LABORATORIO, PROPIEDADES_NUMERICAS, type Mundo } from "../mundo/esquema.ts";
import { simular } from "../mundo/simulacion.ts";
import { COMPUTO_PARA_ENCOGER, MAX_CORTES, esCorte, evaluar, type Resultado } from "./comparador.ts";
import { encoger } from "./encoger.ts";
import { generarCasos, generarMundo, type Caso } from "./generador.ts";

export type TipoHallazgo = "falla" | "no_repetible" | "impura" | "simulacion";

export interface Hallazgo {
  tipo: TipoHallazgo;
  mensaje: string;
  caso?: Caso;
}

export interface Revision {
  casos: number;
  fallos: number;
  hallazgos: Hallazgo[];
  /** El mayor coste de cómputo visto en una llamada. */
  costeMaximo: number;
}

export interface OpcionesRevision {
  casos?: number;
  semilla?: number;
  fuente?: string;
  simulaciones?: number;
  ticks?: number;
}

export function revisarRegla(ejecutor: Ejecutor, opciones: OpcionesRevision = {}): Revision {
  const semilla = opciones.semilla ?? 1;
  const valores = opciones.fuente ? numerosDeFuente(opciones.fuente) : [];
  const casos = generarCasos(semilla, opciones.casos ?? 400, valores);
  const hallazgos: Hallazgo[] = [];
  const salidas: string[] = [];
  let fallos = 0;
  let cortes = 0;
  let costeMaximo = 0;
  let primerFallo: Caso | null = null;

  for (const caso of casos) {
    if (cortes >= MAX_CORTES) break;
    const r = evaluar(ejecutor, caso);
    if (esCorte(r)) cortes++;
    costeMaximo = Math.max(costeMaximo, r.coste);
    const texto = huellaDe(r);
    salidas.push(texto);
    if (!r.ok) {
      fallos++;
      primerFallo ??= caso;
    }
    if (huellaDe(evaluar(ejecutor, caso)) !== texto) {
      hallazgos.push({ tipo: "no_repetible", mensaje: "el mismo caso, ejecutado dos veces seguidas, da resultados distintos", caso });
    }
  }
  if (primerFallo !== null) {
    let gastado = 0;
    const falla = (c: Caso) => {
      const r = evaluar(ejecutor, c);
      gastado += r.coste;
      return !r.ok;
    };
    const caso = encoger(primerFallo, falla, { agotado: () => gastado > COMPUTO_PARA_ENCOGER });
    const r = evaluar(ejecutor, caso) as Extract<Resultado, { ok: false }>;
    const cuantos = cortes >= MAX_CORTES ? `al menos ${fallos} casos (se dejó de probar)` : `${fallos} de ${casos.length} casos`;
    hallazgos.unshift({ tipo: "falla", mensaje: `falla en ${cuantos}: ${r.mensaje}`, caso });
  }

  // Pureza: los primeros casos otra vez, en orden inverso, después de todos los demás.
  for (let i = Math.min(salidas.length, 60) - 1; i >= 0; i--) {
    const caso = casos[i] as Caso;
    if (huellaDe(evaluar(ejecutor, caso)) !== salidas[i]) {
      hallazgos.push({ tipo: "impura", mensaje: "el resultado de un caso cambia según lo que se ejecutó antes", caso });
      break;
    }
  }

  // Simulación: la regla sola durante un rato, desde mundos al azar.
  const azar = crearAzar(semillaDe(semilla, 0x5111));
  for (let s = 0; s < (opciones.simulaciones ?? 3); s++) {
    const inicio: Mundo = { ...generarMundo(azar, { cuerpos: 12, valores }), tick: 0 };
    let roto: string | null = null;
    const { incidencias } = simular(inicio, [{ nombre: "regla", ejecutor }], opciones.ticks ?? 150, semillaDe(semilla, s), (m) => {
      roto ??= fueraDeLimites(m);
    });
    const primera = incidencias[0];
    if (primera !== undefined) {
      hallazgos.push({
        tipo: "simulacion",
        mensaje: `en una simulación falla ${incidencias.length} veces; la primera, en el tick ${primera.tick}: ${primera.motivo}`,
      });
      break;
    }
    if (roto !== null) {
      hallazgos.push({ tipo: "simulacion", mensaje: `el mundo se salió de sus límites: ${roto}` });
      break;
    }
  }
  return { casos: casos.length, fallos, hallazgos, costeMaximo };
}

function huellaDe(r: Resultado): string {
  return r.ok ? canonico(r.desenlace) : `!${r.fallo}:${r.mensaje}`;
}

/** Comprueba que todo número es finito y está en su rango (es garantía del motor, no de la regla). */
export function fueraDeLimites(m: Mundo): string | null {
  if (m.cuerpos.length > LABORATORIO.maxCuerpos) return `${m.cuerpos.length} cuerpos`;
  for (const c of m.cuerpos) {
    for (const p of PROPIEDADES_NUMERICAS) {
      const v = c[p];
      const [min, max] = LABORATORIO.rangos[p];
      if (!Number.isFinite(v) || v < min || v > max) return `cuerpo ${c.id} con ${p} = ${v}`;
    }
    if (c.x < c.radio - 1e-9 || c.x > LABORATORIO.ancho - c.radio + 1e-9) return `cuerpo ${c.id} atraviesa una pared`;
    if (c.y < c.radio - 1e-9 || c.y > LABORATORIO.alto - c.radio + 1e-9) return `cuerpo ${c.id} atraviesa una pared`;
    if (!(COLORES as readonly string[]).includes(c.color)) return `cuerpo ${c.id} con color ${c.color}`;
  }
  return null;
}
