// La ley oculta v0: el laboratorio, el editor de bloques y el juez.
// Todo corre en el navegador sin IA ni servidor: la ley oculta y la del jugador son leyes de
// bloques, las ejecuta el intérprete y el comparador da el veredicto.

import { comparar, type Comparacion } from "../banco/comparador.ts";
import { describirMundo } from "../banco/describir.ts";
import { conChoques, generarMundo } from "../banco/generador.ts";
import { compilarLey } from "../bloques/compilar.ts";
import { interpreteDe } from "../bloques/interprete.ts";
import { numerosDeLey, validarLey, type LeyDeBloques } from "../bloques/lenguaje.ts";
import { describirLey } from "../bloques/texto.ts";
import { COLORES, LABORATORIO, acotar, type Color, type Cuerpo, type Mundo, type PropiedadNumerica } from "../mundo/esquema.ts";
import { avanzar, type Regla } from "../mundo/simulacion.ts";
import { crearAzar } from "../util/azar.ts";
import { $, campoNumero, el, formatear } from "./dom.ts";
import { pintarEditor, reglaChoqueNueva, reglaCuerpoNueva } from "./editor.ts";
import { LEYES_OCULTAS, leyDelDia, type LeyOculta } from "./leyes.ts";
import { aMundo, ajustarTamano, cuerpoEn, dibujar, type Vista } from "./lienzo.ts";

const TICK_MS = LABORATORIO.dt * 1000;
const CASOS = 300;

interface Progreso {
  hipotesis: LeyDeBloques;
  comprobaciones: number[];
  resuelta: boolean;
}

// --------------------------------------------------------------------------- estado

const hoy = leyDelDia(new Date());
let numero = hoy.numero;
let oculta: LeyOculta = hoy.oculta;
let real: Regla[] = [];
let progreso: Progreso = { hipotesis: { reglas: [] }, comprobaciones: [], resuelta: false };

let inicio: Mundo = { tick: 0, siguienteId: 1, cuerpos: [], choques: [] };
let actual: Mundo = inicio;
let corriendo = false;
let acumulado = 0;
let ultimo = 0;
let arrastrando: number | null = null;
let caso: { anterior: Mundo; texto: string } | null = null;
let ultimaComparacion: Comparacion | null = null;
const vista: Vista = { seleccionado: null, marcados: new Set(), trazas: new Map() };

const lienzo = $<HTMLCanvasElement>("lienzo");

function clonar<T>(v: T): T {
  return JSON.parse(JSON.stringify(v)) as T;
}

function mundoInicial(n: number): Mundo {
  const base = generarMundo(crearAzar(9000 + n), { cuerpos: 9 });
  const cuerpos = base.cuerpos.map((c, i) => ({ ...c, color: COLORES[i % COLORES.length] as Color, vx: c.vx / 2, vy: c.vy / 2 }));
  return conChoques({ ...base, tick: 0, cuerpos });
}

// --------------------------------------------------------------------------- guardado

const clave = (n: number) => `la-ley-oculta:v1:${n}`;

function cargarProgreso(n: number): Progreso {
  try {
    const texto = localStorage.getItem(clave(n));
    if (texto) {
      const p = JSON.parse(texto) as Progreso;
      if (validarLey(p.hipotesis) === null) return p;
    }
  } catch {
    // Sin almacenamiento: se juega igual.
  }
  return { hipotesis: { reglas: [] }, comprobaciones: [], resuelta: false };
}

function guardar(): void {
  try {
    localStorage.setItem(clave(numero), JSON.stringify(progreso));
  } catch {
    // Sin almacenamiento: se juega igual.
  }
}

// --------------------------------------------------------------------------- simulación

function aInicio(): void {
  inicio = conChoques(inicio);
  actual = clonar(inicio);
  vista.trazas.clear();
  corriendo = false;
  pintarMandos();
}

function pasoSimulacion(): void {
  actual = avanzar(actual, real, 0).mundo;
  const vivos = new Set<number>();
  for (const c of actual.cuerpos) {
    vivos.add(c.id);
    const traza = vista.trazas.get(c.id) ?? [];
    traza.push([c.x, c.y]);
    if (traza.length > 70) traza.shift();
    vista.trazas.set(c.id, traza);
  }
  for (const id of vista.trazas.keys()) if (!vivos.has(id)) vista.trazas.delete(id);
}

