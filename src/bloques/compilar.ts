// Compila una ley de bloques a una regla de JavaScript para la caja: el mismo cálculo que el
// intérprete, en el mismo orden. Sirve para enseñar al jugador "el código de su ley" y para que
// las leyes de bloques pasen por el mismo banco que las reglas escritas por un modelo.

import { NACIDO, type AccionChoque, type AccionCuerpo, type Condicion, type CondicionChoque, type CondicionCuerpo, type LeyDeBloques, type Uno } from "./lenguaje.ts";
import { describirRegla } from "./texto.ts";

const n = (v: number): string => (Object.is(v, -0) ? "-0" : JSON.stringify(v));
const t = (s: string): string => JSON.stringify(s);

function condicion(c: Condicion, quien: string): string {
  if (c.tipo === "color") return `(${quien}.color === ${t(c.color)}) === ${c.es}`;
  const op = c.comparador === "=" ? "===" : c.comparador === "!=" ? "!==" : c.comparador;
  return `${quien}.${c.propiedad} ${op} ${n(c.valor)}`;
}

function condicionCuerpo(c: CondicionCuerpo): string {
  return c.tipo === "cadaTicks" ? `mundo.tick % ${n(c.ticks)} === 0` : condicion(c, "c");
}

function condicionChoque(c: CondicionChoque): string {
  if (c.tipo === "cadaTicks") return `mundo.tick % ${n(c.ticks)} === 0`;
  const a = condicion(c.condicion, "a");
  const b = condicion(c.condicion, "b");
  if (c.cuantos === "ambos") return `(${a}) && (${b})`;
  if (c.cuantos === "alguno") return `(${a}) || (${b})`;
  return `!(${a}) && !(${b})`;
}

function accionCuerpo(a: AccionCuerpo): string[] {
  switch (a.tipo) {
    case "empujar": {
      const m = a.porCada === undefined ? n(a.fuerza) : `${n(a.fuerza)} * c.${a.porCada}`;
      const eje =
        a.direccion === "arriba" ? `ax: 0, ay: m` : a.direccion === "abajo" ? `ax: 0, ay: -m` : a.direccion === "derecha" ? `ax: m, ay: 0` : `ax: -m, ay: 0`;
      return [`const m = ${m};`, `efectos.push({ tipo: "acelerar", id: c.id, ${eje} });`];
    }
    case "colorear":
      return [`efectos.push({ tipo: "fijar", id: c.id, propiedad: "color", valor: ${t(a.color)} });`];
    case "sumar":
      return [`efectos.push({ tipo: "fijar", id: c.id, propiedad: ${t(a.propiedad)}, valor: c.${a.propiedad} + ${n(a.cantidad)} });`];
    case "frenar":
      return [
        `const f = 1 - ${n(a.porcentaje)} / 100;`,
        `efectos.push({ tipo: "fijar", id: c.id, propiedad: "vx", valor: c.vx * f });`,
        `efectos.push({ tipo: "fijar", id: c.id, propiedad: "vy", valor: c.vy * f });`,
      ];
    case "desaparecer":
      return [`efectos.push({ tipo: "eliminar", id: c.id });`];
    case "atraer":
      return [
        `for (const o of mundo.cuerpos) {`,
        `  if (o.id === c.id) continue;`,
        `  const dx = c.x - o.x, dy = c.y - o.y, d2 = dx * dx + dy * dy;`,
        `  if (d2 < 1e-6) continue;`,
        `  const d = Math.sqrt(d2);`,
        `  const k = (${a.repele ? -1 : 1} * ${n(a.fuerza)} * c.masa) / d2;`,
        `  efectos.push({ tipo: "acelerar", id: o.id, ax: (k * dx) / d, ay: (k * dy) / d });`,
        `}`,
      ];
  }
}

function elegido(quien: Uno): string {
  const p = quien === "frio" || quien === "caliente" ? "temperatura" : "masa";
  const menor = quien === "frio" || quien === "ligero";
  return `a.${p} === b.${p} ? null : (a.${p} < b.${p}) === ${menor} ? a : b`;
}

function accionChoque(a: AccionChoque): string[] {
  if (a.tipo === "nacer") {
    return [
      `efectos.push({ tipo: "crear", cuerpo: { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, color: ${t(a.color)}, radio: ${n(NACIDO.radio)}, masa: ${n(NACIDO.masa)} } });`,
    ];
  }
  if (a.tipo === "tomarColor") {
    return [
      `const x = ${elegido(a.quien)};`,
      `if (x !== null) efectos.push({ tipo: "fijar", id: x.id, propiedad: "color", valor: (x === a ? b : a).color });`,
    ];
  }
  const lista = a.quien === "ambos" ? `[a, b]` : `[${elegido(a.quien)}].filter((x) => x !== null)`;
  const efecto =
    a.tipo === "colorear"
      ? `{ tipo: "fijar", id: x.id, propiedad: "color", valor: ${t(a.color)} }`
      : a.tipo === "sumar"
        ? `{ tipo: "fijar", id: x.id, propiedad: ${t(a.propiedad)}, valor: x.${a.propiedad} + ${n(a.cantidad)} }`
        : `{ tipo: "eliminar", id: x.id }`;
  return [`for (const x of ${lista}) efectos.push(${efecto});`];
}

export function compilarLey(ley: LeyDeBloques): string {
  const lineas = ["function (mundo) {", "  const efectos = [];", "  const porId = new Map(mundo.cuerpos.map((c) => [c.id, c]));"];
  for (const r of ley.reglas) {
    lineas.push(`  // ${describirRegla(r)}`);
    if (r.ambito === "cuerpo") {
      const si = r.si.length === 0 ? "true" : r.si.map((c) => `(${condicionCuerpo(c)})`).join(" && ");
      lineas.push("  for (const c of mundo.cuerpos) {", `    if (!(${si})) continue;`);
      for (const l of accionCuerpo(r.haz)) lineas.push(`    ${l}`);
      lineas.push("  }");
    } else {
      const si = r.si.length === 0 ? "true" : r.si.map((c) => `(${condicionChoque(c)})`).join(" && ");
      lineas.push(
        "  for (const e of mundo.eventos) {",
        "    const a = porId.get(e.a), b = porId.get(e.b);",
        "    if (a === undefined || b === undefined) continue;",
        `    if (!(${si})) continue;`,
      );
      for (const l of accionChoque(r.haz)) lineas.push(`    ${l}`);
      lineas.push("  }");
    }
  }
  lineas.push("  return efectos;", "}");
  return lineas.join("\n");
}
