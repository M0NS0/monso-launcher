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
    // 2. Tick más sencillo.
    for (const t of [0, 1, 10, Math.round(actual.mundo.tick / 10) * 10]) {
      if (t !== actual.mundo.tick && probar({ ...actual, mundo: { ...actual.mundo, tick: t } })) mejoro = true;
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

function sencillos(p: PropiedadNumerica, v: number): number[] {
  const [min, max] = LABORATORIO.rangos[p];
  const por: Partial<Record<PropiedadNumerica, number>> = { ...LABORATORIO.porDefecto, x: 50, y: 50 };
  const candidatos = [por[p], 0, Math.round(v), Math.round(v * 10) / 10];
  const vistos = new Set<number>();
  return candidatos.filter((c): c is number => {
    if (c === undefined || c === v || c < min || c > max || vistos.has(c)) return false;
    vistos.add(c);
    return true;
  });
}
