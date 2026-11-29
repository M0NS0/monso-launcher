// npm run paridad
// Hito 1: la misma simulación tiene que dar la misma huella, bit a bit, en tres sitios:
//   1. Node (V8), con la caja de QuickJS.
//   2. Chromium (V8 del navegador), con la misma caja empaquetada para la web.
//   3. QuickJS haciendo de anfitrión: todo el motor ejecutado por un motor de JavaScript distinto.
// El 3 es el que de verdad prueba que la física no depende del motor (Node y Chromium son los dos V8).

import { build } from "esbuild";
import { chromium } from "playwright";
import { newQuickJSWASMModuleFromVariant } from "quickjs-emscripten-core";
import variante from "@jitl/quickjs-singlefile-browser-release-sync";
import { Caja, cargarMotor } from "../src/caja/caja.ts";
import { ejecutarEscenarios, type ResultadoEscenario } from "../src/paridad/escenarios.ts";

async function empaquetar(entrada: string, platform: "browser" | "neutral"): Promise<string> {
  const r = await build({
    entryPoints: [entrada],
    bundle: true,
    format: "iife",
    platform,
    target: "es2020",
    write: false,
    logLevel: "silent",
  });
  return (r.outputFiles[0] as { text: string }).text;
}

async function enNode(): Promise<ResultadoEscenario[]> {
  const motor = await cargarMotor();
  return ejecutarEscenarios((fuente) => {
    const r = Caja.crear(motor, fuente);
    if (!r.ok) throw new Error(r.motivo);
    return r.caja;
  });
}

async function enChromium(paquete: string): Promise<ResultadoEscenario[]> {
  const navegador = await chromium.launch();
  try {
    const pagina = await navegador.newPage();
    const errores: string[] = [];
    pagina.on("pageerror", (e) => errores.push(String(e)));
    await pagina.setContent('<!doctype html><meta charset="utf-8"><title>paridad</title>');
    await pagina.addScriptTag({ content: paquete });
    if (errores.length > 0) throw new Error(errores.join("\n"));
    return await pagina.evaluate(() => globalThis.paridad());
  } finally {
    await navegador.close();
  }
}

async function enQuickJS(paquete: string): Promise<ResultadoEscenario[]> {
  const motor = await newQuickJSWASMModuleFromVariant(variante);
  const runtime = motor.newRuntime();
  runtime.setMemoryLimit(512 * 1024 * 1024);
  runtime.setMaxStackSize(0);
  const ctx = runtime.newContext();
  try {
    const carga = ctx.evalCode(paquete, "paquete.js");
    if (carga.error) throw new Error(JSON.stringify(ctx.dump(carga.error)));
    carga.value.dispose();
    const r = ctx.evalCode("paridadQuickJS()", "paridad.js");
    if (r.error) throw new Error(JSON.stringify(ctx.dump(r.error)));
    const texto = ctx.getString(r.value);
    r.value.dispose();
    return JSON.parse(texto) as ResultadoEscenario[];
  } finally {
    ctx.dispose();
    runtime.dispose();
  }
}

async function medir<T>(f: () => Promise<T>): Promise<[T, number]> {
  const inicio = performance.now();
  const r = await f();
  return [r, performance.now() - inicio];
}

const [paqueteWeb, paqueteQuickJS] = await Promise.all([
  empaquetar("src/paridad/navegador.ts", "browser"),
  empaquetar("src/paridad/quickjs.ts", "neutral"),
]);
const [node, msNode] = await medir(enNode);
const [web, msWeb] = await medir(() => enChromium(paqueteWeb));
const [qjs, msQjs] = await medir(() => enQuickJS(paqueteQuickJS));

let todo = true;
console.log("escenario              huella (Node)       Chromium  QuickJS  cuerpos al final");
for (let i = 0; i < node.length; i++) {
  const n = node[i] as ResultadoEscenario;
  const w = web[i];
  const q = qjs[i];
  const igualWeb = w?.huella === n.huella;
  const igualQjs = q?.huella === n.huella;
  todo &&= igualWeb && igualQjs && n.incidencias === 0;
  const marca = (ok: boolean) => (ok ? "   ✓    " : "   ✗    ");
  const extra = n.incidencias > 0 ? `  (${n.incidencias} incidencias)` : "";
  console.log(`${n.nombre.padEnd(22)} ${n.huella}  ${marca(igualWeb)}  ${marca(igualQjs)} ${n.cuerposAlFinal}${extra}`);
  if (!igualWeb) console.log(`   Chromium: ${w?.huella}`);
  if (!igualQjs) console.log(`   QuickJS:  ${q?.huella}`);
}
const s = (ms: number) => `${(ms / 1000).toFixed(1)} s`;
console.log(`\nTiempo: Node ${s(msNode)} · Chromium ${s(msWeb)} · QuickJS de anfitrión ${s(msQjs)}`);
console.log(`Paquete web: ${Math.round(paqueteWeb.length / 1024)} KB`);
console.log(todo ? "\n✓ Las tres huellas coinciden en todos los escenarios." : "\n✗ Hay diferencias.");
process.exit(todo ? 0 : 1);
