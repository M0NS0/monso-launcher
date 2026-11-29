// El editor de bloques: cada regla se lee como una frase y cada pieza es un desplegable o un número.

import {
  COLORES,
  COMPARADORES,
  DIRECCIONES,
  PROPIEDADES_BLOQUE,
  SUMABLES,
  type AccionChoque,
  type AccionCuerpo,
  type Condicion,
  type CondicionChoque,
  type CondicionCuerpo,
  type Direccion,
  type LeyDeBloques,
  type PropiedadBloque,
  type Quien,
  type Regla,
} from "../bloques/lenguaje.ts";
import type { Color } from "../mundo/esquema.ts";
import { NOMBRE_QUIEN, VERBO_DIRECCION } from "../bloques/texto.ts";
import { campoNumero, desplegable, el } from "./dom.ts";

const COMPARADOR_CORTO: Record<string, string> = { "<": "<", "<=": "≤", "=": "=", ">=": "≥", ">": ">", "!=": "≠" };
const OPC_COLOR = COLORES.map((c) => [c, c] as const);
const NOMBRE_CORTO: Record<PropiedadBloque, string> = {
  masa: "masa",
  radio: "radio",
  carga: "carga",
  temperatura: "temperatura",
  vx: "velocidad →",
  vy: "velocidad ↑",
  x: "posición x",
  y: "altura",
};
const OPC_PROP = PROPIEDADES_BLOQUE.map((p) => [p, NOMBRE_CORTO[p]] as const);
const OPC_CMP = COMPARADORES.map((c) => [c, COMPARADOR_CORTO[c] as string] as const);
const OPC_SUMABLE = SUMABLES.map((p) => [p, p] as const);

export const reglaCuerpoNueva = (): Regla => ({
  ambito: "cuerpo",
  si: [{ tipo: "color", es: true, color: "rojo" }],
  haz: { tipo: "empujar", direccion: "arriba", fuerza: 10 },
});

export const reglaChoqueNueva = (): Regla => ({ ambito: "choque", si: [], haz: { tipo: "tomarColor", quien: "frio" } });

/** Pinta la lista de reglas. Cada cambio llama a alCambiar; los cambios de forma vuelven a pintar. */
export function pintarEditor(contenedor: HTMLElement, ley: LeyDeBloques, alCambiar: () => void): void {
  const repintar = () => {
    alCambiar();
    pintarEditor(contenedor, ley, alCambiar);
  };
  contenedor.replaceChildren();
  if (ley.reglas.length === 0) {
    contenedor.append(el("li", { class: "vacia", text: "Todavía no hay reglas. Sin reglas, solo manda la física de siempre: inercia, paredes y choques." }));
    return;
  }
  ley.reglas.forEach((regla, i) => {
    const id = `r${i}`;
    const quitar = el("button", { class: "quitar", type: "button", "aria-label": `Quitar la regla ${i + 1}`, text: "×" });
    quitar.addEventListener("click", () => {
      ley.reglas.splice(i, 1);
      repintar();
    });
    const filaSi = el("div", { class: "frase" });
    const filaHaz = el("div", { class: "frase" });
    if (regla.ambito === "cuerpo") {
      filaSi.append(el("span", { class: "palabra fuerte", text: "Cada cuerpo" }));
      regla.si.forEach((c, j) => filaSi.append(...piezasCondicionCuerpo(`${id}c${j}`, regla, j, c, alCambiar, repintar)));
      if (regla.si.length < 2) filaSi.append(botonCondicion(`${id}mas`, () => regla.si.push({ tipo: "color", es: true, color: "azul" }), repintar));
      filaHaz.append(...piezasAccionCuerpo(`${id}a`, regla, regla.haz, alCambiar, repintar));
    } else {
      filaSi.append(el("span", { class: "palabra fuerte", text: "Cuando chocan dos cuerpos" }));
      regla.si.forEach((c, j) => filaSi.append(...piezasCondicionChoque(`${id}c${j}`, regla, j, c, alCambiar, repintar)));
      if (regla.si.length < 2) {
        filaSi.append(
          botonCondicion(`${id}mas`, () => regla.si.push({ tipo: "pareja", cuantos: "ambos", condicion: { tipo: "color", es: true, color: "verde" } }), repintar),
        );
      }
      filaHaz.append(...piezasAccionChoque(`${id}a`, regla, regla.haz, alCambiar, repintar));
    }
    contenedor.append(el("li", { class: "regla" }, el("div", { class: "cuerpo-regla" }, filaSi, filaHaz), quitar));
  });
}

