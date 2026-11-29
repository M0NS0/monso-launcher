// npm run juego && npm run juego:probar
// Juega una partida de La ley oculta en Chromium, en tamaño de móvil y de escritorio, como la
// vería alguien en la página publicada: experimenta, escribe una ley casi buena, mira el
// contraejemplo, la corrige y gana. Sale con error si algo no cuadra.

import { readFileSync } from "node:fs";
import { chromium } from "playwright";

const archivo = process.argv[2] ?? "dist/la-ley-oculta.html";
const html = `<!doctype html><html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"></head><body>${readFileSync(archivo, "utf8")}</body></html>`;

const fallos: string[] = [];
const comprobar = (ok: boolean, que: string) => {
  if (!ok) fallos.push(que);
};

const navegador = await chromium.launch();
for (const [nombre, tamano, tema] of [
  ["móvil", { width: 390, height: 844 }, "light"],
  ["escritorio", { width: 1280, height: 900 }, "dark"],
] as const) {
  const pagina = await navegador.newPage({ viewport: tamano, colorScheme: tema });
  pagina.on("pageerror", (e) => fallos.push(`${nombre}: ${String(e)}`));
  await pagina.setContent(html, { waitUntil: "load" });

  comprobar(!(await pagina.isVisible("#avisoCaso")), `${nombre}: el aviso del caso se ve al empezar`);
  comprobar(!(await pagina.isVisible("#veredicto")), `${nombre}: el veredicto se ve al empezar`);
  comprobar(!(await pagina.isVisible("#victoria")), `${nombre}: la victoria se ve al empezar`);

  await pagina.click("#play");
  await pagina.waitForTimeout(1200);
  comprobar(Number(await pagina.textContent("#tick")) > 5, `${nombre}: la simulación no avanza`);

  // Ley n.º 2: lo que llega a 500 grados se vuelve rojo. Primero, con > en vez de ≥.
  await pagina.click("#siguiente");
  await pagina.click("#nuevaCuerpo");
  await pagina.selectOption("#r0c0p", "temperatura");
  await pagina.selectOption("#r0c0o", ">");
  await pagina.fill("#r0c0v", "500");
  await pagina.selectOption("#r0av", "colorear");
  await pagina.selectOption("#r0ac", "rojo");
  await pagina.click("#comprobar");
  await pagina.waitForSelector("#comprobar:not([disabled])");
  const casi = await pagina.textContent("#porcentaje");
  comprobar(casi !== "100 %", `${nombre}: una ley casi buena sale al 100 %`);
  await pagina.click("#verCaso");
  const caso = (await pagina.textContent("#textoCaso")) ?? "";
  comprobar(caso.includes("500 grados"), `${nombre}: el contraejemplo no es el de los 500 grados (${caso})`);
  await pagina.click("#volverCaso");

  await pagina.selectOption("#r0c0o", ">=");
  await pagina.click("#comprobar");
  await pagina.waitForSelector("#comprobar:not([disabled])");
  comprobar((await pagina.textContent("#porcentaje")) === "100 %", `${nombre}: la ley correcta no sale al 100 %`);
  comprobar(await pagina.isVisible("#victoria"), `${nombre}: no aparece la victoria`);

  const desborde = await pagina.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  comprobar(desborde <= 0, `${nombre}: la página se sale ${desborde} px por el lado`);
  console.log(`${nombre}: ${casi} → 100 %, contraejemplo «${caso.slice(0, 70)}…»`);
  await pagina.close();
}
await navegador.close();

if (fallos.length > 0) {
  console.log(`\n✗ ${fallos.join("\n✗ ")}`);
  process.exit(1);
}
console.log("\n✓ Partida completa en móvil y en escritorio, sin errores.");
