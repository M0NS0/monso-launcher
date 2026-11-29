// El preludio se evalúa en la caja antes que la regla y deja un mundo sin salida y sin memoria:
// - Math.random pasa a ser azar con semilla (sfc32), que se vuelve a sembrar en cada llamada.
// - Se quitan el reloj (Date), eval y lo que depende del recolector de basura.
// - Se congela todo lo alcanzable, también los prototipos escondidos (iteradores, generadores...),
//   para que una regla no pueda guardar nada de una llamada a otra.
// Devuelve { preparar, ejecutar }, que solo tiene quien evalúa el preludio (el anfitrión).
// ejecutar devuelve la salida en JSON, o "!" seguido del error. Lo que JSON no puede llevar
// (NaN, Infinity, undefined, funciones) se marca como ⟪NaN⟫ para poder decir qué pasó.

export const PRELUDIO = String.raw`(function () {
  "use strict";
  const g = globalThis;
  const imul = Math.imul;
  let a = 0, b = 0, c = 0, d = 0;
  function azar() {
    const t = (((a + b) | 0) + d) | 0;
    d = (d + 1) | 0;
    a = b ^ (b >>> 9);
    b = (c + (c << 3)) | 0;
    c = (c << 21) | (c >>> 11);
    c = (c + t) | 0;
    return (t >>> 0) / 4294967296;
  }
  function sembrar(semilla) {
    let x = semilla | 0;
    function mezcla() {
      x = (x + 0x9e3779b9) | 0;
      let t = x ^ (x >>> 16);
      t = imul(t, 0x21f0aaad);
      t ^= t >>> 15;
      t = imul(t, 0x735a2d97);
      return (t ^ (t >>> 15)) | 0;
    }
    a = mezcla(); b = mezcla(); c = mezcla(); d = mezcla();
    for (let i = 0; i < 12; i++) azar();
  }
  Object.defineProperty(Math, "random", {
    value: function random() { return azar(); },
    writable: false, enumerable: false, configurable: false,
  });
  for (const nombre of ["Date", "eval", "WeakRef", "FinalizationRegistry", "SharedArrayBuffer", "Atomics"]) {
    delete g[nombre];
  }
  // Las propiedades antiguas de RegExp ($1, lastMatch...) guardan la última búsqueda: fuera.
  for (const nombre of ["$1", "$2", "$3", "$4", "$5", "$6", "$7", "$8", "$9", "input", "$_",
                        "lastMatch", "$&", "lastParen", "$+", "leftContext", "$" + String.fromCharCode(96), "rightContext", "$'"]) {
    try { delete RegExp[nombre]; } catch (e) {}
  }

  const visto = new Set();
  const propias = Reflect.ownKeys;
  const descriptor = Object.getOwnPropertyDescriptor;
  const prototipo = Object.getPrototypeOf;
  const congelarUno = Object.freeze;
  function congelar(o) {
    if (o === null || (typeof o !== "object" && typeof o !== "function") || visto.has(o)) return;
    visto.add(o);
    congelarUno(o);
    for (const k of propias(o)) {
      const p = descriptor(o, k);
      if (p === undefined) continue;
      if ("value" in p) congelar(p.value);
      else { congelar(p.get); congelar(p.set); }
    }
    congelar(prototipo(o));
  }
  const escondidos = [
    () => [][Symbol.iterator](),
    () => new Map()[Symbol.iterator](),
    () => new Set()[Symbol.iterator](),
    () => ""[Symbol.iterator](),
    () => "a".matchAll(/a/g),
    () => (function* () {}),
    () => (function* () {})(),
    () => (async function () {}),
    () => (async () => {}),
    () => (async function* () {}),
    () => (async function* () {})(),
    () => Object.getPrototypeOf(Int8Array),
    () => (function () { return arguments; })(),
    () => descriptor(Function.prototype, "caller"),
    () => Promise.resolve(),
  ];
  for (const f of escondidos) { try { congelar(f()); } catch (e) {} }
  congelar(g);

  const aplicar = Reflect.apply;
  const leer = JSON.parse;
  const escribir = JSON.stringify;
  const esLista = Array.isArray;
  const Texto = String;
  const ErrorBase = Error;
  function describir(e) {
    try {
      if (e instanceof ErrorBase) return Texto(e.name) + ": " + Texto(e.message);
      return "lanzó " + Texto(e);
    } catch (x) {
      return "lanzó algo que no se puede mostrar";
    }
  }
  function tipo(v) {
    if (v === null) return "null";
    if (typeof v === "object") return "un objeto";
    return typeof v === "undefined" ? "nada (¿falta el return?)" : typeof v;
  }
  function marcar(k, v) {
    switch (typeof v) {
      case "number": return v === v && v !== 1 / 0 && v !== -1 / 0 ? v : "⟪" + Texto(v) + "⟫";
      case "undefined": return "⟪undefined⟫";
      case "function": return "⟪una función⟫";
      case "symbol": return "⟪un símbolo⟫";
      case "bigint": return "⟪un bigint⟫";
      default: return v;
    }
  }
  return congelarUno({
    preparar(regla) {
      if (typeof regla !== "function") throw new TypeError("la fuente no es una función");
      congelar(regla);
      return regla;
    },
    ejecutar(regla, entrada, semilla) {
      sembrar(semilla);
      const mundo = leer(entrada);
      let salida;
      try { salida = aplicar(regla, undefined, [mundo]); } catch (e) { return "!" + describir(e); }
      if (!esLista(salida)) return "!la regla debe devolver una lista de efectos, y devolvió " + tipo(salida);
      try { return escribir(salida, marcar); } catch (e) { return "!" + describir(e); }
    },
  });
})()`;