function botonCondicion(id: string, anadir: () => void, repintar: () => void): HTMLButtonElement {
  const b = el("button", { id, type: "button", class: "mini", text: "+ condición" });
  b.addEventListener("click", () => {
    anadir();
    repintar();
  });
  return b;
}

function botonQuitarCondicion(id: string, quitar: () => void, repintar: () => void): HTMLButtonElement {
  const b = el("button", { id, type: "button", class: "mini quitar-condicion", "aria-label": "Quitar la condición", text: "×" });
  b.addEventListener("click", () => {
    quitar();
    repintar();
  });
  return b;
}

// --------------------------------------------------------------------------- condiciones

/** "es rojo" / "tiene masa ≥ 50", sobre una condición que se puede reemplazar. */
function piezasCondicion(id: string, c: Condicion, poner: (c: Condicion) => void, alCambiar: () => void, repintar: () => void): Node[] {
  const sobre = desplegable(
    `${id}p`,
    [["color", "color"], ...OPC_PROP],
    c.tipo === "color" ? "color" : c.propiedad,
    (v) => {
      poner(v === "color" ? { tipo: "color", es: true, color: "rojo" } : { tipo: "numero", propiedad: v as PropiedadBloque, comparador: ">=", valor: 0 });
      repintar();
    },
    "Qué propiedad",
  );
  if (c.tipo === "color") {
    const es = desplegable(
      `${id}e`,
      [["si", "="], ["no", "≠"]],
      c.es ? "si" : "no",
      (v) => {
        c.es = v === "si";
        alCambiar();
      },
      "Es o no es",
    );
    const color = desplegable(
      `${id}v`,
      OPC_COLOR,
      c.color,
      (v) => {
        c.color = v as Color;
        alCambiar();
      },
      "Color",
    );
    return [sobre, es, color];
  }
  const cmp = desplegable(
    `${id}o`,
    OPC_CMP,
    c.comparador,
    (v) => {
      c.comparador = v as typeof c.comparador;
      alCambiar();
    },
    "Comparación",
  );
  const valor = campoNumero(`${id}v`, c.valor, (v) => {
    c.valor = v;
    alCambiar();
  }, "Valor");
  return [sobre, cmp, valor];
}

function piezasCondicionCuerpo(id: string, regla: Regla & { ambito: "cuerpo" }, j: number, c: CondicionCuerpo, alCambiar: () => void, repintar: () => void): Node[] {
  const tipo = desplegable(
    `${id}t`,
    [["propiedad", "con"], ["ticks", "cada"]],
    c.tipo === "cadaTicks" ? "ticks" : "propiedad",
    (v) => {
      regla.si[j] = v === "ticks" ? { tipo: "cadaTicks", ticks: 10 } : { tipo: "color", es: true, color: "rojo" };
      repintar();
    },
    "Tipo de condición",
  );
  const quitar = botonQuitarCondicion(`${id}x`, () => regla.si.splice(j, 1), repintar);
  const y = j > 0 ? el("span", { class: "palabra", text: "y" }) : null;
  if (c.tipo === "cadaTicks") {
    const n = campoNumero(`${id}n`, c.ticks, (v) => {
      c.ticks = Math.max(1, Math.round(v));
      alCambiar();
    }, "Cada cuántos ticks", { min: 1 });
    return [y, el("span", { class: "condicion" }, tipo, n, el("span", { class: "palabra", text: "ticks" }), quitar)].filter(Boolean) as Node[];
  }
  return [y, el("span", { class: "condicion" }, tipo, ...piezasCondicion(id, c, (nueva) => (regla.si[j] = nueva), alCambiar, repintar), quitar)].filter(Boolean) as Node[];
}

function piezasCondicionChoque(id: string, regla: Regla & { ambito: "choque" }, j: number, c: CondicionChoque, alCambiar: () => void, repintar: () => void): Node[] {
  const quitar = botonQuitarCondicion(`${id}x`, () => regla.si.splice(j, 1), repintar);
  const y = j > 0 ? el("span", { class: "palabra", text: "y" }) : el("span", { class: "palabra", text: "," });
  const cuantos = desplegable(
    `${id}q`,
    [["ambos", "si los dos tienen"], ["alguno", "si alguno tiene"], ["ninguno", "si ninguno tiene"], ["ticks", "cada"]],
    c.tipo === "cadaTicks" ? "ticks" : c.cuantos,
    (v) => {
      if (v === "ticks") regla.si[j] = { tipo: "cadaTicks", ticks: 10 };
      else if (c.tipo === "cadaTicks") regla.si[j] = { tipo: "pareja", cuantos: v as "ambos", condicion: { tipo: "color", es: true, color: "verde" } };
      else c.cuantos = v as typeof c.cuantos;
      repintar();
    },
    "Cuáles",
  );
  if (c.tipo === "cadaTicks") {
    const n = campoNumero(`${id}n`, c.ticks, (v) => {
      c.ticks = Math.max(1, Math.round(v));
      alCambiar();
    }, "Cada cuántos ticks", { min: 1 });
    return [y, el("span", { class: "condicion" }, cuantos, n, el("span", { class: "palabra", text: "ticks" }), quitar)];
  }
  const piezas = piezasCondicion(id, c.condicion, (nueva) => (c.condicion = nueva), alCambiar, repintar);
  return [y, el("span", { class: "condicion" }, cuantos, ...piezas, quitar)];
}

