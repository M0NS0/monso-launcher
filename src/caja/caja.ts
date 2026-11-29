// La caja: cada regla corre en su propio runtime de QuickJS compilado a WebAssembly, sin red,
// sin archivos, sin reloj, con tope de cómputo, de memoria y de pila. Es la misma compilación
// en Node y en el navegador, así que una regla da el mismo resultado en los dos.

import {
  newQuickJSWASMModuleFromVariant,
  type QuickJSContext,
  type QuickJSHandle,
  type QuickJSRuntime,
  type QuickJSWASMModule,
} from "quickjs-emscripten-core";
import variante from "@jitl/quickjs-singlefile-browser-release-sync";
import type { Ejecucion, Ejecutor } from "./ejecutor.ts";
import { comprobarFuente } from "./fuente.ts";
import { PRELUDIO } from "./preludio.ts";

export interface LimitesCaja {
  /** Unidades de cómputo por llamada. Una unidad son unas 5000 vueltas de un bucle sencillo; con 100
   *  una regla tiene unos 17 ms por tick. La cuenta es la misma en cualquier máquina. */
  presupuesto: number;
  /** Bytes de memoria del runtime. */
  memoria: number;
  /** Bytes de pila de QuickJS. Tiene que saltar antes que la pila del anfitrión (que cambia de un
   *  navegador a otro): con 128 KB se llega a unas 740 llamadas anidadas y sobra margen. */
  pila: number;
  /** Caracteres de la salida en JSON. */
  maxSalida: number;
}

export const LIMITES: LimitesCaja = {
  presupuesto: 100,
  memoria: 16 * 1024 * 1024,
  pila: 128 * 1024,
  maxSalida: 1024 * 1024,
};

let motor: Promise<QuickJSWASMModule> | undefined;

/** Carga QuickJS una vez; después las cajas se crean al momento. */
export function cargarMotor(): Promise<QuickJSWASMModule> {
  motor ??= newQuickJSWASMModuleFromVariant(variante);
  return motor;
}

export type CreacionCaja = { ok: true; caja: Caja } | { ok: false; motivo: string };

export class Caja implements Ejecutor {
  readonly fuente: string;
  readonly limites: LimitesCaja;
  private readonly motor: QuickJSWASMModule;
  private runtime: QuickJSRuntime | undefined;
  private contexto: QuickJSContext | undefined;
  private ejecutarH: QuickJSHandle | undefined;
  private reglaH: QuickJSHandle | undefined;
  private gasto = 0;
  private tope = 0;

  private constructor(motor: QuickJSWASMModule, fuente: string, limites: LimitesCaja) {
    this.motor = motor;
    this.fuente = fuente;
    this.limites = limites;
  }

  static crear(motor: QuickJSWASMModule, fuente: string, limites: LimitesCaja = LIMITES): CreacionCaja {
    const comprobacion = comprobarFuente(fuente);
    if (!comprobacion.ok) return comprobacion;
    const caja = new Caja(motor, fuente, limites);
    const error = caja.montar();
    if (error !== null) {
      caja.liberar();
      return { ok: false, motivo: error };
    }
    return { ok: true, caja };
  }

  private montar(): string | null {
    const runtime = this.motor.newRuntime();
    runtime.setMemoryLimit(this.limites.memoria);
    runtime.setMaxStackSize(this.limites.pila);
    runtime.setInterruptHandler(() => ++this.gasto > this.tope);
    const ctx = runtime.newContext();
    this.runtime = runtime;
    this.contexto = ctx;

    this.gasto = 0;
    this.tope = 100_000;
    const pre = ctx.evalCode(PRELUDIO, "preludio.js");
    if (pre.error) return `el preludio de la caja falló: ${this.sacarError(pre.error)}`;
    this.ejecutarH = ctx.getProp(pre.value, "ejecutar");
    const prepararH = ctx.getProp(pre.value, "preparar");
    pre.value.dispose();

    this.gasto = 0;
    this.tope = this.limites.presupuesto;
    const f = ctx.evalCode("(" + this.fuente + "\n)", "regla.js");
    if (f.error) {
      prepararH.dispose();
      return `la regla no se pudo cargar: ${this.sacarError(f.error)}`;
    }
    const p = ctx.callFunction(prepararH, ctx.undefined, f.value);
    f.value.dispose();
    prepararH.dispose();
    if (p.error) return `la regla no se pudo preparar: ${this.sacarError(p.error)}`;
    this.reglaH = p.value;
    return null;
  }

