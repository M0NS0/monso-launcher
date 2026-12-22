#!/usr/bin/env python3
"""Cliente del puente de Muse: controla el móvil a través de Monso, por Tailscale.

Solo biblioteca estándar. Lee del entorno:
  MONSO_MOVIL_HOST   IP o nombre de Tailscale del móvil (100.x.y.z o «poco»), opcionalmente con :puerto.
  MONSO_MOVIL_TOKEN  la clave del puente (Personalizar › Monso › Puente de Muse › Mostrar la clave).
  HTTPS_PROXY        si existe, se usa su host con el puerto 3130 como proxy HTTP de Tailscale
                     (el de esta máquina); si no, conexión directa (vale en una LAN de pruebas).

Uso:
  movil.py estado
  movil.py pantalla [--imagen] [--compacta] [--imagen-cruda] [--guardar-imagen ruta.jpg]
  movil.py accion '{"tipo":"abrir_app","app":"Ajustes"}' [--imagen] [--compacta]
  movil.py macro '[{"tipo":"inicio"},{"tipo":"abrir_app","app":"Reloj"}]' [--imagen]
  echo '[...]' | movil.py macro -

La clave nunca va en el código ni en la línea de órdenes: solo en MONSO_MOVIL_TOKEN.
"""

import argparse
import base64
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request

PUERTO = 8765
PUERTO_PROXY = 3130
# Una macro de 30 pasos con esperas puede tardar minutos.
TIEMPO_MAX = 600


def aviso(texto):
    print(texto, file=sys.stderr)


def base_url():
    host = os.environ.get("MONSO_MOVIL_HOST", "").strip()
    if not host:
        sys.exit("Falta MONSO_MOVIL_HOST (la IP o el nombre de Tailscale del móvil).")
    if "://" in host:
        host = urllib.parse.urlsplit(host).netloc
    host = host.rstrip("/")
    if ":" not in host.rsplit("]", 1)[-1]:
        host = f"{host}:{PUERTO}"
    return f"http://{host}"


def abridor():
    """El proxy de Tailscale: el de HTTPS_PROXY, con el puerto cambiado a 3130, para http."""
    proxy = os.environ.get("HTTPS_PROXY") or os.environ.get("https_proxy")
    if not proxy:
        aviso("Aviso: sin HTTPS_PROXY, conexión directa (solo funciona si el móvil está a tu alcance, p. ej. en la LAN de pruebas).")
        return urllib.request.build_opener(urllib.request.ProxyHandler({}))
    partes = urllib.parse.urlsplit(proxy if "://" in proxy else f"http://{proxy}")
    if not partes.hostname:
        sys.exit("HTTPS_PROXY no tiene un host válido.")
    credenciales = ""
    if partes.username:
        credenciales = urllib.parse.quote(partes.username, safe="")
        if partes.password:
            credenciales += ":" + urllib.parse.quote(partes.password, safe="")
        credenciales += "@"
    host = partes.hostname if ":" not in partes.hostname else f"[{partes.hostname}]"
    url = f"http://{credenciales}{host}:{PUERTO_PROXY}"
    return urllib.request.build_opener(urllib.request.ProxyHandler({"http": url}))


def pedir(metodo, ruta, query=None, cuerpo=None):
    token = os.environ.get("MONSO_MOVIL_TOKEN", "").strip()
    if not token:
        sys.exit("Falta MONSO_MOVIL_TOKEN (la clave del puente).")
    url = base_url() + ruta
    if query:
        url += "?" + urllib.parse.urlencode(query)
    datos = None
    cabeceras = {"Authorization": f"Bearer {token}", "Accept": "application/json"}
    if cuerpo is not None:
        datos = json.dumps(cuerpo, ensure_ascii=False).encode("utf-8")
        cabeceras["Content-Type"] = "application/json; charset=utf-8"
    peticion = urllib.request.Request(url, data=datos, method=metodo, headers=cabeceras)
    try:
        with abridor().open(peticion, timeout=TIEMPO_MAX) as r:
            return r.status, json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        texto = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(texto)
        except ValueError:
            return e.code, {"ok": False, "error": "http", "mensaje": texto[:500]}
    except (urllib.error.URLError, OSError) as e:
        motivo = getattr(e, "reason", e)
        return 0, {"ok": False, "error": "conexion", "mensaje": f"No llego al móvil: {motivo}. ¿Puente encendido y Tailscale conectado?"}