// --------------------------------------------------------------------------- acciones

const ACCIONES_CUERPO: readonly (readonly [string, string])[] = [
  ...DIRECCIONES.map((d) => [`empujar:${d}`, VERBO_DIRECCION[d]] as const),
  ["colorear", "se vuelve"],
  ["sumar:gana", "gana"],
  ["sumar:pierde", "pierde"],
  ["frenar", "se frena"],
  ["desaparecer", "desaparece"],
  ["atraer", "atrae a los demás"],
  ["repeler", "repele a los demás"],
];

function claveCuerpo(a: AccionCuerpo): string {
  if (a.tipo === "empujar") return `empujar:${a.direccion}`;
  if (a.tipo === "sumar") return a.cantidad < 0 ? "sumar:pierde" : "sumar:gana";
  if (a.tipo === "atraer") return a.repele ? "repeler" : "atraer";
  return a.tipo;
}

function accionCuerpoDe(clave: string, antes: AccionCuerpo): AccionCuerpo {
  const fuerza = "fuerza" in antes ? antes.fuerza : 10;
  if (clave.startsWith("empujar:")) {
    const direccion = clave.slice(8) as Direccion;
    return antes.tipo === "empujar" && antes.porCada !== undefined
      ? { tipo: "empujar", direccion, fuerza, porCada: antes.porCada }
      : { tipo: "empujar", direccion, fuerza };
  }
  if (clave === "colorear") return { tipo: "colorear", color: "rojo" };
  if (clave === "sumar:gana") return { tipo: "sumar", propiedad: "temperatura", cantidad: antes.tipo === "sumar" ? Math.abs(antes.cantidad) : 10 };
  if (clave === "sumar:pierde") return { tipo: "sumar", propiedad: "temperatura", cantidad: -(antes.tipo === "sumar" ? Math.abs(antes.cantidad) : 10) };
  if (clave === "frenar") return { tipo: "frenar", porcentaje: 5 };
  if (clave === "desaparecer") return { tipo: "desaparecer" };
  return { tipo: "atraer", fuerza, repele: clave === "repeler" };
}

const POR_CADA: readonly (readonly [string, string])[] = [
  ["", "con fuerza"],
  ...(["temperatura", "carga", "masa", "radio", "vx", "vy", "x", "y"] as const).map((p) => [p, `por cada unidad de ${NOMBRE_CORTO[p]}:`] as const),
];

function piezasAccionCuerpo(id: string, regla: Regla & { ambito: "cuerpo" }, a: AccionCuerpo, alCambiar: () => void, repintar: () => void): Node[] {
  const verbo = desplegable(
    `${id}v`,
    ACCIONES_CUERPO,
    claveCuerpo(a),
    (v) => {
      regla.haz = accionCuerpoDe(v, regla.haz);
      repintar();
    },
    "Qué le pasa",
  );
  const flecha = el("span", { class: "palabra flecha", text: "→" });
  switch (a.tipo) {
    case "empujar": {
      const porCada = desplegable(
        `${id}pc`,
        POR_CADA,
        a.porCada ?? "",
        (v) => {
          a.porCada = v === "" ? undefined : (v as PropiedadBloque);
          alCambiar();
        },
        "Con fuerza fija o según una propiedad",
      );
      const fuerza = campoNumero(`${id}f`, a.fuerza, (v) => {
        a.fuerza = v;
        alCambiar();
      }, "Fuerza");
      return [flecha, verbo, porCada, fuerza];
    }
    case "colorear":
      return [
        flecha,
        verbo,
        desplegable(`${id}c`, OPC_COLOR, a.color, (v) => {
          a.color = v as typeof a.color;
          alCambiar();
        }, "Color"),
      ];
    case "sumar": {
      const cantidad = campoNumero(`${id}n`, Math.abs(a.cantidad), (v) => {
        a.cantidad = a.cantidad < 0 ? -Math.abs(v) : Math.abs(v);
        alCambiar();
      }, "Cantidad", { min: 0 });
      const prop = desplegable(`${id}p`, OPC_SUMABLE, a.propiedad, (v) => {
        a.propiedad = v as typeof a.propiedad;
        alCambiar();
      }, "De qué");
      return [flecha, verbo, cantidad, el("span", { class: "palabra", text: "de" }), prop];
    }
    case "frenar": {
      const p = campoNumero(`${id}n`, a.porcentaje, (v) => {
        a.porcentaje = Math.min(100, Math.max(0, v));
        alCambiar();
      }, "Porcentaje", { min: 0, max: 100 });
      return [flecha, verbo, p, el("span", { class: "palabra", text: "% en cada tick" })];
    }
    case "desaparecer":
      return [flecha, verbo];
    case "atraer": {
      const f = campoNumero(`${id}f`, a.fuerza, (v) => {
        a.fuerza = v;
        alCambiar();
      }, "Fuerza");
      return [flecha, verbo, el("span", { class: "palabra", text: "con fuerza" }), f, el("span", { class: "palabra", text: "× su masa ÷ distancia²" })];
    }
  }
}

