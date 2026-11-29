// Entrada del paquete para el navegador: la misma caja de QuickJS que en Node.

import { Caja, cargarMotor } from "../caja/caja.ts";
import { ejecutarEscenarios, type ResultadoEscenario } from "./escenarios.ts";

declare global {
  // eslint-disable-next-line no-var
  var paridad: () => Promise<ResultadoEscenario[]>;
}

globalThis.paridad = async () => {
  const motor = await cargarMotor();
  return ejecutarEscenarios((fuente) => {
    const r = Caja.crear(motor, fuente);
    if (!r.ok) throw new Error(r.motivo);
    return r.caja;
  });
};