function bucle(ahora: number): void {
  if (corriendo) {
    acumulado += Math.min(ahora - ultimo, 250);
    let pasos = 0;
    while (acumulado >= TICK_MS && pasos < 5) {
      pasoSimulacion();
      acumulado -= TICK_MS;
      pasos++;
    }
  }
  ultimo = ahora;
  ajustarTamano(lienzo);
  dibujar(lienzo, actual, vista);
  $("tick").textContent = String(actual.tick);
  pintarLectura();
  requestAnimationFrame(bucle);
}

function pintarMandos(): void {
  const play = $<HTMLButtonElement>("play");
  play.textContent = corriendo ? "Pausar" : actual.tick === inicio.tick ? "Probar" : "Seguir";
  play.setAttribute("aria-pressed", String(corriendo));
  $<HTMLButtonElement>("paso").disabled = corriendo;
  lienzo.setAttribute("aria-label", `Laboratorio con ${actual.cuerpos.length} cuerpos, tick ${actual.tick}`);
}

// --------------------------------------------------------------------------- ficha del cuerpo

const CAMPOS: [PropiedadNumerica, string][] = [
  ["masa", "Masa"],
  ["radio", "Radio"],
  ["carga", "Carga"],
  ["temperatura", "Temperatura"],
  ["vx", "Velocidad →"],
  ["vy", "Velocidad ↑"],
];

function seleccionar(id: number | null): void {
  vista.seleccionado = id;
  pintarFicha();
}

function pintarFicha(): void {
  const ficha = $("ficha");
  const id = vista.seleccionado;
  const enInicio = inicio.cuerpos.find((c) => c.id === id);
  if (id === null || !enInicio) {
    ficha.replaceChildren(
      el("p", { class: "ficha-vacia", text: id === null ? "Toca un cuerpo para ver y cambiar sus propiedades, o arrástralo para moverlo." : "Este cuerpo nació durante el experimento: no está en el montaje." }),
      el("p", { id: "lectura", class: "lectura" }),
    );
    return;
  }
  const colores = el("div", { class: "colores", role: "group", "aria-label": "Color" });
  for (const color of COLORES) {
    const b = el("button", { type: "button", class: `color color-${color}`, "aria-pressed": String(enInicio.color === color), "aria-label": color, title: color });
    b.addEventListener("click", () => {
      enInicio.color = color;
      aInicio();
      pintarFicha();
    });
    colores.append(b);
  }
  const campos = el("div", { class: "campos" });
  for (const [p, nombre] of CAMPOS) {
    const [min, max] = LABORATORIO.rangos[p];
    const entrada = campoNumero(`ficha-${p}`, Math.round(enInicio[p] * 100) / 100, (v) => {
      enInicio[p] = acotar(p, v);
      aInicio();
    }, nombre, { min, max });
    campos.append(el("label", { class: "campo", for: `ficha-${p}` }, el("span", { text: nombre }), entrada));
  }
  const quitar = el("button", { type: "button", class: "secundario", text: "Quitar este cuerpo" });
  quitar.addEventListener("click", () => {
    inicio.cuerpos = inicio.cuerpos.filter((c) => c.id !== enInicio.id);
    seleccionar(null);
    aInicio();
  });
  ficha.replaceChildren(
    el("div", { class: "ficha-cabeza" }, el("h3", { text: `Cuerpo ${enInicio.id}` }), colores),
    campos,
    el("p", { id: "lectura", class: "lectura" }),
    quitar,
  );
}

function pintarLectura(): void {
  const lectura = document.getElementById("lectura");
  if (!lectura) return;
  const c = actual.cuerpos.find((x) => x.id === vista.seleccionado);
  if (!c || actual.tick === inicio.tick) {
    lectura.textContent = vista.seleccionado !== null && !c ? "Ya no está en el laboratorio." : "";
    return;
  }
  lectura.textContent = `Ahora: ${c.color}, ${formatear(c.temperatura, 0)} grados, masa ${formatear(c.masa)}, carga ${formatear(c.carga)}, velocidad (${formatear(c.vx, 1)}; ${formatear(c.vy, 1)})`;
}

// --------------------------------------------------------------------------- tu ley y el veredicto

function pintarLey(): void {
  pintarEditor($("reglas"), progreso.hipotesis, guardar);
}

