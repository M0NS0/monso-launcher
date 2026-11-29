// Texto canónico (claves ordenadas) y huella, para comparar estados y resultados entre motores.
// JSON.stringify escribe los números igual en todos los motores (el más corto que vuelve al mismo
// número), así que el mismo estado da el mismo texto en Node, en el navegador y en QuickJS.

export function canonico(valor: unknown): string {
  if (valor === null || typeof valor !== "object") return JSON.stringify(valor) ?? "null";
  if (Array.isArray(valor)) return "[" + valor.map(canonico).join(",") + "]";
  const objeto = valor as Record<string, unknown>;
  const partes: string[] = [];
  for (const clave of Object.keys(objeto).sort()) {
    if (objeto[clave] === undefined) continue;
    partes.push(JSON.stringify(clave) + ":" + canonico(objeto[clave]));
  }
  return "{" + partes.join(",") + "}";
}

/** Huella de 64 bits (cyrb53 en dos mitades), en hexadecimal. No es criptográfica. */
export function huella(texto: string, semilla = 0): string {
  let h1 = 0xdeadbeef ^ semilla;
  let h2 = 0x41c6ce57 ^ semilla;
  for (let i = 0; i < texto.length; i++) {
    const ch = texto.charCodeAt(i);
    h1 = Math.imul(h1 ^ ch, 2654435761);
    h2 = Math.imul(h2 ^ ch, 1597334677);
  }
  h1 = Math.imul(h1 ^ (h1 >>> 16), 2246822507);
  h1 ^= Math.imul(h2 ^ (h2 >>> 13), 3266489909);
  h2 = Math.imul(h2 ^ (h2 >>> 16), 2246822507);
  h2 ^= Math.imul(h1 ^ (h1 >>> 13), 3266489909);
  return (h2 >>> 0).toString(16).padStart(8, "0") + (h1 >>> 0).toString(16).padStart(8, "0");
}
