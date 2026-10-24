#!/usr/bin/env python3
"""Banco de pruebas del cerebro local de Monso (Gemma 4 con LiteRT-LM, sin internet ni IA de pago).

Usa las mismas instrucciones y herramientas que la app (app/src/main/assets/cerebro) y comprueba,
para cada orden en español de casos.json, qué herramienta elige el modelo, con qué datos y qué
contesta después. Con pantallas.json prueba el agente que usa otras apps: ve una pantalla y elige
el siguiente paso.

Uso:
  python3 tools/cerebro/banco.py --modelo gemma-4-E2B-it.litertlm --salida cerebro-out
  [--solo id1,id2] [--parte 1/2] [--sin-restringir] [--pensar] [--sin-pantallas] [--sin-casos]
  python3 tools/cerebro/banco.py --juntar dir1 dir2 … --salida cerebro-out   (une partes hechas en paralelo)

Escribe <salida>/informe.md (para leer) y <salida>/resultados-*.json (todo el detalle).
"""
import argparse
import json
import statistics
import sys
import time
import traceback
import unicodedata
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[2]
ACTIVOS = RAIZ / "app/src/main/assets/cerebro"
AQUI = Path(__file__).resolve().parent


def normalizar(texto) -> str:
    t = unicodedata.normalize("NFD", str(texto).lower())
    return "".join(c for c in t if unicodedata.category(c) != "Mn")


def lrt():
    """LiteRT-LM solo hace falta para probar; para juntar informes no."""
    import litert_lm
    return litert_lm


def herramienta(spec):
    """Una herramienta de la app: el modelo la ve, pero el banco la «ejecuta» con respuestas fijas."""
    class Herramienta(lrt().Tool):
        def get_tool_description(self):
            return {"type": "function", "function": spec}

        def execute(self, param):
            raise RuntimeError("En el banco las herramientas se responden a mano.")

    return Herramienta()


def bloque_contexto(ctx) -> str:
    """El mismo bloque «Contexto» que añade la app delante de cada petición (ver LocalBrain.kt)."""
    lineas = [f"Ahora es {ctx['ahora']}."]
    if ctx.get("espacio"):
        otros = [e for e in ctx.get("espacios", []) if e != ctx["espacio"]]
        lineas.append(f"Espacio de inicio: {ctx['espacio']}" + (f" (hay también {', '.join(otros)})" if otros else "") + ".")
    if ctx.get("evento"):
        lineas.append(f"Próximo evento: {ctx['evento']}.")
    if ctx.get("tiempo"):
        lineas.append(f"Tiempo: {ctx['tiempo']}.")
    if ctx.get("suena"):
        lineas.append(f"Suena: {ctx['suena']}.")
    if ctx.get("app"):
        lineas.append(f"App delante: {ctx['app']}.")
    avisos = ctx.get("avisos") or []
    if avisos:
        lineas.append("Avisos:")
        lineas += avisos
    else:
        lineas.append("Avisos: ninguno.")
    return "Contexto:\n" + "\n".join(lineas)


def fichas(conv) -> int:
    t = conv.token_count
    return t() if callable(t) else t


def peticion(texto: str, ctx) -> str:
    return f"{bloque_contexto(ctx)}\n\nPetición: {texto}" if ctx else texto


# ------------------------------------------------------------------ comprobaciones

def valor_ok(esperado, real) -> bool:
    if isinstance(esperado, bool):
        if isinstance(real, bool):
            return real is esperado
        return normalizar(real) in (("true", "si") if esperado else ("false", "no"))
    if isinstance(esperado, (int, float)):
        try:
            return float(real) == float(esperado)
        except (TypeError, ValueError):
            return False
    if isinstance(esperado, str):
        real_txt = normalizar(" ".join(map(str, real)) if isinstance(real, list) else real)
        for opcion in esperado.split("|"):
            o = opcion.strip()
            if o.lstrip("-").isdigit():
                try:
                    if float(real) == float(o):
                        return True
                except (TypeError, ValueError):
                    pass
            elif normalizar(o) in real_txt:
                return True
        return False
    return esperado == real


