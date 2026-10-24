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
import re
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
            if o.lstrip("-").isdigit() and not isinstance(real, str):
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
        if isinstance(espera.get("no_texto"), str) and valor_ok(espera["no_texto"], texto):
            return False, f"dice lo contrario ({espera['no_texto']})"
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


# ------------------------------------------------------------------ llamadas escritas como texto

COMILLA = '<|"|>'
LLAMADA = re.compile(r'^\s*(?:<\|tool_call>)?\s*(?:call:)?\s*([a-z_]+)\s*\{(.*)\}\s*(?:<tool_call\|>)?\s*$', re.S)


def rescatar(texto, nombres):
    """Lo mismo que GemmaCalls.kt: «tocar{elemento:3}» escrito como texto → llamada."""
    m = LLAMADA.match(texto.strip())
    if not m or m.group(1) not in nombres:
        return None
    cuerpo, i, args = m.group(2), 0, {}
    while True:
        while i < len(cuerpo) and (cuerpo[i].isspace() or cuerpo[i] == ","):
            i += 1
        if i >= len(cuerpo):
            return {"herramienta": m.group(1), "args": args, "rescatada": True}
        fin = cuerpo.find(":", i)
        if fin < 0:
            return None
        clave = cuerpo[i:fin].strip().strip('"')
        if not re.fullmatch(r"[a-z_]+", clave):
            return None
        i = fin + 1
        while i < len(cuerpo) and cuerpo[i].isspace():
            i += 1
        if cuerpo.startswith(COMILLA, i):
            fin = cuerpo.find(COMILLA, i + len(COMILLA))
            if fin < 0:
                return None
            args[clave] = cuerpo[i + len(COMILLA):fin]
            i = fin + len(COMILLA)
        elif i < len(cuerpo) and cuerpo[i] == '"':
            fin = cuerpo.find('"', i + 1)
            if fin < 0:
                return None
            args[clave] = cuerpo[i + 1:fin]
            i = fin + 1
        else:
            fin = i
            while fin < len(cuerpo) and cuerpo[fin] != ",":
                fin += 1
            crudo = cuerpo[i:fin].strip()
            if crudo in ("true", "false"):
                args[clave] = crudo == "true"
            else:
                try:
                    args[clave] = int(crudo)
                except ValueError:
                    try:
                        args[clave] = float(crudo)
                    except ValueError:
                        args[clave] = crudo
            i = fin


# ------------------------------------------------------------------ ejecución

def texto_de(resp) -> str:
    return ("".join(str(c) for c in resp.contents) if resp.contents else "").strip()


def texto_visible(texto: str) -> str:
    """Sin pensamientos ni llamadas escritas (de modelos que no son Gemma)."""
    texto = re.sub(r"<think>.*?</think>", "", texto, flags=re.S)
    texto = re.sub(r"<tool_call>.*?</tool_call>|<\|tool_call_start\|>.*?<\|tool_call_end\|>", "", texto, flags=re.S)
    return texto.strip()


def llamadas_texto(texto, nombres):
    """Llamadas escritas como texto por modelos que no son Gemma: el formato de Qwen y Granite
    (<tool_call>{"name": …, "arguments": …}</tool_call>) y el de LFM (<|tool_call_start|>[f(a=1)]<|tool_call_end|>)."""
    import ast
    llamadas = []
    for bloque in re.findall(r"<tool_call>\s*(\{.*?\})\s*</tool_call>", texto, re.S):
        try:
            o = json.loads(bloque)
            if o.get("name") in nombres:
                llamadas.append({"herramienta": o["name"], "args": o.get("arguments") or o.get("parameters") or {}})
        except ValueError:
            pass
    for bloque in re.findall(r"<\|tool_call_start\|>(.*?)<\|tool_call_end\|>", texto, re.S):
        try:
            arbol = ast.parse(bloque.strip(), mode="eval").body
            for c in (arbol.elts if isinstance(arbol, ast.List) else [arbol]):
                if isinstance(c, ast.Call) and isinstance(c.func, ast.Name) and c.func.id in nombres:
                    llamadas.append({"herramienta": c.func.id, "args": {k.arg: ast.literal_eval(k.value) for k in c.keywords}})
        except (SyntaxError, ValueError):
            pass
    return llamadas


