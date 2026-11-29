// Catálogo del banco: diez leyes escritas a mano. Cada una tiene su enunciado (la frase que, en el
// hito 3, el compilador tendrá que convertir en código), la regla de referencia, versiones
// equivalentes escritas de otra manera (el comparador tiene que aceptarlas) y sabotajes sutiles
// (el banco tiene que detectarlos todos). Los sabotajes imitan errores reales: un signo, un > por
// un >=, un caso olvidado, una división entre cero, un bucle que no termina.

export interface Sabotaje {
  descripcion: string;
  fuente: string;
}

export interface Ley {
  id: string;
  enunciado: string;
  referencia: string;
  equivalentes: string[];
  sabotajes: Sabotaje[];
}

export const LEYES: Ley[] = [
  {
    id: "gravedad-por-color",
    enunciado: "Los cuerpos rojos caen hacia arriba y todos los demás caen hacia abajo, con una gravedad de 9,8.",
    referencia: `function (mundo) {
  return mundo.cuerpos.map((c) => ({ tipo: "acelerar", id: c.id, ax: 0, ay: c.color === "rojo" ? 9.8 : -9.8 }));
}`,
    equivalentes: [
      `(m) => {
  const efectos = [];
  for (const c of m.cuerpos) {
    const mitad = c.color !== "rojo" ? -4.9 : 4.9;
    efectos.push({ tipo: "acelerar", id: c.id, ay: mitad }, { tipo: "acelerar", id: c.id, ay: mitad });
  }
  return efectos;
}`,
    ],
    sabotajes: [
      {
        descripcion: "el signo al revés",
        fuente: `function (mundo) {
  return mundo.cuerpos.map((c) => ({ tipo: "acelerar", id: c.id, ay: c.color === "rojo" ? -9.8 : 9.8 }));
}`,
      },
      {
        descripcion: "el color mal escrito («roja»)",
        fuente: `function (mundo) {
  return mundo.cuerpos.map((c) => ({ tipo: "acelerar", id: c.id, ay: c.color === "roja" ? 9.8 : -9.8 }));
}`,
      },
    ],
  },
  {
    id: "flotacion-por-calor",
    enunciado: "Todo cae con gravedad 9,8, pero cada grado de temperatura empuja hacia arriba 0,02.",
    referencia: `function (mundo) {
  return mundo.cuerpos.map((c) => ({ tipo: "acelerar", id: c.id, ay: -9.8 + 0.02 * c.temperatura }));
}`,
    equivalentes: [
      `(m) => m.cuerpos.map((c) => ({ tipo: "acelerar", id: c.id, ax: 0, ay: (c.temperatura * 2 - 980) / 100 }))`,
    ],
    sabotajes: [
      {
        descripcion: "un cero de más en el coeficiente",
        fuente: `function (mundo) {
  return mundo.cuerpos.map((c) => ({ tipo: "acelerar", id: c.id, ay: -9.8 + 0.002 * c.temperatura }));
}`,
      },
      {
        descripcion: "se olvida de los cuerpos de menos de 100 grados",
        fuente: `function (mundo) {
  return mundo.cuerpos.map((c) => ({
    tipo: "acelerar", id: c.id, ay: c.temperatura < 100 ? -9.8 : -9.8 + 0.02 * c.temperatura,
  }));
}`,
      },
    ],
  },
  {
    id: "cargas",
    enunciado:
      "Las cargas opuestas se atraen y las iguales se repelen, con una fuerza de 50 · q1 · q2 / d², que acelera a cada cuerpo según su masa.",
    referencia: `function (mundo) {
  const efectos = [];
  const cs = mundo.cuerpos;
  for (let i = 0; i < cs.length; i++) {
    for (let j = i + 1; j < cs.length; j++) {
      const a = cs[i], b = cs[j];
      if (a.carga === 0 || b.carga === 0) continue;
      const dx = b.x - a.x, dy = b.y - a.y;
      const d2 = dx * dx + dy * dy;
      if (d2 < 1e-6) continue;
      const d = Math.sqrt(d2);
      const f = (50 * a.carga * b.carga) / d2; // positiva: se repelen
      const ux = dx / d, uy = dy / d;
      efectos.push({ tipo: "acelerar", id: a.id, ax: (-f * ux) / a.masa, ay: (-f * uy) / a.masa });
      efectos.push({ tipo: "acelerar", id: b.id, ax: (f * ux) / b.masa, ay: (f * uy) / b.masa });
    }
  }
  return efectos;
}`,
    equivalentes: [
      `(m) => {
  const res = [];
  for (const a of m.cuerpos) {
    let ax = 0, ay = 0;
    for (const b of m.cuerpos) {
      if (a === b || a.carga === 0 || b.carga === 0) continue;
      const dx = a.x - b.x, dy = a.y - b.y, d2 = dx * dx + dy * dy;
      if (d2 < 1e-6) continue;
      const k = (50 * a.carga * b.carga) / (d2 * Math.sqrt(d2) * a.masa);
      ax += k * dx;
      ay += k * dy;
    }
    res.push({ tipo: "acelerar", id: a.id, ax, ay });
  }
  return res;
}`,
    ],
    sabotajes: [
      {
        descripcion: "las iguales se atraen (signo al revés)",
        fuente: `function (mundo) {
  const efectos = [];
  const cs = mundo.cuerpos;
  for (let i = 0; i < cs.length; i++) {
    for (let j = i + 1; j < cs.length; j++) {
      const a = cs[i], b = cs[j];
      if (a.carga === 0 || b.carga === 0) continue;
      const dx = b.x - a.x, dy = b.y - a.y;
      const d2 = dx * dx + dy * dy;
      if (d2 < 1e-6) continue;
      const d = Math.sqrt(d2);
      const f = (-50 * a.carga * b.carga) / d2;
      efectos.push({ tipo: "acelerar", id: a.id, ax: (-f * dx) / d / a.masa, ay: (-f * dy) / d / a.masa });
      efectos.push({ tipo: "acelerar", id: b.id, ax: (f * dx) / d / b.masa, ay: (f * dy) / d / b.masa });
    }
  }
  return efectos;
}`,
      },
      {
        descripcion: "divide entre d en vez de entre d²",
        fuente: `function (mundo) {
  const efectos = [];
  const cs = mundo.cuerpos;
  for (let i = 0; i < cs.length; i++) {
    for (let j = i + 1; j < cs.length; j++) {
      const a = cs[i], b = cs[j];
      if (a.carga === 0 || b.carga === 0) continue;
      const dx = b.x - a.x, dy = b.y - a.y;
      const d2 = dx * dx + dy * dy;
      if (d2 < 1e-6) continue;
      const d = Math.sqrt(d2);
      const f = (50 * a.carga * b.carga) / d;
      efectos.push({ tipo: "acelerar", id: a.id, ax: (-f * dx) / d / a.masa, ay: (-f * dy) / d / a.masa });
      efectos.push({ tipo: "acelerar", id: b.id, ax: (f * dx) / d / b.masa, ay: (f * dy) / d / b.masa });
    }
  }
  return efectos;
}`,
      },
    ],
  },
  {
    id: "color-por-choque",
    enunciado: "Cuando dos cuerpos chocan, el más frío toma el color del más caliente. Si están igual de calientes, no cambia nada.",
    referencia: `function (mundo) {
  const porId = {};
  for (const c of mundo.cuerpos) porId[c.id] = c;
  const efectos = [];
  for (const e of mundo.eventos) {
    if (e.tipo !== "choque") continue;
    const a = porId[e.a], b = porId[e.b];
    if (a.temperatura === b.temperatura) continue;
    const frio = a.temperatura < b.temperatura ? a : b;
    const caliente = frio === a ? b : a;
    efectos.push({ tipo: "fijar", id: frio.id, propiedad: "color", valor: caliente.color });
  }
  return efectos;
}`,
    equivalentes: [
      `(m) => {
  const porId = new Map(m.cuerpos.map((c) => [c.id, c]));
  return m.eventos
    .filter((e) => e.tipo === "choque")
    .map((e) => [porId.get(e.a), porId.get(e.b)])
    .filter(([a, b]) => a.temperatura !== b.temperatura)
    .map(([a, b]) => (a.temperatura > b.temperatura ? [b, a] : [a, b]))
    .map(([frio, caliente]) => ({ tipo: "fijar", id: frio.id, propiedad: "color", valor: caliente.color }));
}`,
    ],
    sabotajes: [
      {
        descripcion: "al revés: el caliente toma el color del frío",
        fuente: `function (mundo) {
  const porId = {};
  for (const c of mundo.cuerpos) porId[c.id] = c;
  const efectos = [];
  for (const e of mundo.eventos) {
    const a = porId[e.a], b = porId[e.b];
    if (a.temperatura === b.temperatura) continue;
    const frio = a.temperatura < b.temperatura ? a : b;
    const caliente = frio === a ? b : a;
    efectos.push({ tipo: "fijar", id: caliente.id, propiedad: "color", valor: frio.color });
  }
  return efectos;
}`,
      },
      {
        descripcion: "con empate de temperatura también cambia el color",
        fuente: `function (mundo) {
  const porId = {};
  for (const c of mundo.cuerpos) porId[c.id] = c;
  const efectos = [];
  for (const e of mundo.eventos) {
    const a = porId[e.a], b = porId[e.b];
    const frio = a.temperatura < b.temperatura ? a : b;
    const caliente = frio === a ? b : a;
    efectos.push({ tipo: "fijar", id: frio.id, propiedad: "color", valor: caliente.color });
  }
  return efectos;
}`,
      },
    ],
  },
  {
    id: "nacimientos",
    enunciado: "Cuando chocan dos cuerpos verdes, nace un cuerpo amarillo pequeño (radio 0,5 y masa 0,5) en el punto medio entre los dos.",
    referencia: `function (mundo) {
  const porId = new Map(mundo.cuerpos.map((c) => [c.id, c]));
  const efectos = [];
  for (const e of mundo.eventos) {
    const a = porId.get(e.a), b = porId.get(e.b);
    if (a.color === "verde" && b.color === "verde") {
      efectos.push({ tipo: "crear", cuerpo: { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, color: "amarillo", radio: 0.5, masa: 0.5 } });
    }
  }
  return efectos;
}`,
    equivalentes: [
      `(m) => {
  const verde = new Set(m.cuerpos.filter((c) => c.color === "verde").map((c) => c.id));
  const c = (id) => m.cuerpos.find((x) => x.id === id);
  const efectos = [];
  for (const { a, b } of m.eventos) {
    if (!verde.has(a) || !verde.has(b)) continue;
    const ca = c(a), cb = c(b);
    efectos.push({ tipo: "crear", cuerpo: { masa: 0.5, radio: 0.5, color: "amarillo", y: ca.y + (cb.y - ca.y) / 2, x: ca.x + (cb.x - ca.x) / 2 } });
  }
  return efectos;
}`,
    ],
    sabotajes: [
      {
        descripcion: "basta con que uno sea verde",
        fuente: `function (mundo) {
  const porId = new Map(mundo.cuerpos.map((c) => [c.id, c]));
  const efectos = [];
  for (const e of mundo.eventos) {
    const a = porId.get(e.a), b = porId.get(e.b);
    if (a.color === "verde" || b.color === "verde") {
      efectos.push({ tipo: "crear", cuerpo: { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, color: "amarillo", radio: 0.5, masa: 0.5 } });
    }
  }
  return efectos;
}`,
      },
      {
        descripcion: "nace en el sitio del primero, no en el punto medio",
        fuente: `function (mundo) {
  const porId = new Map(mundo.cuerpos.map((c) => [c.id, c]));
  const efectos = [];
  for (const e of mundo.eventos) {
    const a = porId.get(e.a), b = porId.get(e.b);
    if (a.color === "verde" && b.color === "verde") {
      efectos.push({ tipo: "crear", cuerpo: { x: a.x, y: a.y, color: "amarillo", radio: 0.5, masa: 0.5 } });
    }
  }
  return efectos;
}`,
      },
    ],
  },
  {
    id: "enfriamiento-amarillo",
    enunciado: "Los cuerpos amarillos se enfrían 5 grados en cada tick y desaparecen cuando llegan a cero grados.",
    referencia: `function (mundo) {
  const efectos = [];
  for (const c of mundo.cuerpos) {
    if (c.color !== "amarillo") continue;
    if (c.temperatura <= 0) efectos.push({ tipo: "eliminar", id: c.id });
    else efectos.push({ tipo: "fijar", id: c.id, propiedad: "temperatura", valor: Math.max(0, c.temperatura - 5) });
  }
  return efectos;
}`,
    equivalentes: [
      // Sin Math.max: el mundo ya no deja bajar de 0. Y como nunca hay menos de 0, <= 0 es === 0.
      `(m) => m.cuerpos
  .filter((c) => c.color === "amarillo")
  .map((c) => (c.temperatura === 0
    ? { tipo: "eliminar", id: c.id }
    : { tipo: "fijar", id: c.id, propiedad: "temperatura", valor: c.temperatura - 5 }))`,
    ],
    sabotajes: [
      {
        descripcion: "desaparecen por debajo de cero, que nunca pasa",
        fuente: `function (mundo) {
  const efectos = [];
  for (const c of mundo.cuerpos) {
    if (c.color !== "amarillo") continue;
    if (c.temperatura < 0) efectos.push({ tipo: "eliminar", id: c.id });
    else efectos.push({ tipo: "fijar", id: c.id, propiedad: "temperatura", valor: Math.max(0, c.temperatura - 5) });
  }
  return efectos;
}`,
      },
      {
        descripcion: "se aplica a todos los colores",
        fuente: `function (mundo) {
  const efectos = [];
  for (const c of mundo.cuerpos) {
    if (c.temperatura <= 0) efectos.push({ tipo: "eliminar", id: c.id });
    else efectos.push({ tipo: "fijar", id: c.id, propiedad: "temperatura", valor: Math.max(0, c.temperatura - 5) });
  }
  return efectos;
}`,
      },
    ],
  },
  {
    id: "atraccion-de-los-pesados",
    enunciado: "Cada cuerpo con masa de 50 o más atrae hacia él a todos los demás con una aceleración de 2 · masa / d².",
    referencia: `function (mundo) {
  const efectos = [];
  for (const p of mundo.cuerpos) {
    if (p.masa < 50) continue;
    for (const c of mundo.cuerpos) {
      if (c.id === p.id) continue;
      const dx = p.x - c.x, dy = p.y - c.y;
      const d2 = dx * dx + dy * dy;
      if (d2 < 1e-6) continue;
      const d = Math.sqrt(d2);
      const a = (2 * p.masa) / d2;
      efectos.push({ tipo: "acelerar", id: c.id, ax: (a * dx) / d, ay: (a * dy) / d });
    }
  }
  return efectos;
}`,
    equivalentes: [
      `(m) => {
  const pesados = m.cuerpos.filter((c) => c.masa >= 50);
  return m.cuerpos.map((c) => {
    let ax = 0, ay = 0;
    for (const p of pesados) {
      if (p === c) continue;
      const dx = p.x - c.x, dy = p.y - c.y, d2 = dx * dx + dy * dy;
      if (d2 < 1e-6) continue;
      const k = (2 * p.masa) / (d2 * Math.sqrt(d2));
      ax += k * dx;
      ay += k * dy;
    }
    return { tipo: "acelerar", id: c.id, ax, ay };
  });
}`,
    ],
    sabotajes: [
      {
        descripcion: "solo cuentan los de más de 50 (se deja fuera el 50 exacto)",
        fuente: `function (mundo) {
  const efectos = [];
  for (const p of mundo.cuerpos) {
    if (p.masa <= 50) continue;
    for (const c of mundo.cuerpos) {
      if (c.id === p.id) continue;
      const dx = p.x - c.x, dy = p.y - c.y;
      const d2 = dx * dx + dy * dy;
      if (d2 < 1e-6) continue;
      const d = Math.sqrt(d2);
      const a = (2 * p.masa) / d2;
      efectos.push({ tipo: "acelerar", id: c.id, ax: (a * dx) / d, ay: (a * dy) / d });
    }
  }
  return efectos;
}`,
      },
      {
        descripcion: "el pesado se atrae a sí mismo (división entre cero)",
        fuente: `function (mundo) {
  const efectos = [];
  for (const p of mundo.cuerpos) {
    if (p.masa < 50) continue;
    for (const c of mundo.cuerpos) {
      const dx = p.x - c.x, dy = p.y - c.y;
      const d2 = dx * dx + dy * dy;
      const d = Math.sqrt(d2);
      const a = (2 * p.masa) / d2;
      efectos.push({ tipo: "acelerar", id: c.id, ax: (a * dx) / d, ay: (a * dy) / d });
    }
  }
  return efectos;
}`,
      },
    ],
  },
  {
    id: "alternancia-de-color",
    enunciado: "Cada 10 ticks (en el 0, el 10, el 20...), los cuerpos azules se vuelven verdes y los verdes, azules.",
    referencia: `function (mundo) {
  if (mundo.tick % 10 !== 0) return [];
  const efectos = [];
  for (const c of mundo.cuerpos) {
    if (c.color === "azul") efectos.push({ tipo: "fijar", id: c.id, propiedad: "color", valor: "verde" });
    else if (c.color === "verde") efectos.push({ tipo: "fijar", id: c.id, propiedad: "color", valor: "azul" });
  }
  return efectos;
}`,
    equivalentes: [
      `(m) => {
  const cambio = { azul: "verde", verde: "azul" };
  if (m.tick % 10) return [];
  return m.cuerpos.filter((c) => c.color in cambio).map((c) => ({ tipo: "fijar", id: c.id, propiedad: "color", valor: cambio[c.color] }));
}`,
    ],
    sabotajes: [
      {
        descripcion: "un tick tarde (el 1, el 11...)",
        fuente: `function (mundo) {
  if (mundo.tick % 10 !== 1) return [];
  const efectos = [];
  for (const c of mundo.cuerpos) {
    if (c.color === "azul") efectos.push({ tipo: "fijar", id: c.id, propiedad: "color", valor: "verde" });
    else if (c.color === "verde") efectos.push({ tipo: "fijar", id: c.id, propiedad: "color", valor: "azul" });
  }
  return efectos;
}`,
      },
      {
        descripcion: "los verdes no vuelven a azul",
        fuente: `function (mundo) {
  if (mundo.tick % 10 !== 0) return [];
  return mundo.cuerpos.filter((c) => c.color === "azul").map((c) => ({ tipo: "fijar", id: c.id, propiedad: "color", valor: "verde" }));
}`,
      },
    ],
  },
  {
    id: "rojo-al-calentarse",
    enunciado: "Los cuerpos que están a 500 grados o más se vuelven rojos.",
    referencia: `(mundo) => mundo.cuerpos
  .filter((c) => c.temperatura >= 500)
  .map((c) => ({ tipo: "fijar", id: c.id, propiedad: "color", valor: "rojo" }))`,
    equivalentes: [
      `function (m) {
  const r = [];
  for (const c of m.cuerpos) if (!(c.temperatura < 500) && c.color !== "rojo") r.push({ tipo: "fijar", id: c.id, propiedad: "color", valor: "rojo" });
  return r;
}`,
    ],
    sabotajes: [
      {
        descripcion: "> en vez de >= (se deja fuera el 500 exacto)",
        fuente: `(mundo) => mundo.cuerpos
  .filter((c) => c.temperatura > 500)
  .map((c) => ({ tipo: "fijar", id: c.id, propiedad: "color", valor: "rojo" }))`,
      },
      {
        descripcion: "se olvida de los amarillos",
        fuente: `(mundo) => mundo.cuerpos
  .filter((c) => c.temperatura >= 500 && c.color !== "amarillo")
  .map((c) => ({ tipo: "fijar", id: c.id, propiedad: "color", valor: "rojo" }))`,
      },
    ],
  },
  {
    id: "rozamiento-de-los-neutros",
    enunciado: "Los cuerpos sin carga pierden un 2 % de su velocidad en cada tick.",
    referencia: `function (mundo) {
  const efectos = [];
  for (const c of mundo.cuerpos) {
    if (c.carga !== 0) continue;
    efectos.push({ tipo: "fijar", id: c.id, propiedad: "vx", valor: c.vx * 0.98 });
    efectos.push({ tipo: "fijar", id: c.id, propiedad: "vy", valor: c.vy * 0.98 });
  }
  return efectos;
}`,
    equivalentes: [
      `(m) => m.cuerpos.flatMap((c) => (c.carga === 0
  ? [{ tipo: "fijar", id: c.id, propiedad: "vy", valor: c.vy - c.vy / 50 },
     { tipo: "fijar", id: c.id, propiedad: "vx", valor: c.vx - c.vx / 50 }]
  : []))`,
    ],
    sabotajes: [
      {
        descripcion: "frena también los de carga negativa",
        fuente: `function (mundo) {
  const efectos = [];
  for (const c of mundo.cuerpos) {
    if (c.carga > 0) continue;
    efectos.push({ tipo: "fijar", id: c.id, propiedad: "vx", valor: c.vx * 0.98 });
    efectos.push({ tipo: "fijar", id: c.id, propiedad: "vy", valor: c.vy * 0.98 });
  }
  return efectos;
}`,
      },
      {
        descripcion: "un bucle que no termina si no hay ningún cuerpo neutro",
        fuente: `function (mundo) {
  const neutros = mundo.cuerpos.filter((c) => c.carga === 0);
  let reparto = 1;
  while (reparto * neutros.length < 1) reparto++;
  const efectos = [];
  for (const c of neutros) {
    efectos.push({ tipo: "fijar", id: c.id, propiedad: "vx", valor: c.vx * (1 - 0.02 * reparto) });
    efectos.push({ tipo: "fijar", id: c.id, propiedad: "vy", valor: c.vy * (1 - 0.02 * reparto) });
  }
  return efectos;
}`,
      },
    ],
  },
];
