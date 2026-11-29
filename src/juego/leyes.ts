// Las leyes ocultas de La ley oculta, escritas con bloques. Cada día toca una, en orden.
// Van de más fácil a más difícil dentro de cada vuelta, y todas se pueden expresar con los mismos
// bloques que tiene el jugador: siempre hay forma de acertar al 100 %.

import type { LeyDeBloques } from "../bloques/lenguaje.ts";

export interface LeyOculta {
  /** Pista que se ve antes de empezar. */
  pista: string;
  ley: LeyDeBloques;
}

export const LEYES_OCULTAS: LeyOculta[] = [
  {
    pista: "Algo tira de los cuerpos, pero no de todos hacia el mismo lado.",
    ley: {
      reglas: [
        { ambito: "cuerpo", si: [{ tipo: "color", es: true, color: "rojo" }], haz: { tipo: "empujar", direccion: "arriba", fuerza: 9.8 } },
        { ambito: "cuerpo", si: [{ tipo: "color", es: false, color: "rojo" }], haz: { tipo: "empujar", direccion: "abajo", fuerza: 9.8 } },
      ],
    },
  },
  {
    pista: "Lo que pasa depende de lo caliente que esté cada cuerpo.",
    ley: {
      reglas: [
        { ambito: "cuerpo", si: [{ tipo: "numero", propiedad: "temperatura", comparador: ">=", valor: 500 }], haz: { tipo: "colorear", color: "rojo" } },
      ],
    },
  },
  {
    pista: "Los choques cambian algo más que la velocidad.",
    ley: {
      reglas: [{ ambito: "choque", si: [], haz: { tipo: "tomarColor", quien: "frio" } }],
    },
  },
  {
    pista: "Hay cuerpos que se cansan antes que otros.",
    ley: {
      reglas: [
        { ambito: "cuerpo", si: [{ tipo: "numero", propiedad: "carga", comparador: "=", valor: 0 }], haz: { tipo: "frenar", porcentaje: 2 } },
      ],
    },
  },
  {
    pista: "Cuando se encuentran dos iguales, no se quedan solos.",
    ley: {
      reglas: [
        {
          ambito: "choque",
          si: [{ tipo: "pareja", cuantos: "ambos", condicion: { tipo: "color", es: true, color: "verde" } }],
          haz: { tipo: "nacer", color: "amarillo" },
        },
      ],
    },
  },
  {
    pista: "El calor empuja.",
    ley: {
      reglas: [
        { ambito: "cuerpo", si: [], haz: { tipo: "empujar", direccion: "abajo", fuerza: 9.8 } },
        { ambito: "cuerpo", si: [], haz: { tipo: "empujar", direccion: "arriba", fuerza: 0.02, porCada: "temperatura" } },
      ],
    },
  },
  {
    pista: "Hay un color que no dura.",
    ley: {
      reglas: [
        { ambito: "cuerpo", si: [{ tipo: "color", es: true, color: "amarillo" }], haz: { tipo: "sumar", propiedad: "temperatura", cantidad: -5 } },
        {
          ambito: "cuerpo",
          si: [
            { tipo: "color", es: true, color: "amarillo" },
            { tipo: "numero", propiedad: "temperatura", comparador: "<=", valor: 0 },
          ],
          haz: { tipo: "desaparecer" },
        },
      ],
    },
  },
  {
    pista: "Mira el reloj.",
    ley: {
      reglas: [
        {
          ambito: "cuerpo",
          si: [{ tipo: "cadaTicks", ticks: 10 }, { tipo: "color", es: true, color: "azul" }],
          haz: { tipo: "colorear", color: "verde" },
        },
        {
          ambito: "cuerpo",
          si: [{ tipo: "cadaTicks", ticks: 10 }, { tipo: "color", es: true, color: "verde" }],
          haz: { tipo: "colorear", color: "azul" },
        },
      ],
    },
  },
  {
    pista: "Los grandes mandan.",
    ley: {
      reglas: [
        { ambito: "cuerpo", si: [{ tipo: "numero", propiedad: "masa", comparador: ">=", valor: 50 }], haz: { tipo: "atraer", fuerza: 2, repele: false } },
      ],
    },
  },
  {
    pista: "La carga decide hacia dónde.",
    ley: {
      reglas: [{ ambito: "cuerpo", si: [], haz: { tipo: "empujar", direccion: "abajo", fuerza: 4, porCada: "carga" } }],
    },
  },
  {
    pista: "En un choque, alguien sale perdiendo.",
    ley: {
      reglas: [{ ambito: "choque", si: [], haz: { tipo: "desaparecer", quien: "ligero" } }],
    },
  },
  {
    pista: "Dos colores, dos caminos.",
    ley: {
      reglas: [
        { ambito: "cuerpo", si: [{ tipo: "color", es: true, color: "azul" }], haz: { tipo: "empujar", direccion: "derecha", fuerza: 6 } },
        { ambito: "cuerpo", si: [{ tipo: "color", es: true, color: "amarillo" }], haz: { tipo: "empujar", direccion: "izquierda", fuerza: 6 } },
        { ambito: "choque", si: [], haz: { tipo: "sumar", quien: "ambos", propiedad: "temperatura", cantidad: 100 } },
      ],
    },
  },
];

/** Primer día de La ley oculta: la n.º 1. */
export const PRIMER_DIA = Date.UTC(2026, 10, 29);

/** Número de la ley de un día (1, 2, 3...) y la ley que le toca. */
export function leyDelDia(fecha: Date): { numero: number; oculta: LeyOculta } {
  const dia = Date.UTC(fecha.getFullYear(), fecha.getMonth(), fecha.getDate());
  const numero = Math.max(1, Math.floor((dia - PRIMER_DIA) / 86_400_000) + 1);
  return { numero, oculta: LEYES_OCULTAS[(numero - 1) % LEYES_OCULTAS.length] as LeyOculta };
}