def tratar_imagen(respuesta, cruda, guardar):
    """Quita la captura del JSON (es enorme) salvo --imagen-cruda; con --guardar-imagen la escribe a un archivo."""
    pantallas = [respuesta]
    if isinstance(respuesta.get("pantalla"), dict):
        pantallas.append(respuesta["pantalla"])
    for p in pantallas:
        img = p.get("imagen_base64")
        if not img:
            continue
        if guardar:
            with open(guardar, "wb") as f:
                f.write(base64.b64decode(img))
            p["imagen_guardada"] = guardar
        if not cruda:
            p["imagen_base64"] = f"<{len(img)} caracteres de JPEG en base64; --imagen-cruda para verlos o --guardar-imagen ruta>"


def leer_json(texto, que):
    if texto == "-":
        texto = sys.stdin.read()
    try:
        return json.loads(texto)
    except ValueError as e:
        sys.exit(f"{que} no es JSON válido: {e}")


def main():
    ap = argparse.ArgumentParser(description="Controla el móvil por el puente de Muse de Monso.")
    sub = ap.add_subparsers(dest="orden", required=True)

    def opciones_imagen(p):
        p.add_argument("--imagen", action="store_true", help="pedir la captura de pantalla")
        p.add_argument("--compacta", action="store_true", help="descripción corta, sin coordenadas")
        p.add_argument("--imagen-cruda", action="store_true", help="volcar la captura en base64 entera")
        p.add_argument("--guardar-imagen", metavar="RUTA", help="guardar la captura en un archivo JPEG")

    sub.add_parser("estado", help="si el puente y la accesibilidad van, app de delante, batería")
    opciones_imagen(sub.add_parser("pantalla", help="leer la pantalla"))
    p = sub.add_parser("accion", help="una acción: '{\"tipo\":\"volver\"}' o - para stdin")
    p.add_argument("json", nargs="?", default="-")
    opciones_imagen(p)
    p = sub.add_parser("macro", help="varias acciones: '[...]' o '{\"acciones\":[...]}', o - para stdin")
    p.add_argument("json", nargs="?", default="-")
    opciones_imagen(p)
    a = ap.parse_args()

    query = {}
    if getattr(a, "imagen", False) or getattr(a, "guardar_imagen", None):
        query["imagen"] = "1"
    if getattr(a, "compacta", False):
        query["compacta"] = "1"

    if a.orden == "estado":
        status, r = pedir("GET", "/estado")
    elif a.orden == "pantalla":
        status, r = pedir("GET", "/pantalla", query)
    elif a.orden == "accion":
        cuerpo = leer_json(a.json, "La acción")
        if not isinstance(cuerpo, dict):
            sys.exit('La acción es un objeto JSON, p. ej. {"tipo":"volver"}.')
        status, r = pedir("POST", "/accion", query, cuerpo)
    else:
        cuerpo = leer_json(a.json, "La macro")
        if isinstance(cuerpo, list):
            cuerpo = {"acciones": cuerpo}
        if not isinstance(cuerpo, dict):
            sys.exit('La macro es una lista de acciones o {"acciones": [...]}.')
        status, r = pedir("POST", "/acciones", query, cuerpo)

    if isinstance(r, dict):
        tratar_imagen(r, getattr(a, "imagen_cruda", False), getattr(a, "guardar_imagen", None))
        r.setdefault("http", status)
    print(json.dumps(r, ensure_ascii=False, indent=2))
    return 0 if isinstance(r, dict) and r.get("ok") else 1


if __name__ == "__main__":
    sys.exit(main())