def llamada_ok(esperada, llamada) -> tuple[bool, str]:
    nombres = esperada["herramienta"] if isinstance(esperada["herramienta"], list) else [esperada["herramienta"]]
    if llamada["herramienta"] not in nombres:
        return False, f"herramienta {llamada['herramienta']} en vez de {'/'.join(nombres)}"
    fallos = []
    for clave, valor in (esperada.get("args") or {}).items():
        real = llamada["args"].get(clave)
        if real is None:
            # Algunos datos solo aplican a una de las herramientas aceptadas (p. ej. «modo»).
            if len(nombres) > 1 and llamada["herramienta"] != nombres[0]:
                continue
            fallos.append(f"falta {clave}")
        elif not valor_ok(valor, real):
            fallos.append(f"{clave}={real!r} (esperaba {valor!r})")
    return (not fallos), ", ".join(fallos)


def texto_ok(texto: str) -> tuple[bool, str]:
    t = texto.strip()
    if not t:
        return False, "sin respuesta"
    for marca in ("<|", "|>", "call:", "```", "tool_call", "AAAA-MM-DD"):
        if marca in t:
            return False, f"se le escapa «{marca}»"
    if len(t) > 320:
        return False, f"respuesta larga ({len(t)} caracteres)"
    return True, ""


def evaluar_turno(espera, llamadas, texto) -> tuple[bool, str]:
    if "texto" in espera or "pregunta" in espera:
        if llamadas:
            return False, "ha usado " + ", ".join(c["herramienta"] for c in llamadas) + " en vez de contestar"
        ok, por_que = texto_ok(texto)
        if not ok:
            return False, por_que
        if espera.get("pregunta") and "?" not in texto:
            return False, "no pregunta lo que falta"
        if isinstance(espera.get("texto"), str) and not valor_ok(espera["texto"], texto):
            return False, f"no menciona {espera['texto']}"
        return True, ""
    esperadas = espera if isinstance(espera, list) else [espera]
    if not llamadas:
        alternativa = esperadas[0].get("o_texto")
        if alternativa and valor_ok(alternativa, texto):
            return True, "(contesta con el contexto)"
        return False, "no usa ninguna herramienta"
    # Las llamadas esperadas tienen que aparecer en orden (puede haber otras entre medias).
    i = 0
    ultimo = ""
    for llamada in llamadas:
        if i < len(esperadas):
            ok, por_que = llamada_ok(esperadas[i], llamada)
            if ok:
                i += 1
            elif not ultimo:
                ultimo = por_que
    if i < len(esperadas):
        return False, ultimo or "faltan llamadas"
    ok, por_que = texto_ok(texto)
    if not ok:
        return False, "tras la herramienta: " + por_que
    return True, ""


# ------------------------------------------------------------------ ejecución

def enviar(conv, mensaje, resultados, max_rondas=4):
    """Manda un mensaje y responde a las herramientas que pida, hasta que conteste con texto."""
    llamadas, tiempos, rondas = [], [], 0
    t0 = time.time()
    resp = conv.send_message(mensaje)
    tiempos.append(round(time.time() - t0, 2))
    while resp.tool_calls and rondas < max_rondas:
        rondas += 1
        contenido = []
        for c in resp.tool_calls:
            llamadas.append({"herramienta": c.name, "args": dict(c.arguments or {})})
            contenido.append({"type": "tool_response", "name": c.name, "response": {"resultado": resultados.get(c.name, "Hecho.")}})
        t0 = time.time()
        resp = conv.send_message({"role": "tool", "content": contenido})
        tiempos.append(round(time.time() - t0, 2))
    texto = "".join(str(c) for c in resp.contents) if resp.contents else ""
    return llamadas, texto.strip(), tiempos


