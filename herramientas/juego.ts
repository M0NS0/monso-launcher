// npm run juego [-- --salida ruta.html]
// Empaqueta La ley oculta en un solo HTML (sin <html>/<head>/<body>, que pone quien lo publique),
// con todo el código dentro. Por defecto lo deja en dist/la-ley-oculta.html.

import { build } from "esbuild";
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname } from "node:path";

const i = process.argv.indexOf("--salida");
const salida = i >= 0 ? (process.argv[i + 1] as string) : "dist/la-ley-oculta.html";

const r = await build({
  entryPoints: ["src/juego/main.ts"],
  bundle: true,
  format: "iife",
  platform: "browser",
  target: "es2020",
  minify: true,
  write: false,
  logLevel: "warning",
});
const codigo = (r.outputFiles[0] as { text: string }).text.replace(/<\/script/gi, "<\\/script");
const plantilla = readFileSync("src/juego/plantilla.html", "utf8");
if (!plantilla.includes("/*JUEGO*/")) throw new Error("La plantilla no tiene el hueco /*JUEGO*/");
const html = plantilla.replace("/*JUEGO*/", () => codigo);
mkdirSync(dirname(salida), { recursive: true });
writeFileSync(salida, html);
console.log(`${salida}: ${Math.round(html.length / 1024)} KB`);
