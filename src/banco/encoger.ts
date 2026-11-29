// Encoger un caso que falla hasta el más pequeño que sigue fallando: menos cuerpos, números más
// redondos, tick 0. Es lo que hace legible un contraejemplo ("con un solo cuerpo rojo en reposo,
// tu regla lo hace subir y la real, bajar").

import { COLORES, LABORATORIO, PROPIEDADES_NUMERICAS, type Cuerpo, type PropiedadNumerica } from "../mundo/esquema.ts";
import { conChoques, type Caso } from "./generador.ts";

export interface OpcionesEncoger {
  maxIntentos?: number;
  /** Se deja de encoger cuando devuelve verdadero (por ejemplo, al gastar cierto cómputo). */
  agotado?: () => boolean;
}

export function encoger(caso: Caso, falla: (c: Caso) => boolean, opciones: OpcionesEncoger = {}): Caso {
  const maxIntentos = opciones.maxIntentos ?? 2000;
  const agotado = opciones.agotado ?? (() => false);
  let actual = caso;
  let intentos = 0;
  const probar = (c: Caso): boolean => {
    if (intentos >= maxIntentos || agotado()) return false;
    intentos++;
    if (!falla(c)) return false;
    actual = c;
    return true;
  };
  const conCuerpos = (c: Caso, cuerpos: Cuerpo[]): Caso => ({ ...c, mundo: conChoques({ ...c.mundo, cuerpos }) });

  let mejoro = true;
  while (mejoro && intentos < maxIntentos && !agotado()) {
    mejoro = false;
    // 1. Quitar cuerpos: primero a trozos grandes (la mitad, la cuarta parte...) y luego de uno en uno.
    for (let trozo = Math.floor(actual.mundo.cuerpos.length / 2); trozo >= 1; trozo = Math.floor(trozo / 2)) {
      for (let desde = actual.mundo.cuerpos.length - trozo; desde >= 0; desde -= trozo) {
        const cuerpos = actual.mundo.cuerpos.filter((_, j) => j < desde || j >= desde + trozo);
        if (probar(conCuerpos(actual, cuerpos))) mejoro = true;
      }
    }
    // 2. Tick más sencillo (solo los preferidos que van antes que el actual, para no oscilar).
    const preferidos = [0, 1, 10];
    const i = preferidos.indexOf(actual.mundo.tick);
    const ticks = i >= 0 ? preferidos.slice(0, i) : [...preferidos, Math.round(actual.mundo.tick / 10) * 10];
    for (const t of ticks) {
      if (t !== actual.mundo.tick && probar({ ...actual, mundo: { ...actual.mundo, tick: t } })) {
        mejoro = true;
        break;
      }
    }
    // 3. Valores más sencillos, cuerpo a cuerpo.
    for (let i = 0; i < actual.mundo.cuerpos.length; i++) {
      for (const p of PROPIEDADES_NUMERICAS) {
        const v = (actual.mundo.cuerpos[i] as Cuerpo)[p];
        for (const candidato of sencillos(p, v)) {
          const cuerpos = actual.mundo.cuerpos.map((c, j) => (j === i ? { ...c, [p]: candidato } : c));
          if (probar(conCuerpos(actual, cuerpos))) {
            mejoro = true;
            break;
          }
        }
      }
      const color = (actual.mundo.cuerpos[i] as Cuerpo).color;
      for (const candidato of COLORES) {
        if (candidato === color) break;
        const cuerpos = actual.mundo.cuerpos.map((c, j) => (j === i ? { ...c, color: candidato } : c));
        if (probar(conCuerpos(actual, cuerpos))) {
          mejoro = true;
          break;
        }
      }
    }
    // 4. La semilla del azar de la regla.
    if (actual.semilla !== 0 && probar({ ...actual, semilla: 0 })) mejoro = true;
  }
  // 5. Ids 1, 2, 3...
  const cuerpos = actual.mundo.cuerpos.map((c, i) => ({ ...c, id: i + 1 }));
  probar({ ...actual, mundo: conChoques({ ...actual.mundo, cuerpos, siguienteId: cuerpos.length + 1 }) });
  return actual;
}

/** Valores más sencillos que v, del más preferido al menos. Si v ya es uno de los preferidos, solo
 *  se prueban los que van antes que él (así no se salta de 50 a 0 y vuelta). En las posiciones no
 *  se prueba el 0, que deja el cuerpo pegado a la pared y casi no se ve. */
function sencillos(p: PropiedadNumerica, v: number): number[] {
  const [min, max] = LABORATORIO.rangos[p];
  const posicion = p === "x" || p === "y";
  const preferidos = posicion ? [50, 25, 75] : [(LABORATORIO.porDefecto as Partial<Record<PropiedadNumerica, number>>)[p] ?? 0, 0, 1];
  const i = preferidos.indexOf(v);
  const candidatos = i >= 0 ? preferidos.slice(0, i) : [...preferidos, Math.round(v), Math.round(v * 10) / 10];
  const vistos = new Set<number>();
  return candidatos.filter((c) => {
    if (c === v || c < min || c > max || vistos.has(c)) return false;
    vistos.add(c);
    return true;
  });
}
