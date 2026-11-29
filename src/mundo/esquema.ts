// El laboratorio: un mundo 2D de cuerpos con masa, color, carga y temperatura.
// Este archivo es el contrato entre el motor y las reglas: qué ve una regla, qué puede pedir
// y qué límites tiene el mundo. describirLaboratorio() lo cuenta en castellano para quien
// escribe reglas (personas o el modelo, en el hito 3).

export const COLORES = ["rojo", "azul", "verde", "amarillo"] as const;
export type Color = (typeof COLORES)[number];

export interface Cuerpo {
  id: number;
  x: number;
  y: number;
  vx: number;
  vy: number;
  masa: number;
  radio: number;
  color: Color;
  carga: number;
  temperatura: number;
}

/** Todo lo que hace falta para seguir la simulación. */
export interface Mundo {
  tick: number;
  siguienteId: number;
  cuerpos: Cuerpo[];
  /** Parejas [a, b], con a < b, que se tocaron en el último paso. */
  choques: [number, number][];
}

export interface Evento {
  tipo: "choque";
  a: number;
  b: number;
}

/** Lo que ve una regla en cada tick. */
export interface Instantanea {
  tick: number;
  ancho: number;
  alto: number;
  dt: number;
  cuerpos: Cuerpo[];
  eventos: Evento[];
}

export const PROPIEDADES_NUMERICAS = ["x", "y", "vx", "vy", "masa", "radio", "carga", "temperatura"] as const;
export type PropiedadNumerica = (typeof PROPIEDADES_NUMERICAS)[number];
export type Propiedad = PropiedadNumerica | "color";
export const PROPIEDADES: readonly Propiedad[] = [...PROPIEDADES_NUMERICAS, "color"];

export type DatosCuerpo = Omit<Cuerpo, "id">;

export const LABORATORIO = {
  ancho: 100,
  alto: 100,
  dt: 0.05,
  maxCuerpos: 64,
  maxEfectos: 8192,
  maxAceleracion: 1000,
  rangos: {
    x: [0, 100],
    y: [0, 100],
    vx: [-100, 100],
    vy: [-100, 100],
    masa: [0.1, 100],
    radio: [0.5, 5],
    carga: [-5, 5],
    temperatura: [0, 1000],
  } as Record<PropiedadNumerica, readonly [number, number]>,
  porDefecto: { vx: 0, vy: 0, masa: 1, radio: 1, color: "azul" as Color, carga: 0, temperatura: 20 },
};

export function acotar(propiedad: PropiedadNumerica, valor: number): number {
  const [min, max] = LABORATORIO.rangos[propiedad];
  return valor < min ? min : valor > max ? max : valor;
}

export function acotarAceleracion(valor: number): number {
  const m = LABORATORIO.maxAceleracion;
  return valor < -m ? -m : valor > m ? m : valor;
}

export function esColor(valor: unknown): valor is Color {
  return typeof valor === "string" && (COLORES as readonly string[]).includes(valor);
}

/** Crea un cuerpo con las claves siempre en el mismo orden (el texto JSON depende de él). */
export function nuevoCuerpo(id: number, datos: DatosCuerpo): Cuerpo {
  return {
    id,
    x: datos.x,
    y: datos.y,
    vx: datos.vx,
    vy: datos.vy,
    masa: datos.masa,
    radio: datos.radio,
    color: datos.color,
    carga: datos.carga,
    temperatura: datos.temperatura,
  };
}

export function copiarCuerpo(c: Cuerpo): Cuerpo {
  return nuevoCuerpo(c.id, c);
}

/** Completa con los valores por defecto y lleva cada número a su rango. */
export function completarDatos(parcial: Partial<DatosCuerpo> & { x: number; y: number }): DatosCuerpo {
  const d = LABORATORIO.porDefecto;
  return {
    x: acotar("x", parcial.x),
    y: acotar("y", parcial.y),
    vx: acotar("vx", parcial.vx ?? d.vx),
    vy: acotar("vy", parcial.vy ?? d.vy),
    masa: acotar("masa", parcial.masa ?? d.masa),
    radio: acotar("radio", parcial.radio ?? d.radio),
    color: parcial.color ?? d.color,
    carga: acotar("carga", parcial.carga ?? d.carga),
    temperatura: acotar("temperatura", parcial.temperatura ?? d.temperatura),
  };
}

export function describirLaboratorio(): string {
  const L = LABORATORIO;
  const r = L.rangos;
  const d = L.porDefecto;
  return `El laboratorio es un mundo 2D de ${L.ancho} × ${L.alto}. El origen está abajo a la izquierda: x crece hacia la derecha e y hacia arriba, así que "caer" es acelerar con ay negativa.

Cada tick dura ${L.dt} segundos. En cada tick, cada regla recibe el mundo y devuelve una lista de efectos.

Cada cuerpo tiene:
- id: número entero que no cambia.
- x, y: posición, de ${r.x[0]} a ${r.x[1]}.
- vx, vy: velocidad, de ${r.vx[0]} a ${r.vx[1]} en cada eje.
- masa: de ${r.masa[0]} a ${r.masa[1]}.
- radio: de ${r.radio[0]} a ${r.radio[1]}.
- color: "rojo", "azul", "verde" o "amarillo".
- carga: de ${r.carga[0]} a ${r.carga[1]}.
- temperatura: de ${r.temperatura[0]} a ${r.temperatura[1]}.

Lo que hace el mundo por sí solo: los cuerpos siguen moviéndose con su velocidad (no hay gravedad ni rozamiento si ninguna regla los añade), rebotan en las paredes y chocan entre sí de forma elástica. Cuando dos cuerpos se tocan, el tick siguiente las reglas reciben el evento { tipo: "choque", a, b }, con a < b.

Una regla es una sola función: function (mundo) { ... } o (mundo) => ...
Recibe mundo = { tick, ancho, alto, dt, cuerpos, eventos }, con los cuerpos ordenados por id, y devuelve una lista con estos efectos:
- { tipo: "acelerar", id, ax, ay }: suma una aceleración este tick. Si varias reglas aceleran el mismo cuerpo, se suman. Cada eje se limita a ±${L.maxAceleracion}.
- { tipo: "fijar", id, propiedad, valor }: cambia una propiedad (cualquiera menos id). Si dos efectos fijan lo mismo, gana el último.
- { tipo: "eliminar", id }: quita el cuerpo.
- { tipo: "crear", cuerpo: { x, y, ... } }: crea un cuerpo. x e y son obligatorias; el resto toma su valor por defecto (vx ${d.vx}, vy ${d.vy}, masa ${d.masa}, radio ${d.radio}, color "${d.color}", carga ${d.carga}, temperatura ${d.temperatura}). El id lo pone el mundo. Como mucho hay ${L.maxCuerpos} cuerpos; lo que pase de ahí no se crea.

Los valores que se salen de su rango se llevan al límite más cercano. Un número que no es finito (NaN, Infinity) o un campo desconocido es un error de la regla.

Condiciones de las reglas:
- Son puras: lo que devuelven depende solo del mundo que reciben. No pueden guardar nada de un tick para otro.
- Math.random() funciona, pero con una semilla que pone el mundo, así que es repetible. No hay reloj (Date), ni red, ni archivos.
- Tienen un tope de cómputo y de memoria; si se pasan, ese tick no cuentan.`;
}
