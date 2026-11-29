// Ayudas mínimas para crear elementos sin framework.

type Hijo = Node | string | null | undefined | false;

export function el<K extends keyof HTMLElementTagNameMap>(
  etiqueta: K,
  atributos: Record<string, string | number | boolean | undefined> = {},
  ...hijos: Hijo[]
): HTMLElementTagNameMap[K] {
  const e = document.createElement(etiqueta);
  for (const [k, v] of Object.entries(atributos)) {
    if (v === undefined || v === false) continue;
    if (k === "class") e.className = String(v);
    else if (k === "text") e.textContent = String(v);
    else e.setAttribute(k, v === true ? "" : String(v));
  }
  for (const h of hijos) if (h !== null && h !== undefined && h !== false) e.append(h);
  return e;
}

export function $<T extends HTMLElement = HTMLElement>(id: string): T {
  const e = document.getElementById(id);
  if (!e) throw new Error(`Falta #${id}`);
  return e as T;
}

/** Un desplegable con opciones [valor, texto]. */
export function desplegable(id: string, opciones: readonly (readonly [string, string])[], valor: string, alCambiar: (v: string) => void, etiqueta: string): HTMLSelectElement {
  const s = el("select", { id, "aria-label": etiqueta, class: "pieza" });
  for (const [v, t] of opciones) s.append(el("option", { value: v, text: t, selected: v === valor }));
  s.addEventListener("change", () => alCambiar(s.value));
  return s;
}

/** Un campo numérico que avisa solo con números válidos. */
export function campoNumero(id: string, valor: number, alCambiar: (v: number) => void, etiqueta: string, extra: Record<string, string | number> = {}): HTMLInputElement {
  const i = el("input", { id, type: "number", step: "any", inputmode: "decimal", value: String(valor), "aria-label": etiqueta, class: "pieza numero", ...extra });
  i.addEventListener("input", () => {
    const v = i.valueAsNumber;
    if (Number.isFinite(v)) alCambiar(v);
  });
  return i;
}

export function formatear(v: number, decimales = 2): string {
  const f = 10 ** decimales;
  return String(Math.round(v * f) / f).replace(".", ",").replace("-", "−");
}