def crear_conversacion(engine, sistema, herramientas, args, max_salida):
    litert_lm = lrt()
    extra = {}
    if args.restringir:
        extra["constrained_decoding_config"] = litert_lm.ConstrainedDecodingConfig(enable=True)
    if args.pensar:
        extra["thinking_config"] = litert_lm.ThinkingConfig(enable_thinking=True)
    return engine.create_conversation(
        system_message=sistema,
        tools=[herramienta(h) for h in herramientas],
        automatic_tool_calling=False,
        sampler_config=litert_lm.SamplerConfig(top_k=1, top_p=1.0, temperature=0.0),
        max_output_tokens=max_salida,
        **extra,
    )


def probar_casos(engine, args, salida):
    datos = json.loads((AQUI / "casos.json").read_text(encoding="utf-8"))
    sistema = (ACTIVOS / "sistema.txt").read_text(encoding="utf-8").strip()
    herramientas = json.loads((ACTIVOS / "herramientas.json").read_text(encoding="utf-8"))
    ctx_base = datos["contexto"]
    resultados = []
    for i, caso in enumerate(datos["casos"]):
        if args.solo and caso["id"] not in args.solo:
            continue
        if args.parte and i % args.parte[1] != args.parte[0] - 1:
            continue
        print(f"· {caso['id']}", flush=True)
        r = {"id": caso["id"], "turnos": []}
        try:
            t0 = time.time()
            with crear_conversacion(engine, sistema, herramientas, args, 256) as conv:
                for n, turno in enumerate(caso["turnos"]):
                    ctx = turno.get("contexto", ctx_base if n == 0 else None)
                    mensaje = peticion(turno["usuario"], ctx)
                    llamadas, texto, tiempos = enviar(conv, mensaje, turno.get("resultados", {}))
                    ok, por_que = evaluar_turno(turno["espera"], llamadas, texto)
                    print(f"    {'OK ' if ok else 'MAL'} {turno['usuario']!r} → {llamadas} «{texto[:90]}» {por_que} {tiempos}", flush=True)
                    r["turnos"].append({
                        "usuario": turno["usuario"], "ok": ok, "por_que": por_que,
                        "llamadas": llamadas, "texto": texto, "tiempos": tiempos,
                        "fichas": fichas(conv),
                    })
            r["segundos"] = round(time.time() - t0, 1)
        except Exception as e:  # noqa: BLE001 — un caso roto no para el banco
            r["error"] = f"{type(e).__name__}: {e}"
            traceback.print_exc()
        resultados.append(r)
        (salida / "resultados-casos.json").write_text(json.dumps(resultados, ensure_ascii=False, indent=1), encoding="utf-8")
    return resultados


def mensaje_pantalla(caso) -> str:
    pasos = caso.get("pasos") or []
    hechos = "\n".join(f"{i + 1}. {p}" for i, p in enumerate(pasos)) if pasos else "ninguno"
    return f"Tarea: {caso['tarea']}\nPasos hechos:\n{hechos}\nPantalla actual:\n" + "\n".join(caso["pantalla"])