def llamadas_de(resp, nombres):
    """Las llamadas de la respuesta; si el modelo la escribió como texto, se rescata (como GemmaCalls.kt)."""
    llamadas = [{"herramienta": c.name, "args": dict(c.arguments or {})} for c in (resp.tool_calls or [])]
    if not llamadas:
        llamadas = llamadas_texto(texto_de(resp), nombres)
    if not llamadas:
        rescatada = rescatar(texto_de(resp), nombres)
        if rescatada:
            llamadas = [rescatada]
    return llamadas


def enviar(conv, mensaje, resultados, nombres, max_rondas=4):
    """Manda un mensaje y responde a las herramientas que pida, hasta que conteste con texto.
    Como en la app, si tras usar herramientas no dice nada, se dice el resultado de la última."""
    llamadas, tiempos, rondas, ultimo = [], [], 0, ""
    t0 = time.time()
    resp = conv.send_message(mensaje)
    tiempos.append(round(time.time() - t0, 2))
    pedidas = llamadas_de(resp, nombres)
    while pedidas and rondas < max_rondas:
        rondas += 1
        contenido = []
        for c in pedidas:
            llamadas.append(c)
            ultimo = resultados.get(c["herramienta"], "Hecho.")
            contenido.append({"type": "tool_response", "name": c["herramienta"], "response": {"resultado": ultimo}})
        t0 = time.time()
        resp = conv.send_message({"role": "tool", "content": contenido})
        tiempos.append(round(time.time() - t0, 2))
        pedidas = llamadas_de(resp, nombres)
    texto = texto_visible(texto_de(resp))
    dicho = texto if texto or not llamadas else ultimo
    return llamadas, texto, dicho, tiempos


def crear_conversacion(engine, sistema, herramientas, args, max_salida):
    litert_lm = lrt()
    extra = {}
    if args.restringir:
        extra["constrained_decoding_config"] = litert_lm.ConstrainedDecodingConfig(enable=True)
    if args.pensar:
        extra["thinking_config"] = litert_lm.ThinkingConfig(enable_thinking=True, thinking_token_budget=args.presupuesto)
    elif args.sin_pensar:
        extra["thinking_config"] = litert_lm.ThinkingConfig(enable_thinking=False)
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
    nombres = {h["name"] for h in herramientas}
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
                    llamadas, texto, dicho, tiempos = enviar(conv, mensaje, turno.get("resultados", {}), nombres)
                    ok, por_que = evaluar_turno(turno["espera"], llamadas, dicho)
                    if ok and llamadas and not texto:
                        por_que = "(dice el resultado de la herramienta)"
                    print(f"    {'OK ' if ok else 'MAL'} {turno['usuario']!r} → {llamadas} «{texto[:90]}» {por_que} {tiempos}", flush=True)
                    r["turnos"].append({
                        "usuario": turno["usuario"], "ok": ok, "por_que": por_que,
                        "llamadas": llamadas, "texto": texto or dicho, "tiempos": tiempos,
                        "fichas": fichas(conv),
                    })
            r["segundos"] = round(time.time() - t0, 1)
        except Exception as e:  # noqa: BLE001 — un caso roto no para el banco
            r["error"] = f"{type(e).__name__}: {e}"
            traceback.print_exc()
        resultados.append(r)
        (salida / "resultados-casos.json").write_text(json.dumps(resultados, ensure_ascii=False, indent=1), encoding="utf-8")
    return resultados


