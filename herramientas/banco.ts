// npm run banco [-- --casos 400 --semilla 1]
// Pasa el catálogo por el banco y cuenta el resultado. Sale con error si algo no está bien.

import { cargarMotor } from "../src/caja/caja.ts";
import { aceptado, detectado, ejecutarBanco } from "../src/banco/banco.ts";
import { describirMundo } from "../src/banco/describir.ts";
import type { Comparacion } from "../src/banco/comparador.ts";

const argumento = (nombre: string, porDefecto: number): number => {
  const i = process.argv.indexOf(`--${nombre}`);
  return i >= 0 ? Number(process.argv[i + 1]) : porDefecto;
};

const casos = argumento("casos", 400);
const semilla = argumento("semilla", 1);
const r = ejecutarBanco(await cargarMotor(), { casos, semilla });

const bien = (ok: boolean) => (ok ? "✓" : "✗");
const porcentaje = (c: Comparacion) => `${(Math.floor(c.acuerdo * 1000) / 10).toString().replace(".", ",")} %`;

for (const { ley, referencia, equivalentes, sabotajes } of r.leyes) {
  console.log(`\n${ley.id}: ${ley.enunciado}`);
  const limpia = referencia.hallazgos.length === 0;
  console.log(`  ${bien(limpia)} referencia: ${limpia ? `sin problemas en ${referencia.casos} casos (coste máximo ${referencia.costeMaximo})` : ""}`);
  for (const h of referencia.hallazgos) {
    console.log(`      ${h.tipo}: ${h.mensaje}`);
    if (h.caso) console.log(`      caso: ${describirMundo(h.caso.mundo)}`);
  }
  equivalentes.forEach((c, i) => {
    console.log(`  ${bien(aceptado(c))} equivalente ${i + 1}: coincide en el ${porcentaje(c)} de ${c.casos} casos`);
    if (!aceptado(c) && c.contraejemplo) {
      console.log(`      ${c.contraejemplo.diferencia}`);
      console.log(`      caso: ${describirMundo(c.contraejemplo.caso.mundo)}`);
    }
  });
  sabotajes.forEach((c, i) => {
    const s = ley.sabotajes[i];
    const fallos = c.fallosB > 0 ? `, falla en ${c.fallosB}${c.cortada ? " (se dejó de probar)" : ""}` : "";
    console.log(`  ${bien(detectado(c))} sabotaje «${s?.descripcion}»: coincide en el ${porcentaje(c)}${fallos}`);
    if (c.contraejemplo) {
      console.log(`      ${c.contraejemplo.diferencia}`);
      console.log(`      caso: ${describirMundo(c.contraejemplo.caso.mundo)}`);
    }
  });
}

const todo = r.referenciasLimpias === r.leyes.length && r.equivalentesAceptados === r.equivalentes && r.sabotajesDetectados === r.sabotajes;
console.log(
  `\n${bien(todo)} ${r.referenciasLimpias}/${r.leyes.length} referencias limpias · ` +
    `${r.equivalentesAceptados}/${r.equivalentes} equivalentes aceptados · ` +
    `${r.sabotajesDetectados}/${r.sabotajes} sabotajes detectados · ${(r.ms / 1000).toFixed(1)} s`,
);
process.exit(todo ? 0 : 1);
