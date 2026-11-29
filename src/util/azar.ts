// Azar con semilla para el lado del anfitrión (generar mundos, elegir casos de prueba).
// Solo usa operaciones enteras de 32 bits, así que da la misma secuencia en cualquier motor
// de JavaScript. El azar que ven las reglas está en el preludio de la caja, no aquí.

export interface Azar {
  /** Número en [0, 1). */
  numero(): number;
  /** Entero en [min, max], los dos incluidos. */
  entero(min: number, max: number): number;
  /** Real en [min, max). */
  real(min: number, max: number): number;
  elegir<T>(lista: readonly T[]): T;
  /** Verdadero con probabilidad p. */
  si(p: number): boolean;
}

/** sfc32 sembrado con splitmix32. */
export function crearAzar(semilla: number): Azar {
  let x = semilla | 0;
  const mezcla = (): number => {
    x = (x + 0x9e3779b9) | 0;
    let t = x ^ (x >>> 16);
    t = Math.imul(t, 0x21f0aaad);
    t ^= t >>> 15;
    t = Math.imul(t, 0x735a2d97);
    return (t ^ (t >>> 15)) | 0;
  };
  let a = mezcla();
  let b = mezcla();
  let c = mezcla();
  let d = mezcla();
  const numero = (): number => {
    const t = (((a + b) | 0) + d) | 0;
    d = (d + 1) | 0;
    a = b ^ (b >>> 9);
    b = (c + (c << 3)) | 0;
    c = (c << 21) | (c >>> 11);
    c = (c + t) | 0;
    return (t >>> 0) / 4294967296;
  };
  for (let i = 0; i < 12; i++) numero();
  return {
    numero,
    entero: (min, max) => min + Math.floor(numero() * (max - min + 1)),
    real: (min, max) => min + numero() * (max - min),
    elegir: (lista) => lista[Math.floor(numero() * lista.length)] as (typeof lista)[number],
    si: (p) => numero() < p,
  };
}

/** Mezcla varios enteros en una semilla de 32 bits. */
export function semillaDe(...partes: number[]): number {
  let h = 0x811c9dc5 | 0;
  for (const p of partes) {
    h = Math.imul(h ^ (p | 0), 0x01000193);
    h ^= h >>> 15;
    h = Math.imul(h, 0x2c1b3c6d);
    h ^= h >>> 12;
  }
  return h >>> 0;
}