def probar_pantallas(engine, args, salida):
    datos = json.loads((AQUI / "pantallas.json").read_text(encoding="utf-8"))
    sistema = (ACTIVOS / "pantalla.txt").read_text(encoding="utf-8").strip()
    herramientas = json.loads((ACTIVOS / "pantalla_herramientas.json").read_text(encoding="utf-8"))
    resultados = []
    for caso in datos["casos"]:
        if args.solo and caso["id"] not in args.solo:
            continue
        print(f"· pantalla {caso['id']}", flush=True)
        r = {"id": caso["id"]}
        try:
            with crear_conversacion(engine, sistema, herramientas, args, 128) as conv:
                t0 = time.time()
                resp = conv.send_message(mensaje_pantalla(caso))
                r["segundos"] = round(time.time() - t0, 2)
                llamadas = [{"herramienta": c.name, "args": dict(c.arguments or {})} for c in (resp.tool_calls or [])]
                texto = "".join(str(c) for c in resp.contents) if resp.contents else ""
                r["llamadas"], r["texto"], r["fichas"] = llamadas, texto.strip(), fichas(conv)
                if not llamadas:
                    r["ok"], r["por_que"] = False, "no elige ninguna acción"
                else:
                    r["ok"], r["por_que"] = llamada_ok(caso["espera"], llamadas[0])
                    if r["ok"] and len(llamadas) > 1:
                        r["por_que"] = f"(pide {len(llamadas)} acciones a la vez)"
                print(f"    {'OK ' if r['ok'] else 'MAL'} → {llamadas} «{texto[:80]}» {r['por_que']} {r['segundos']}s", flush=True)
        except Exception as e:  # noqa: BLE001
            r["ok"], r["error"] = False, f"{type(e).__name__}: {e}"
            traceback.print_exc()
        resultados.append(r)
        (salida / "resultados-pantallas.json").write_text(json.dumps(resultados, ensure_ascii=False, indent=1), encoding="utf-8")
    return resultados


# ------------------------------------------------------------------ informe

def informe(meta, carga, casos, pantallas, salida):
    turnos = [t for c in casos for t in c.get("turnos", [])]
    bien = sum(1 for t in turnos if t["ok"])
    primeros = [t["tiempos"][0] for t in turnos if t.get("tiempos")]
    totales = [sum(t["tiempos"]) for t in turnos if t.get("tiempos")]
    fichas = [c["turnos"][0]["fichas"] for c in casos if c.get("turnos")]
    lineas = [
        "# Banco del cerebro local de Monso",
        "",
        f"Modelo: `{meta['modelo']}` · CPU {meta['hilos']} hilos · decodificación restringida: {'sí' if meta['restringir'] else 'no'} · pensar: {'sí' if meta['pensar'] else 'no'}",
        f"Carga del motor: {carga:.1f} s",
        "",
    ]
    if turnos:
        lineas += [
            f"## Conversación: {bien}/{len(turnos)} turnos bien ({100 * bien / len(turnos):.0f} %)",
            "",
            f"- Primera respuesta: mediana {statistics.median(primeros):.1f} s · máx. {max(primeros):.1f} s (en el CPU del servidor; en el móvil va por GPU)",
            f"- Turno completo con herramienta y respuesta: mediana {statistics.median(totales):.1f} s",
            f"- Fichas tras el primer turno (instrucciones + herramientas + petición + respuesta): mediana {statistics.median(fichas):.0f}" if fichas else "",
            "",
            "| caso | petición | resultado | herramientas | respuesta |",
            "|---|---|---|---|---|",
        ]
        for c in casos:
            if c.get("error"):
                lineas.append(f"| {c['id']} | | ERROR | {c['error'][:120]} | |")
            for t in c.get("turnos", []):
                llamadas = "; ".join(f"{l['herramienta']}({json.dumps(l['args'], ensure_ascii=False)})" for l in t["llamadas"])
                estado = "bien" if t["ok"] else f"**mal**: {t['por_que']}"
                lineas.append(f"| {c['id']} | {t['usuario']} | {estado} | {llamadas.replace('|', '/')} | {t['texto'][:140].replace('|', '/')} |")
        lineas.append("")
    if pantallas:
        pb = sum(1 for p in pantallas if p.get("ok"))
        tiempos = [p["segundos"] for p in pantallas if "segundos" in p]
        lineas += [
            f"## Usar otras apps: {pb}/{len(pantallas)} pasos bien",
            "",
            f"- Tiempo por paso: mediana {statistics.median(tiempos):.1f} s" if tiempos else "",
            "",
            "| pantalla | resultado | acción |",
            "|---|---|---|",
        ]
        for p in pantallas:
            llamadas = "; ".join(f"{l['herramienta']}({json.dumps(l['args'], ensure_ascii=False)})" for l in p.get("llamadas", []))
            estado = "bien" if p.get("ok") else f"**mal**: {p.get('por_que') or p.get('error', '')}"
            lineas.append(f"| {p['id']} | {estado} | {llamadas or p.get('texto', '')[:100]} |")
    (salida / "informe.md").write_text("\n".join(lineas) + "\n", encoding="utf-8")
    print("\n".join(lineas))