# Lo mismo que ScreenAgent.kt: nombres propios de la tarea que están en pantalla y aún no se han tocado.
APPS = {"whatsapp", "spotify", "maps", "google", "amazon", "glovo", "cabify", "ajustes", "instagram", "chrome", "monso", "telegram", "gmail"}
PAGO = re.compile(
    r"\b(pagar|pago|comprar|compra ahora|confirmar (el )?pedido|realizar (el )?pedido|tramitar (el )?pedido|finalizar (la )?compra|"
    r"suscribirme|suscribirse|pay|buy now|checkout|place order|subscribe|bizum|transferir|enviar dinero)\b",
    re.I,
)


def nombres_propios(tarea: str) -> list[str]:
    return list(dict.fromkeys(re.findall(r"(?<=[\s«\"'(])[A-ZÁÉÍÓÚÑÜ][^\W_]{2,}", tarea)))


def pista(tarea: str, lineas: list[str], pasos: list[str]):
    if any(PAGO.search(l) for l in lineas):
        return None
    # Solo cuenta lo ya tocado: haberlo escrito en un buscador no es haberlo abierto.
    hechos = normalizar(" ".join(p for p in pasos if p.startswith("Toco")))
    encontrados = []
    for nombre in nombres_propios(tarea):
        n = normalizar(nombre)
        if n in APPS or re.search(r"\b" + re.escape(n) + r"\b", hechos):
            continue
        for linea in lineas:
            m = re.match(r"^\[(\d+)\] \S+ «([^»]*)»", linea)
            if not m:
                continue
            t = normalizar(m.group(2)).strip()
            if t == n or re.match(re.escape(n) + r"[\s:,.]", t):
                encontrados.append(f"[{m.group(1)}] «{m.group(2).strip()[:40]}»")
    return ("Lo que nombra la tarea está aquí: " + ", ".join(encontrados[:3]) + ".") if encontrados else None


def mensaje_pantalla(caso) -> str:
    pasos = caso.get("pasos") or []
    hechos = "\n".join(f"{i + 1}. {p}" for i, p in enumerate(pasos)) if pasos else "ninguno"
    texto = f"Tarea: {caso['tarea']}\nPasos hechos:\n{hechos}\nPantalla actual:\n" + "\n".join(caso["pantalla"])
    extra = pista(caso["tarea"], caso["pantalla"], pasos)
    return texto + ("\n" + extra if extra else "")


ESQUEMA_PANTALLA = {
    "type": "object",
    "properties": {
        "accion": {"type": "string", "enum": ["tocar", "escribir", "desplazar", "volver", "abrir_app", "esperar", "terminar"]},
        "elemento": {"type": "integer"},
        "texto": {"type": "string"},
        "enviar": {"type": "boolean"},
        "direccion": {"type": "string", "enum": ["abajo", "arriba", "izquierda", "derecha"]},
        "app": {"type": "string"},
        "segundos": {"type": "integer"},
        "resultado": {"type": "string"},
        "exito": {"type": "boolean"},
    },
    "required": ["accion"],
}

INSTRUCCIONES_JSON = """
Responde solo con un objeto JSON con la acción y sus datos:
- tocar: {"accion": "tocar", "elemento": número}
- escribir: {"accion": "escribir", "elemento": número, "texto": "…", "enviar": true o false}
- desplazar: {"accion": "desplazar", "direccion": "abajo" | "arriba" | "izquierda" | "derecha"}
- volver: {"accion": "volver"}
- abrir_app: {"accion": "abrir_app", "app": "nombre"}
- esperar: {"accion": "esperar", "segundos": número}
- terminar: {"accion": "terminar", "resultado": "una frase", "exito": true o false}"""


