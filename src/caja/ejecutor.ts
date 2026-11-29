// Lo que el resto del sistema sabe de una regla: se le pasa el mundo (en JSON) y una semilla,
// y devuelve su salida o por qué falló. Hay dos implementaciones: la caja de QuickJS (la de
// verdad, aislada y con límites) y la directa (solo para la prueba de paridad dentro de QuickJS).

export type Fallo = "lanza" | "presupuesto" | "memoria" | "salida";

export type Ejecucion =
  | { ok: true; salida: unknown; coste: number }
  | { ok: false; fallo: Fallo; mensaje: string; coste: number };

export interface Ejecutor {
  ejecutar(entrada: string, semilla: number): Ejecucion;
  liberar(): void;
}