const OPC_QUIEN = (["ambos", "frio", "caliente", "ligero", "pesado"] as const).map((q) => [q, NOMBRE_QUIEN[q]] as const);

const ACCIONES_CHOQUE: readonly (readonly [string, string])[] = [
  ["tomarColor", "toma el color del otro"],
  ["colorear", "se vuelve"],
  ["sumar:gana", "gana"],
  ["sumar:pierde", "pierde"],
  ["desaparecer", "desaparece"],
];

function piezasAccionChoque(id: string, regla: Regla & { ambito: "choque" }, a: AccionChoque, alCambiar: () => void, repintar: () => void): Node[] {
  const flecha = el("span", { class: "palabra flecha", text: "→" });
  const quien: Quien | "nace" = a.tipo === "nacer" ? "nace" : a.quien;
  const sujeto = desplegable(
    `${id}q`,
    [...OPC_QUIEN, ["nace", "nace un cuerpo nuevo"]],
    quien,
    (v) => {
      if (v === "nace") regla.haz = { tipo: "nacer", color: "amarillo" };
      else if (regla.haz.tipo === "nacer") regla.haz = { tipo: "colorear", quien: v as Quien, color: "rojo" };
      else if (regla.haz.tipo === "tomarColor" && v === "ambos") regla.haz = { tipo: "colorear", quien: "ambos", color: "rojo" };
      else regla.haz.quien = v as Quien & "frio";
      repintar();
    },
    "Quién",
  );
  if (a.tipo === "nacer") {
    return [
      flecha,
      sujeto,
      desplegable(`${id}c`, OPC_COLOR, a.color, (v) => {
        a.color = v as typeof a.color;
        alCambiar();
      }, "Color"),
      el("span", { class: "palabra", text: "pequeño entre los dos" }),
    ];
  }
  const clave = a.tipo === "sumar" ? (a.cantidad < 0 ? "sumar:pierde" : "sumar:gana") : a.tipo;
  const opciones = a.quien === "ambos" ? ACCIONES_CHOQUE.filter(([k]) => k !== "tomarColor") : ACCIONES_CHOQUE;
  const verbo = desplegable(
    `${id}v`,
    opciones,
    clave,
    (v) => {
      const q = a.quien;
      if (v === "tomarColor") regla.haz = { tipo: "tomarColor", quien: q === "ambos" ? "frio" : q };
      else if (v === "colorear") regla.haz = { tipo: "colorear", quien: q, color: "rojo" };
      else if (v === "desaparecer") regla.haz = { tipo: "desaparecer", quien: q };
      else regla.haz = { tipo: "sumar", quien: q, propiedad: "temperatura", cantidad: v === "sumar:pierde" ? -50 : 50 };
      repintar();
    },
    "Qué le pasa",
  );
  if (a.tipo === "colorear") {
    return [flecha, sujeto, verbo, desplegable(`${id}c`, OPC_COLOR, a.color, (v) => {
      a.color = v as typeof a.color;
      alCambiar();
    }, "Color")];
  }
  if (a.tipo === "sumar") {
    const cantidad = campoNumero(`${id}n`, Math.abs(a.cantidad), (v) => {
      a.cantidad = a.cantidad < 0 ? -Math.abs(v) : Math.abs(v);
      alCambiar();
    }, "Cantidad", { min: 0 });
    const prop = desplegable(`${id}p`, OPC_SUMABLE, a.propiedad, (v) => {
      a.propiedad = v as typeof a.propiedad;
      alCambiar();
    }, "De qué");
    return [flecha, sujeto, verbo, cantidad, el("span", { class: "palabra", text: "de" }), prop];
  }
  return [flecha, sujeto, verbo];
}