def probar_pantallas(engine, args, salida):
    litert_lm = lrt()
    datos = json.loads((AQUI / "pantallas.json").read_text(encoding="utf-8"))
    sistema = (ACTIVOS / "pantalla.txt").read_text(encoding="utf-8").strip()
    herramientas = json.loads((ACTIVOS / "pantalla_herramientas.json").read_text(encoding="utf-8"))
    nombres = {h["name"] for h in herramientas}
    modo_json = args.pantalla_modo == "json"
    variante = ("JSON" if modo_json else "herramientas") + (f" + pensar ({args.presupuesto})" if args.pensar else "")
    resultados = []
    for caso in datos["casos"]:
        if args.solo and caso["id"] not in args.solo:
            continue
        print(f"· pantalla {caso['id']} ({variante})", flush=True)
        r = {"id": caso["id"], "variante": variante}
        try:
            if modo_json:
                conv = engine.create_conversation(
                    system_message=sistema + "\n" + INSTRUCCIONES_JSON,
                    sampler_config=litert_lm.SamplerConfig(top_k=1, top_p=1.0, temperature=0.0),
                    max_output_tokens=600 if args.pensar else 160,
                    constrained_decoding_config=litert_lm.ConstrainedDecodingConfig(enable=True, provider=litert_lm.LiteRtLmConstraintProviderType.LL_GUIDANCE),
                    **({"thinking_config": litert_lm.ThinkingConfig(enable_thinking=True)} if args.pensar else {}),
                )
            else:
                conv = crear_conversacion(engine, sistema, herramientas, args, 600 if args.pensar else 160)
            with conv:
                t0 = time.time()
                if modo_json:
                    resp = conv.send_message(mensaje_pantalla(caso), response_format=litert_lm.ResponseFormat.json(ESQUEMA_PANTALLA))
                else:
                    resp = conv.send_message(mensaje_pantalla(caso))
                r["segundos"] = round(time.time() - t0, 2)
                llamadas = [{"herramienta": c.name, "args": dict(c.arguments or {})} for c in (resp.tool_calls or [])]
                texto = "".join(str(c) for c in resp.contents) if resp.contents else ""
                if modo_json and not llamadas:
                    try:
                        o = json.loads(texto)
                        accion = o.pop("accion")
                        llamadas = [{"herramienta": accion, "args": o}]
                    except (ValueError, KeyError, AttributeError):
                        pass
                if not llamadas:
                    rescatada = rescatar(texto, nombres)
                    if rescatada:
                        llamadas = [rescatada]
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
    variantes = []
    for p in pantallas:
        if p.get("variante", "herramientas") not in variantes:
            variantes.append(p.get("variante", "herramientas"))
    for v in variantes:
        grupo = [p for p in pantallas if p.get("variante", "herramientas") == v]
        pb = sum(1 for p in grupo if p.get("ok"))
        tiempos = [p["segundos"] for p in grupo if "segundos" in p]
        lineas += [
            f"## Usar otras apps ({v}): {pb}/{len(grupo)} pasos bien",
            "",
            f"- Tiempo por paso: mediana {statistics.median(tiempos):.1f} s" if tiempos else "",
            "",
            "| pantalla | resultado | acción |",
            "|---|---|---|",
        ]
        for p in grupo:
            llamadas = "; ".join(
                f"{l['herramienta']}({json.dumps(l['args'], ensure_ascii=False)})" + (" (rescatada)" if l.get("rescatada") else "")
                for l in p.get("llamadas", [])
            )
            estado = "bien" if p.get("ok") else f"**mal**: {p.get('por_que') or p.get('error', '')}"
            lineas.append(f"| {p['id']} | {estado} | {(llamadas or p.get('texto', '')[:100]).replace('|', '/')} |")
        lineas.append("")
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
    p.add_argument("--sin-pensar", dest="sin_pensar", action="store_true", help="para modelos que piensan de serie (Qwen3)")
    p.add_argument("--presupuesto", type=int, default=-1, help="fichas máximas para pensar (-1 sin límite)")
    p.add_argument("--sin-casos", dest="casos", action="store_false")
    p.add_argument("--sin-pantallas", dest="pantallas", action="store_false")
    p.add_argument("--pantalla-modo", choices=["herramientas", "json"], default="herramientas")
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
