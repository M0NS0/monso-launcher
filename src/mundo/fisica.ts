// Física base del laboratorio: inercia, paredes y choques elásticos.
// Determinismo: aquí solo se usan +, -, *, / y Math.sqrt/abs/min/max, que dan el mismo
// resultado bit a bit en todos los motores. Nada de Math.sin, Math.exp ni **, cuyos
// decimales pueden cambiar de un navegador a otro (pruebas/determinismo.test.ts lo vigila).

import { LABORATORIO, acotar, copiarCuerpo, nuevoCuerpo, type Cuerpo, type Mundo } from "./esquema.ts";
import type { Desenlace } from "./efectos.ts";

/** Aplica el desenlace de un tick y mueve el mundo un paso. */
export function paso(mundo: Mundo, desenlace: Desenlace): Mundo {
  const dt = LABORATORIO.dt;
  const cuerpos: Cuerpo[] = [];
  for (const d of desenlace.cuerpos) {
    if (d.eliminado) continue;
    const c = copiarCuerpo(d.cuerpo);
    c.vx = acotar("vx", c.vx + d.ax * dt);
    c.vy = acotar("vy", c.vy + d.ay * dt);
    cuerpos.push(c);
  }
  let siguienteId = mundo.siguienteId;
  for (const datos of desenlace.creados) cuerpos.push(nuevoCuerpo(siguienteId++, datos));

  for (const c of cuerpos) {
    c.x += c.vx * dt;
    c.y += c.vy * dt;
    paredes(c);
  }
  const choques = resolverChoques(cuerpos);
  for (const c of cuerpos) {
    c.vx = acotar("vx", c.vx);
    c.vy = acotar("vy", c.vy);
    paredes(c);
  }
  return { tick: mundo.tick + 1, siguienteId, cuerpos, choques };
}

function paredes(c: Cuerpo): void {
  const r = c.radio;
  if (c.x < r) {
    c.x = r;
    c.vx = Math.abs(c.vx);
  } else if (c.x > LABORATORIO.ancho - r) {
    c.x = LABORATORIO.ancho - r;
    c.vx = -Math.abs(c.vx);
  }
  if (c.y < r) {
    c.y = r;
    c.vy = Math.abs(c.vy);
  } else if (c.y > LABORATORIO.alto - r) {
    c.y = LABORATORIO.alto - r;
    c.vy = -Math.abs(c.vy);
  }
}

/** Separa los cuerpos que se tocan y, si se acercaban, los hace rebotar. Devuelve las parejas. */
function resolverChoques(cuerpos: Cuerpo[]): [number, number][] {
  const parejas: [number, number][] = [];
  for (let i = 0; i < cuerpos.length; i++) {
    for (let j = i + 1; j < cuerpos.length; j++) {
      const a = cuerpos[i] as Cuerpo;
      const b = cuerpos[j] as Cuerpo;
      const dx = b.x - a.x;
      const dy = b.y - a.y;
      const suma = a.radio + b.radio;
      const d2 = dx * dx + dy * dy;
      if (d2 >= suma * suma) continue;
      parejas.push(a.id < b.id ? [a.id, b.id] : [b.id, a.id]);
      const d = Math.sqrt(d2);
      const nx = d === 0 ? 1 : dx / d;
      const ny = d === 0 ? 0 : dy / d;
      const ia = 1 / a.masa;
      const ib = 1 / b.masa;
      const acercamiento = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
      if (acercamiento < 0) {
        const j2 = (-2 * acercamiento) / (ia + ib);
        a.vx -= j2 * ia * nx;
        a.vy -= j2 * ia * ny;
        b.vx += j2 * ib * nx;
        b.vy += j2 * ib * ny;
      }
      const k = (suma - d) / (ia + ib);
      a.x -= k * ia * nx;
      a.y -= k * ia * ny;
      b.x += k * ib * nx;
      b.y += k * ib * ny;
    }
  }
  return parejas;
}

/** Parejas que se solapan ahora mismo (para mundos de prueba, que no vienen de un paso). */
export function solapes(cuerpos: readonly Cuerpo[]): [number, number][] {
  const parejas: [number, number][] = [];
  for (let i = 0; i < cuerpos.length; i++) {
    for (let j = i + 1; j < cuerpos.length; j++) {
      const a = cuerpos[i] as Cuerpo;
      const b = cuerpos[j] as Cuerpo;
      const dx = b.x - a.x;
      const dy = b.y - a.y;
      const suma = a.radio + b.radio;
      if (dx * dx + dy * dy < suma * suma) parejas.push(a.id < b.id ? [a.id, b.id] : [b.id, a.id]);
    }
  }
  return parejas;
}
