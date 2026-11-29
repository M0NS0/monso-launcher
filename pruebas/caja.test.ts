import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { Caja, cajaDe, cargarMotor } from "../src/caja/caja.ts";

const entrada = JSON.stringify({ tick: 3, ancho: 100, alto: 100, dt: 0.05, cuerpos: [{ id: 1 }], eventos: [] });

async function tresVeces(fuente: string, semilla = 7): Promise<string[]> {
  const caja = await cajaDe(fuente);
  try {
    return [1, 2, 3].map(() => {
      const r = caja.ejecutar(entrada, semilla);
      return r.ok ? JSON.stringify(r.salida) : `${r.fallo}: ${r.mensaje}`;
    });
  } finally {
    caja.liberar();
  }
}

describe("la caja", () => {
  it("ejecuta una regla y devuelve sus efectos", async () => {
    const [r] = await tresVeces(`(m) => [{ tipo: "acelerar", id: 1, ay: m.tick * 2 }]`);
    assert.equal(r, '[{"tipo":"acelerar","id":1,"ay":6}]');
  });

  it("da azar repetible: la misma semilla, el mismo número; otra semilla, otro", async () => {
    const caja = await cajaDe(`() => [Math.random(), Math.random()]`);
    const a = caja.ejecutar(entrada, 1);
    const b = caja.ejecutar(entrada, 1);
    const c = caja.ejecutar(entrada, 2);
    caja.liberar();
    assert.ok(a.ok && b.ok && c.ok);
    assert.deepEqual(a.salida, b.salida);
    assert.notDeepEqual(a.salida, c.salida);
  });

  it("corta un bucle infinito y sigue funcionando después", async () => {
    const caja = await cajaDe(`(m) => { if (m.tick === 3) while (true) {} return []; }`);
    const r = caja.ejecutar(entrada, 1);
    assert.equal(r.ok, false);
    assert.equal(!r.ok && r.fallo, "presupuesto");
    const otra = caja.ejecutar(entrada.replace('"tick":3', '"tick":4'), 1);
    assert.deepEqual(otra, { ok: true, salida: [], coste: otra.coste });
    caja.liberar();
  });

  it("corta a quien se come la memoria", async () => {
    const [r] = await tresVeces(`() => { const a = []; for (;;) a.push(new Array(1e5).fill(1)); }`);
    assert.match(r as string, /^memoria:/);
  });

  it("corta la recursión infinita dentro de QuickJS, sin tumbar al anfitrión", async () => {
    const [r] = await tresVeces(`function f() { return f() + 1; }`);
    assert.match(r as string, /^lanza: InternalError: stack overflow/);
  });

  it("no ve nada de fuera: ni red, ni proceso, ni reloj, ni eval", async () => {
    const [r] = await tresVeces(
      `() => [[typeof process, typeof require, typeof fetch, typeof Date, typeof eval, typeof WeakRef, typeof setTimeout].join()]`,
    );
    assert.equal(r, '["undefined,undefined,undefined,undefined,undefined,undefined,undefined"]');
  });

  // Cada intento trata de contar cuántas veces se ha ejecutado. Si la caja es pura, siempre ve 0.
  const intentos: Record<string, string> = {
    "una variable global": `(m) => { try { globalThis.n = (globalThis.n || 0) + 1; } catch (e) {} return [globalThis.n || 0]; }`,
    "una global sin declarar (modo no estricto)": `function (m) { try { contador = (typeof contador === "number" ? contador : 0) + 1; } catch (e) {} return [typeof contador === "number" ? contador : 0]; }`,
    "una propiedad de Math": `(m) => { try { Math.n = (Math.n || 0) + 1; } catch (e) {} return [Math.n || 0]; }`,
    "el prototipo de Array": `(m) => { try { Array.prototype.n = ([].n || 0) + 1; } catch (e) {} return [[].n || 0]; }`,
    "el prototipo de Object": `(m) => { try { Object.prototype.n = ({}.n || 0) + 1; } catch (e) {} return [{}.n || 0]; }`,
    "el prototipo escondido de los iteradores": `(m) => { const p = Object.getPrototypeOf([][Symbol.iterator]()); try { p.n = (p.n || 0) + 1; } catch (e) {} return [p.n || 0]; }`,
    "el prototipo de las funciones generadoras": `(m) => { const p = Object.getPrototypeOf(function* () {}); try { p.n = (p.n || 0) + 1; } catch (e) {} return [p.n || 0]; }`,
    "una propiedad de la propia regla": `function regla(m) { try { regla.n = (regla.n || 0) + 1; } catch (e) {} return [regla.n || 0]; }`,
    "las propiedades antiguas de RegExp": `(m) => { const antes = RegExp.$1; /(\\d+)/.exec("x" + (m.tick + 7)); return [Number(antes) || 0]; }`,
    "cambiar Math.random": `(m) => { try { Math.random = () => 0.5; } catch (e) {} return [Math.random() === 0.5 ? 1 : 0]; }`,
  };
  for (const [nombre, fuente] of Object.entries(intentos)) {
    it(`no deja guardar nada entre llamadas: ${nombre}`, async () => {
      assert.deepEqual(await tresVeces(fuente), ["[0]", "[0]", "[0]"]);
    });
  }

  const rechazos: Record<string, string> = {
    "una función que devuelve la regla (cierre con estado)": `(() => { let n = 0; return () => [n++]; })()`,
    "código después de la función": `function () { return []; }); globalThis.x = 1; (function () {}`,
    "una secuencia": `(m) => [], 1`,
    "una sentencia": `let x = 1`,
    "async": `async (m) => []`,
    "un generador": `function* (m) { yield 1; }`,
    "código que no se entiende": `function (m) { return [ }`,
  };
  for (const [nombre, fuente] of Object.entries(rechazos)) {
    it(`rechaza la fuente: ${nombre}`, async () => {
      const r = Caja.crear(await cargarMotor(), fuente);
      assert.equal(r.ok, false);
    });
  }

  it("acepta comentarios antes y después de la función", async () => {
    const r = Caja.crear(await cargarMotor(), `// gravedad\n(m) => [] // fin`);
    assert.equal(r.ok, true);
    if (r.ok) r.caja.liberar();
  });

  it("marca lo que JSON no puede llevar, para poder explicarlo", async () => {
    const [r] = await tresVeces(`() => [{ ax: 0 / 0, ay: undefined, f: () => 1 }]`);
    assert.equal(r, '[{"ax":"⟪NaN⟫","ay":"⟪undefined⟫","f":"⟪una función⟫"}]');
  });

  it("explica que falta el return", async () => {
    const [r] = await tresVeces(`(m) => { [1]; }`);
    assert.match(r as string, /falta el return/);
  });

  it("rechaza una salida demasiado grande", async () => {
    const [r] = await tresVeces(`() => Array.from({ length: 120000 }, () => "xxxxxxxxxx")`);
    assert.match(r as string, /^salida:/);
  });
});