function comprobar(): void {
  const fallo = validarLey(progreso.hipotesis);
  const veredicto = $("veredicto");
  veredicto.hidden = false;
  if (fallo !== null) {
    $("porcentaje").textContent = "—";
    $("diferencia").textContent = `Tu ley no se puede comprobar todavía: ${fallo}.`;
    $("verCaso").hidden = true;
    return;
  }
  const boton = $<HTMLButtonElement>("comprobar");
  boton.disabled = true;
  boton.textContent = "Comprobando en 300 mundos…";
  setTimeout(() => {
    const c = comparar(interpreteDe(progreso.hipotesis), real[0]!.ejecutor, {
      casos: CASOS,
      semilla: numero,
      valores: [...numerosDeLey(progreso.hipotesis), ...numerosDeLey(oculta.ley)],
      nombres: ["tu ley", "la ley real"],
    });
    ultimaComparacion = c;
    const pct = Math.floor((c.coincidencias / c.casos) * 1000) / 10;
    progreso.comprobaciones.push(pct);
    if (c.coincidencias === c.casos) progreso.resuelta = true;
    guardar();
    boton.disabled = false;
    boton.textContent = "Comprobar mi ley";
    pintarVeredicto();
  }, 30);
}

function pintarVeredicto(): void {
  const veredicto = $("veredicto");
  const c = ultimaComparacion;
  const pct = progreso.comprobaciones.at(-1);
  veredicto.hidden = pct === undefined;
  if (pct !== undefined) {
    $("porcentaje").textContent = `${formatear(pct, 1)} %`;
    $("barra").style.setProperty("--avance", `${pct}%`);
    if (progreso.resuelta) {
      $("diferencia").textContent = "Coincide en todos los mundos de prueba.";
    } else if (c?.contraejemplo) {
      $("diferencia").textContent = `Un caso en el que no coinciden: ${c.contraejemplo.diferencia}.`;
    } else {
      $("diferencia").textContent = "Vuelve a comprobar para ver un caso en el que no coinciden.";
    }
    $("verCaso").hidden = progreso.resuelta || !c?.contraejemplo;
  }
  const historial = $("historial");
  historial.replaceChildren(...progreso.comprobaciones.map((p, i) => el("li", { text: `${i + 1}.ª · ${formatear(p, 1)} %` })));
  pintarVictoria();
}

function verCaso(): void {
  const c = ultimaComparacion?.contraejemplo;
  if (!c) return;
  caso = { anterior: caso?.anterior ?? inicio, texto: c.diferencia };
  inicio = clonar(c.caso.mundo);
  vista.marcados = new Set([...c.diferencia.matchAll(/cuerpo (\d+)/g)].map((m) => Number(m[1])));
  seleccionar(null);
  aInicio();
  $("textoCaso").textContent = `Aquí no coinciden: ${c.diferencia}. Montaje: ${describirMundo(c.caso.mundo)}.`;
  $("avisoCaso").hidden = false;
  $("laboratorio").scrollIntoView({ behavior: "smooth", block: "start" });
}

function salirDelCaso(): void {
  if (!caso) return;
  inicio = caso.anterior;
  caso = null;
  vista.marcados.clear();
  $("avisoCaso").hidden = true;
  seleccionar(null);
  aInicio();
}

function textoCompartir(): string {
  const serie = progreso.comprobaciones.map((p) => `${formatear(p, 1)} %`).join(" → ");
  const n = progreso.comprobaciones.length;
  return `La ley oculta n.º ${numero}\n${serie}\nDescubierta en ${n} ${n === 1 ? "comprobación" : "comprobaciones"}`;
}

function pintarVictoria(): void {
  const victoria = $("victoria");
  victoria.hidden = !progreso.resuelta;
  if (!progreso.resuelta) return;
  const n = progreso.comprobaciones.length;
  $("resumenVictoria").textContent = `Descubierta en ${n} ${n === 1 ? "comprobación" : "comprobaciones"}.`;
  $("leyReal").replaceChildren(...describirLey(oculta.ley).map((t) => el("li", { text: t })));
  $<HTMLTextAreaElement>("compartir").value = textoCompartir();
  $("codigo").textContent = compilarLey(progreso.hipotesis);
}

async function copiar(): Promise<void> {
  const area = $<HTMLTextAreaElement>("compartir");
  const aviso = $("copiado");
  try {
    await navigator.clipboard.writeText(area.value);
    aviso.textContent = "Copiado.";
  } catch {
    area.focus();
    area.select();
    aviso.textContent = "Selecciona el texto y cópialo.";
  }
}

