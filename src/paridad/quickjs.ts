// Entrada del paquete que corre dentro de QuickJS: todo el motor (física, efectos, generador)
// ejecutado por un motor de JavaScript distinto de V8.

import { crearEjecutorDirecto } from "../caja/directo.ts";
import { ejecutarEscenarios } from "./escenarios.ts";

declare global {
  // eslint-disable-next-line no-var
  var paridadQuickJS: () => string;
}

globalThis.paridadQuickJS = () => JSON.stringify(ejecutarEscenarios(crearEjecutorDirecto));
