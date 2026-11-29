// Una ley de bloques contada en castellano, para enseñarla al final de la partida y en el código.

import type { AccionChoque, AccionCuerpo, Comparador, Condicion, CondicionChoque, CondicionCuerpo, Direccion, LeyDeBloques, PropiedadBloque, Quien, Regla } from "./lenguaje.ts";

export const NOMBRE_PROPIEDAD: Record<PropiedadBloque, string> = {
  masa: "masa",
  radio: "radio",
  carga: "carga",
  temperatura: "temperatura",
  vx: "velocidad horizontal",
  vy: "velocidad vertical",
  x: "posición horizontal",
  y: "altura",
};

export const NOMBRE_COMPARADOR: Record<Comparador, string> = {
  "<": "menor que",
  "<=": "como mucho",
  "=": "igual a",
  ">=": "al menos",
  ">": "mayor que",
  "!=": "distinta de",
};

export const NOMBRE_QUIEN: Record<Quien, string> = {
  ambos: "los dos",
  frio: "el más frío",
  caliente: "el más caliente",
  ligero: "el más ligero",
  pesado: "el más pesado",
};

export const VERBO_DIRECCION: Record<Direccion, string> = {
  arriba: "sube",
  abajo: "baja",
  izquierda: "va hacia la izquierda",
  derecha: "va hacia la derecha",
};

const UNIDAD: Partial<Record<PropiedadBloque, [string, string]>> = {
  temperatura: ["grado", "grados"],
  carga: ["unidad de carga", "unidades de carga"],
  masa: ["unidad de masa", "unidades de masa"],
};

export function numero(v: number): string {
  return String(Math.round(v * 1000) / 1000).replace(".", ",");
}

function condicion(c: Condicion, plural = false): string {
  if (c.tipo === "color") return `${plural ? (c.es ? "son" : "no son") : c.es ? "es" : "no es"} ${c.color}${plural ? (c.color === "azul" ? "es" : "s") : ""}`;
  return `${plural ? "tienen" : "tiene"} ${NOMBRE_PROPIEDAD[c.propiedad]} ${NOMBRE_COMPARADOR[c.comparador]} ${numero(c.valor)}`;
}

function condicionCuerpo(c: CondicionCuerpo): string {
  return c.tipo === "cadaTicks" ? `cada ${numero(c.ticks)} ticks` : `si ${condicion(c)}`;
}

function condicionChoque(c: CondicionChoque): string {
  if (c.tipo === "cadaTicks") return `cada ${numero(c.ticks)} ticks`;
  if (c.cuantos === "ambos") return `si los dos ${condicion(c.condicion, true)}`;
  if (c.cuantos === "alguno") return `si alguno ${condicion(c.condicion)}`;
  return `si ninguno ${condicion(c.condicion)}`;
}

function accionCuerpo(a: AccionCuerpo): string {
  switch (a.tipo) {
    case "empujar": {
      if (a.porCada === undefined) return `${VERBO_DIRECCION[a.direccion]} con fuerza ${numero(a.fuerza)}`;
      const [uno] = UNIDAD[a.porCada] ?? [NOMBRE_PROPIEDAD[a.porCada]];
      return `${VERBO_DIRECCION[a.direccion]} ${numero(a.fuerza)} por cada ${uno ?? ""}`;
    }
    case "colorear":
      return `se vuelve ${a.color}`;
    case "sumar":
      return a.cantidad >= 0 ? `gana ${numero(a.cantidad)} de ${a.propiedad}` : `pierde ${numero(-a.cantidad)} de ${a.propiedad}`;
    case "frenar":
      return `pierde un ${numero(a.porcentaje)} % de velocidad`;
    case "desaparecer":
      return "desaparece";
    case "atraer":
      return `${a.repele ? "repele" : "atrae"} a los demás con fuerza ${numero(a.fuerza)} × su masa / distancia²`;
  }
}

function accionChoque(a: AccionChoque): string {
  switch (a.tipo) {
    case "tomarColor":
      return `${NOMBRE_QUIEN[a.quien]} toma el color del otro`;
    case "colorear":
      return `${NOMBRE_QUIEN[a.quien]} ${a.quien === "ambos" ? "se vuelven" : "se vuelve"} ${a.color}${a.quien === "ambos" ? (a.color === "azul" ? "es" : "s") : ""}`;
    case "sumar": {
      const verbo = a.cantidad >= 0 ? (a.quien === "ambos" ? "ganan" : "gana") : a.quien === "ambos" ? "pierden" : "pierde";
      return `${NOMBRE_QUIEN[a.quien]} ${verbo} ${numero(Math.abs(a.cantidad))} de ${a.propiedad}`;
    }
    case "desaparecer":
      return `${NOMBRE_QUIEN[a.quien]} ${a.quien === "ambos" ? "desaparecen" : "desaparece"}`;
    case "nacer":
      return `nace un cuerpo ${a.color} pequeño entre los dos`;
  }
}

export function describirRegla(r: Regla): string {
  if (r.ambito === "cuerpo") {
    const si = r.si.map(condicionCuerpo).join(" y ");
    return `Cada cuerpo${si ? ` ${si}` : ""}: ${accionCuerpo(r.haz)}.`;
  }
  const si = r.si.map(condicionChoque).join(" y ");
  return `Cuando chocan dos cuerpos${si ? `, ${si}` : ""}: ${accionChoque(r.haz)}.`;
}

export function describirLey(ley: LeyDeBloques): string[] {
  return ley.reglas.length === 0 ? ["Sin reglas: solo la física de siempre."] : ley.reglas.map(describirRegla);
}