// --------------------------------------------------------------------------- cambiar de ley

function cargarLey(n: number): void {
  const total = LEYES_OCULTAS.length;
  numero = n;
  oculta = LEYES_OCULTAS[(((n - 1) % total) + total) % total] as LeyOculta;
  real = [{ nombre: "la ley oculta", ejecutor: interpreteDe(oculta.ley) }];
  progreso = cargarProgreso(n);
  ultimaComparacion = null;
  caso = null;
  vista.marcados.clear();
  $("avisoCaso").hidden = true;
  inicio = mundoInicial(n);
  seleccionar(null);
  aInicio();
  $("numero").textContent = String(n);
  $("modo").textContent = n === hoy.numero ? "La de hoy" : n < hoy.numero ? "De otro día" : "Para practicar";
  $("pista").textContent = oculta.pista;
  $<HTMLButtonElement>("anterior").disabled = n <= 1;
  pintarLey();
  pintarVeredicto();
}

// --------------------------------------------------------------------------- arranque

function enlazar(): void {
  $("play").addEventListener("click", () => {
    corriendo = !corriendo;
    acumulado = 0;
    pintarMandos();
  });
  $("paso").addEventListener("click", () => {
    pasoSimulacion();
    pintarMandos();
  });
  $("reiniciar").addEventListener("click", aInicio);
  $("anadir").addEventListener("click", () => {
    if (inicio.cuerpos.length >= LABORATORIO.maxCuerpos) return;
    const id = inicio.siguienteId;
    const k = inicio.cuerpos.length;
    const nuevo: Cuerpo = {
      id,
      x: 50 + ((k * 7) % 30) - 15,
      y: 50 + ((k * 11) % 30) - 15,
      vx: 0,
      vy: 0,
      masa: 1,
      radio: 2,
      color: "azul",
      carga: 0,
      temperatura: 20,
    };
    inicio.cuerpos.push(nuevo);
    inicio.siguienteId = id + 1;
    aInicio();
    seleccionar(id);
  });
  $("inicial").addEventListener("click", () => {
    inicio = mundoInicial(numero);
    seleccionar(null);
    aInicio();
  });
  $("vaciar").addEventListener("click", () => {
    inicio.cuerpos = [];
    seleccionar(null);
    aInicio();
  });
  $("nuevaCuerpo").addEventListener("click", () => {
    progreso.hipotesis.reglas.push(reglaCuerpoNueva());
    guardar();
    pintarLey();
  });
  $("nuevaChoque").addEventListener("click", () => {
    progreso.hipotesis.reglas.push(reglaChoqueNueva());
    guardar();
    pintarLey();
  });
  $("comprobar").addEventListener("click", comprobar);
  $("verCaso").addEventListener("click", verCaso);
  $("volverCaso").addEventListener("click", salirDelCaso);
  $("copiar").addEventListener("click", () => void copiar());
  $("anterior").addEventListener("click", () => cargarLey(numero - 1));
  $("siguiente").addEventListener("click", () => cargarLey(numero + 1));

  lienzo.addEventListener("pointerdown", (e) => {
    const [x, y] = aMundo(lienzo, e.clientX, e.clientY);
    const id = cuerpoEn(actual, x, y);
    seleccionar(id);
    if (id !== null && inicio.cuerpos.some((c) => c.id === id)) {
      arrastrando = id;
      lienzo.setPointerCapture(e.pointerId);
    }
  });
  lienzo.addEventListener("pointermove", (e) => {
    if (arrastrando === null) return;
    const c = inicio.cuerpos.find((x) => x.id === arrastrando);
    if (!c) return;
    const [x, y] = aMundo(lienzo, e.clientX, e.clientY);
    c.x = Math.min(LABORATORIO.ancho - c.radio, Math.max(c.radio, x));
    c.y = Math.min(LABORATORIO.alto - c.radio, Math.max(c.radio, y));
    aInicio();
  });
  const soltar = () => {
    arrastrando = null;
  };
  lienzo.addEventListener("pointerup", soltar);
  lienzo.addEventListener("pointercancel", soltar);
}

const fecha = new Intl.DateTimeFormat("es", { day: "numeric", month: "long" }).format(new Date());
$("fecha").textContent = fecha;
enlazar();
cargarLey(numero);
requestAnimationFrame(bucle);