def juntar(dirs, salida):
    casos, pantallas, meta, cargas = [], [], None, []
    for d in map(Path, dirs):
        for f in sorted(d.rglob("resultados-casos.json")):
            casos += json.loads(f.read_text(encoding="utf-8"))
        for f in sorted(d.rglob("resultados-pantallas.json")):
            pantallas += json.loads(f.read_text(encoding="utf-8"))
        for f in sorted(d.rglob("meta.json")):
            m = json.loads(f.read_text(encoding="utf-8"))
            meta = meta or m
            cargas.append(m["carga"])
    datos = json.loads((AQUI / "casos.json").read_text(encoding="utf-8"))
    orden = {c["id"]: i for i, c in enumerate(datos["casos"])}
    casos.sort(key=lambda c: orden.get(c["id"], 999))
    salida.mkdir(parents=True, exist_ok=True)
    (salida / "resultados-casos.json").write_text(json.dumps(casos, ensure_ascii=False, indent=1), encoding="utf-8")
    (salida / "resultados-pantallas.json").write_text(json.dumps(pantallas, ensure_ascii=False, indent=1), encoding="utf-8")
    informe(meta or {"modelo": "?", "hilos": "?", "restringir": True, "pensar": False}, max(cargas or [0]), casos, pantallas, salida)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--juntar", nargs="*")
    p.add_argument("--parte", default="", help="N/M: solo uno de cada M casos, empezando por el N")
    p.add_argument("--modelo")
    p.add_argument("--salida", default="cerebro-out")
    p.add_argument("--solo", default="")
    p.add_argument("--hilos", type=int, default=4)
    p.add_argument("--fichas", type=int, default=4096, help="tamaño de la memoria de la conversación")
    p.add_argument("--sin-restringir", dest="restringir", action="store_false")
    p.add_argument("--pensar", action="store_true")
    p.add_argument("--sin-casos", dest="casos", action="store_false")
    p.add_argument("--sin-pantallas", dest="pantallas", action="store_false")
    args = p.parse_args()
    args.solo = set(filter(None, args.solo.split(",")))
    salida = Path(args.salida)
    salida.mkdir(parents=True, exist_ok=True)
    if args.juntar is not None:
        juntar(args.juntar, salida)
        return 0
    if not args.modelo:
        p.error("falta --modelo")
    args.parte = tuple(map(int, args.parte.split("/"))) if args.parte else None

    litert_lm = lrt()
    litert_lm.set_min_log_severity(litert_lm.LogSeverity.ERROR)
    cache = salida / ".cache"
    cache.mkdir(exist_ok=True)  # LiteRT-LM exige que exista
    t0 = time.time()
    engine = litert_lm.Engine(
        args.modelo,
        litert_lm.Backend.CPU(thread_count=args.hilos),
        max_num_tokens=args.fichas,
        cache_dir=str(cache),
    )
    carga = time.time() - t0
    print(f"Motor listo en {carga:.1f} s", flush=True)
    meta = {"modelo": Path(args.modelo).name, "hilos": args.hilos, "restringir": args.restringir, "pensar": args.pensar, "carga": round(carga, 1)}
    (salida / "meta.json").write_text(json.dumps(meta), encoding="utf-8")
    try:
        casos = probar_casos(engine, args, salida) if args.casos else []
        pantallas = probar_pantallas(engine, args, salida) if args.pantallas else []
    finally:
        engine.close()
    informe(meta, carga, casos, pantallas, salida)
    return 0


if __name__ == "__main__":
    sys.exit(main())
