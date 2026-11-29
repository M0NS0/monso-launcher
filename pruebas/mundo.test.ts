import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { calcularDesenlace, validarEfectos } from "../src/mundo/efectos.ts";
import { LABORATORIO, nuevoCuerpo, type Cuerpo, type Mundo } from "../src/mundo/esquema.ts";
import { paso } from "../src/mundo/fisica.ts";
import { instantanea } from "../src/mundo/simulacion.ts";

const base = { vx: 0, vy: 0, masa: 1, radio: 1, color: "azul" as const, carga: 0, temperatura: 20 };
const cuerpo = (id: number, extra: Partial<Cuerpo> = {}): Cuerpo => ({ ...nuevoCuerpo(id, { ...base, x: 50, y: 50 }), ...extra });
const mundo = (...cuerpos: Cuerpo[]): Mundo => ({ tick: 0, siguienteId: 100, cuerpos, choques: [] });

describe("los efectos", () => {
  const foto = instantanea(mundo(cuerpo(1), cuerpo(2, { x: 10 })));
  const motivo = (salida: unknown) => {
    const v = validarEfectos(salida, foto);
    return v.ok ? null : v.motivo;
  };

  it("acepta los cuatro tipos y completa lo que falta", () => {
    const v = validarEfectos(
      [
        { tipo: "acelerar", id: 1, ay: -9.8 },
        { tipo: "fijar", id: 2, propiedad: "color", valor: "rojo" },
        { tipo: "eliminar", id: 2 },
        { tipo: "crear", cuerpo: { x: 5, y: 5, color: "verde" } },
      ],
      foto,
    );
    assert.equal(v.ok, true);
    assert.deepEqual(v.ok && v.efectos[0], { tipo: "acelerar", id: 1, ax: 0, ay: -9.8 });
    assert.equal(v.ok && v.efectos[3]?.tipo === "crear" && v.efectos[3].cuerpo.masa, 1);
  });

  it("explica cada error de forma concreta", () => {
    assert.match(motivo({}) as string, /lista de efectos/);
    assert.match(motivo([{ tipo: "empujar", id: 1 }]) as string, /tipo desconocido "empujar"/);
    assert.match(motivo([{ tipo: "acelerar", id: 9, ax: 1 }]) as string, /ningún cuerpo con id 9/);
    assert.match(motivo([{ tipo: "acelerar", id: 1, az: 1 }]) as string, /no tiene el campo "az"/);
    assert.match(motivo([{ tipo: "acelerar", id: 1, ax: "⟪NaN⟫" }]) as string, /ax = NaN \(¿una división entre cero\?\)/);
    assert.match(motivo([{ tipo: "acelerar", id: 1, ay: "⟪undefined⟫" }]) as string, /¿una propiedad que no existe\?/);
    assert.match(motivo([{ tipo: "fijar", id: 1, propiedad: "color", valor: "morado" }]) as string, /el color "morado" no existe/);
    assert.match(motivo([{ tipo: "fijar", id: 1, propiedad: "id", valor: 3 }]) as string, /no se puede fijar la propiedad "id"/);
    assert.match(motivo([{ tipo: "crear", cuerpo: { x: 1 } }]) as string, /necesita y/);
    assert.match(motivo([{ tipo: "crear", cuerpo: { x: 1, y: 1, id: 4 } }]) as string, /el id lo pone el mundo/);
    assert.match(motivo([1, 2, { tipo: "eliminar" }]) as string, /^Efecto 1:/);
  });

  it("suma aceleraciones, gana el último fijar y lleva los valores a su rango", () => {
    const v = validarEfectos(
      [
        { tipo: "acelerar", id: 1, ax: 600 },
        { tipo: "acelerar", id: 1, ax: 600 },
        { tipo: "fijar", id: 1, propiedad: "temperatura", valor: 5000 },
        { tipo: "fijar", id: 1, propiedad: "color", valor: "rojo" },
        { tipo: "fijar", id: 1, propiedad: "color", valor: "verde" },
      ],
      foto,
    );
    assert.ok(v.ok);
    const d = calcularDesenlace(v.efectos, foto).cuerpos[0];
    assert.equal(d?.ax, LABORATORIO.maxAceleracion);
    assert.equal(d?.cuerpo.temperatura, 1000);
    assert.equal(d?.cuerpo.color, "verde");
  });

  it("no crea más cuerpos de los que caben", () => {
    const lleno = instantanea(mundo(...Array.from({ length: LABORATORIO.maxCuerpos - 1 }, (_, i) => cuerpo(i + 1))));
    const crear = Array.from({ length: 5 }, () => ({ tipo: "crear", cuerpo: { x: 1, y: 1 } }));
    const v = validarEfectos(crear, lleno);
    assert.ok(v.ok);
    assert.equal(calcularDesenlace(v.efectos, lleno).creados.length, 1);
  });
});

describe("la física", () => {
  const avanza = (m: Mundo) => paso(m, calcularDesenlace([], instantanea(m)));

  it("mueve por inercia", () => {
    const m = avanza(mundo(cuerpo(1, { vx: 10 })));
    assert.equal(m.cuerpos[0]?.x, 50 + 10 * LABORATORIO.dt);
    assert.equal(m.tick, 1);
  });

  it("rebota en las paredes", () => {
    const m = avanza(mundo(cuerpo(1, { x: 1, vx: -10 })));
    assert.equal(m.cuerpos[0]?.x, 1);
    assert.equal(m.cuerpos[0]?.vx, 10);
  });

  it("en un choque elástico conserva el momento y la energía", () => {
    const antes = mundo(cuerpo(1, { x: 49, vx: 10, masa: 2 }), cuerpo(2, { x: 50.6, vx: -5, masa: 3 }));
    const despues = avanza(antes);
    const momento = (m: Mundo) => m.cuerpos.reduce((s, c) => s + c.masa * c.vx, 0);
    const energia = (m: Mundo) => m.cuerpos.reduce((s, c) => s + 0.5 * c.masa * (c.vx * c.vx + c.vy * c.vy), 0);
    assert.ok(Math.abs(momento(antes) - momento(despues)) < 1e-9);
    assert.ok(Math.abs(energia(antes) - energia(despues)) < 1e-9);
    assert.deepEqual(despues.choques, [[1, 2]]);
  });

  it("las reglas ven los choques del paso anterior como eventos", () => {
    const despues = avanza(mundo(cuerpo(1, { x: 49 }), cuerpo(2, { x: 50.5 })));
    assert.deepEqual(instantanea(despues).eventos, [{ tipo: "choque", a: 1, b: 2 }]);
  });
});