  private sacarError(h: QuickJSHandle): string {
    const e = (this.contexto as QuickJSContext).dump(h) as unknown;
    h.dispose();
    if (typeof e === "object" && e !== null && "message" in e) {
      const { name, message } = e as { name?: unknown; message?: unknown };
      return name ? `${String(name)}: ${String(message)}` : String(message);
    }
    return String(e);
  }

  /** Tras un corte (cómputo o memoria) el runtime se rehace entero, por si quedó a medias. */
  private remontar(): void {
    this.liberar();
    const error = this.montar();
    if (error !== null) throw new Error(`No se pudo rehacer la caja: ${error}`);
  }

  ejecutar(entrada: string, semilla: number): Ejecucion {
    const ctx = this.contexto as QuickJSContext;
    this.gasto = 0;
    this.tope = this.limites.presupuesto;
    const e = ctx.newString(entrada);
    const s = ctx.newNumber(semilla >>> 0);
    let r: ReturnType<QuickJSContext["callFunction"]>;
    try {
      r = ctx.callFunction(this.ejecutarH as QuickJSHandle, ctx.undefined, this.reglaH as QuickJSHandle, e, s);
    } catch (error) {
      // No debería pasar (la pila de QuickJS salta antes), pero si revienta el anfitrión, la caja se
      // rehace desde cero: el runtime viejo se abandona, porque puede haber quedado a medias.
      this.runtime = this.contexto = this.ejecutarH = this.reglaH = undefined;
      const fallo = this.montar();
      if (fallo !== null) throw new Error(`No se pudo rehacer la caja: ${fallo}`);
      return { ok: false, fallo: "lanza", mensaje: `el anfitrión se quedó sin pila (${String(error)})`, coste: this.gasto };
    }
    e.dispose();
    s.dispose();
    const coste = this.gasto;

    if (r.error) {
      const mensaje = this.sacarError(r.error);
      this.remontar();
      if (/interrupted/i.test(mensaje)) return this.cortePorComputo(coste);
      if (/out of memory/i.test(mensaje)) return this.cortePorMemoria(coste);
      return { ok: false, fallo: "lanza", mensaje, coste };
    }
    const texto = ctx.getString(r.value);
    r.value.dispose();
    if (texto.startsWith("!")) {
      const mensaje = texto.slice(1);
      if (/out of memory/i.test(mensaje)) {
        this.remontar();
        return this.cortePorMemoria(coste);
      }
      return { ok: false, fallo: "lanza", mensaje, coste };
    }
    if (texto.length > this.limites.maxSalida) {
      return {
        ok: false,
        fallo: "salida",
        mensaje: `devolvió ${texto.length} caracteres de efectos; el máximo es ${this.limites.maxSalida}`,
        coste,
      };
    }
    return { ok: true, salida: JSON.parse(texto) as unknown, coste };
  }

  private cortePorComputo(coste: number): Ejecucion {
    return { ok: false, fallo: "presupuesto", mensaje: `se pasó del tope de cómputo (${this.limites.presupuesto} unidades)`, coste };
  }

  private cortePorMemoria(coste: number): Ejecucion {
    const mb = Math.round(this.limites.memoria / (1024 * 1024));
    return { ok: false, fallo: "memoria", mensaje: `se pasó de la memoria permitida (${mb} MB)`, coste };
  }

  liberar(): void {
    this.reglaH?.dispose();
    this.ejecutarH?.dispose();
    this.contexto?.dispose();
    this.runtime?.dispose();
    this.reglaH = this.ejecutarH = undefined;
    this.contexto = undefined;
    this.runtime = undefined;
  }
}

/** Atajo: carga el motor si hace falta y crea la caja; si la fuente no vale, lanza. */
export async function cajaDe(fuente: string, limites: LimitesCaja = LIMITES): Promise<Caja> {
  const r = Caja.crear(await cargarMotor(), fuente, limites);
  if (!r.ok) throw new Error(r.motivo);
  return r.caja;
}
