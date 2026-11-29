// Dibujo del laboratorio: papel milimetrado de 100 × 100, trazas como en una cámara de niebla,
// halo de temperatura, borde según la masa y el signo de la carga.

import type { Cuerpo, Mundo } from "../mundo/esquema.ts";
import { LABORATORIO } from "../mundo/esquema.ts";

export interface Vista {
  seleccionado: number | null;
  marcados: Set<number>;
  trazas: Map<number, [number, number][]>;
}

const token = (nombre: string): string => getComputedStyle(document.documentElement).getPropertyValue(nombre).trim();

export function ajustarTamano(lienzo: HTMLCanvasElement): void {
  const dpr = window.devicePixelRatio || 1;
  const lado = Math.round(lienzo.clientWidth * dpr);
  if (lienzo.width !== lado || lienzo.height !== lado) {
    lienzo.width = lado;
    lienzo.height = lado;
  }
}

/** Píxeles del lienzo por unidad del mundo. */
const escala = (lienzo: HTMLCanvasElement): number => lienzo.width / LABORATORIO.ancho;

export function aMundo(lienzo: HTMLCanvasElement, clienteX: number, clienteY: number): [number, number] {
  const r = lienzo.getBoundingClientRect();
  const x = ((clienteX - r.left) / r.width) * LABORATORIO.ancho;
  const y = LABORATORIO.alto - ((clienteY - r.top) / r.height) * LABORATORIO.alto;
  return [x, y];
}

export function cuerpoEn(mundo: Mundo, x: number, y: number): number | null {
  for (let i = mundo.cuerpos.length - 1; i >= 0; i--) {
    const c = mundo.cuerpos[i] as Cuerpo;
    const holgura = Math.max(c.radio, 2.5);
    if ((c.x - x) * (c.x - x) + (c.y - y) * (c.y - y) <= holgura * holgura) return c.id;
  }
  return null;
}

export function dibujar(lienzo: HTMLCanvasElement, mundo: Mundo, vista: Vista): void {
  const ctx = lienzo.getContext("2d");
  if (!ctx) return;
  const s = escala(lienzo);
  const dpr = window.devicePixelRatio || 1;
  const t = {
    papel: token("--papel-placa"),
    rejilla: token("--rejilla"),
    fuerte: token("--rejilla-fuerte"),
    apagado: token("--apagado"),
    tinta: token("--tinta"),
    calor: token("--calor"),
    signo: token("--signo"),
    acento: token("--acento"),
    colores: {
      rojo: token("--cuerpo-rojo"),
      azul: token("--cuerpo-azul"),
      verde: token("--cuerpo-verde"),
      amarillo: token("--cuerpo-amarillo"),
    },
  };
  const px = (x: number) => x * s;
  const py = (y: number) => (LABORATORIO.alto - y) * s;

  ctx.fillStyle = t.papel;
  ctx.fillRect(0, 0, lienzo.width, lienzo.height);

  // Rejilla: cada 5 unidades, más marcada cada 10.
  for (let i = 0; i <= 100; i += 5) {
    ctx.strokeStyle = i % 10 === 0 ? t.fuerte : t.rejilla;
    ctx.lineWidth = (i % 10 === 0 ? 1 : 0.6) * dpr;
    ctx.beginPath();
    ctx.moveTo(px(i), 0);
    ctx.lineTo(px(i), lienzo.height);
    ctx.moveTo(0, py(i));
    ctx.lineTo(lienzo.width, py(i));
    ctx.stroke();
  }
  ctx.fillStyle = t.apagado;
  ctx.font = `${10 * dpr}px "IBM Plex Mono", ui-monospace, monospace`;
  ctx.textBaseline = "bottom";
  for (let i = 20; i < 100; i += 20) {
    ctx.fillText(String(i), px(i) + 2 * dpr, lienzo.height - 2 * dpr);
    ctx.fillText(String(i), 2 * dpr, py(i) - 2 * dpr);
  }

  // Trazas.
  for (const c of mundo.cuerpos) {
    const traza = vista.trazas.get(c.id);
    if (!traza || traza.length < 2) continue;
    ctx.strokeStyle = t.colores[c.color];
    ctx.lineWidth = 1.4 * dpr;
    ctx.lineCap = "round";
    for (let k = 1; k < traza.length; k++) {
      const [x0, y0] = traza[k - 1] as [number, number];
      const [x1, y1] = traza[k] as [number, number];
      ctx.globalAlpha = (k / traza.length) * 0.55;
      ctx.beginPath();
      ctx.moveTo(px(x0), py(y0));
      ctx.lineTo(px(x1), py(y1));
      ctx.stroke();
    }
  }
  ctx.globalAlpha = 1;

  for (const c of mundo.cuerpos) {
    const cx = px(c.x);
    const cy = py(c.y);
    const r = c.radio * s;
    if (c.temperatura > 0) {
      const alcance = r + (0.5 + (c.temperatura / 1000) * 2.5) * s;
      const halo = ctx.createRadialGradient(cx, cy, r * 0.8, cx, cy, alcance);
      halo.addColorStop(0, t.calor);
      halo.addColorStop(1, "transparent");
      ctx.globalAlpha = 0.15 + (c.temperatura / 1000) * 0.6;
      ctx.fillStyle = halo;
      ctx.beginPath();
      ctx.arc(cx, cy, alcance, 0, Math.PI * 2);
      ctx.fill();
      ctx.globalAlpha = 1;
    }
    ctx.fillStyle = t.colores[c.color];
    ctx.beginPath();
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = t.tinta;
    ctx.lineWidth = Math.max(dpr, (0.1 + (c.masa / 100) * 0.7) * s);
    ctx.stroke();
    if (c.carga !== 0 && r > 5 * dpr) {
      ctx.fillStyle = t.signo;
      ctx.font = `600 ${Math.round(r * 1.2)}px "IBM Plex Mono", ui-monospace, monospace`;
      ctx.textAlign = "center";
      ctx.textBaseline = "middle";
      ctx.fillText(c.carga > 0 ? "+" : "−", cx, cy + r * 0.05);
      ctx.textAlign = "start";
    }
    if (vista.seleccionado === c.id || vista.marcados.has(c.id)) {
      ctx.strokeStyle = vista.marcados.has(c.id) ? t.calor : t.acento;
      ctx.lineWidth = 2 * dpr;
      ctx.setLineDash([4 * dpr, 3 * dpr]);
      ctx.beginPath();
      ctx.arc(cx, cy, r + 1.2 * s, 0, Math.PI * 2);
      ctx.stroke();
      ctx.setLineDash([]);
    }
  }
}
