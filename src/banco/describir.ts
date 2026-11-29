// Contar en castellano un mundo de prueba, para los informes.

import type { Cuerpo, Mundo } from "../mundo/esquema.ts";

export function describirNumero(v: number): string {
  const redondeado = Math.round(v * 1000) / 1000;
  return String(redondeado).replace(".", ",");
}

export function describirCuerpo(c: Cuerpo): string {
  const n = describirNumero;
  const partes = [
    `${c.color}`,
    `en (${n(c.x)}, ${n(c.y)})`,
    c.vx !== 0 || c.vy !== 0 ? `velocidad (${n(c.vx)}, ${n(c.vy)})` : "quieto",
    `masa ${n(c.masa)}`,
    `radio ${n(c.radio)}`,
    `carga ${n(c.carga)}`,
    `${n(c.temperatura)} grados`,
  ];
  return `cuerpo ${c.id} (${partes.join(", ")})`;
}

export function describirMundo(m: Mundo): string {
  const cabeza = `tick ${m.tick}`;
  if (m.cuerpos.length === 0) return `${cabeza}, sin cuerpos`;
  const choques = m.choques.length > 0 ? `; chocan ${m.choques.map(([a, b]) => `${a} y ${b}`).join(", ")}` : "";
  return `${cabeza}: ${m.cuerpos.map(describirCuerpo).join("; ")}${choques}`;
}
