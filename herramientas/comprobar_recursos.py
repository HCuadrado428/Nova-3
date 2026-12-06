#!/usr/bin/env python3
"""Comprueba los recursos del mod sin arrancar el juego (solo biblioteca estándar).

Mira que cada peluche tenga su blockstate, sus modelos, su textura y su tabla de botín, que los sonidos y los
idiomas estén completos y que no quede nada apuntando a Miscelánea. Sale con 1 y lista todos los fallos.

Uso: python3 herramientas/comprobar_recursos.py
"""
import json
import sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent / "src" / "main" / "resources"
ASSETS = RAIZ / "assets" / "nova3"
DATA = RAIZ / "data" / "nova3"

# El mismo orden que com.nova3.peluches.Peluches.NOMBRES
PELUCHES = ["doug", "nikki", "aaron", "nova", "yayi", "cloud", "kyo"]
SONIDOS = ["pel_chirrido", "pel_abrazo", "pel_cansado", "pel_pof", "movil_clic", "movil_alarma", "movil_mensaje", "movil_foto",
           "movil_tono", "movil_espera", "movil_colgar"]
CLAVES = (
    ["itemGroup.nova3.principal", "entity.nova3.peluche_vuelo"]
    + [f"block.nova3.peluche_{n}" for n in PELUCHES]
    + [f"tooltip.nova3.peluche.ayuda{i}" for i in (1, 2, 3)]
    + [f"subtitles.nova3.{s}" for s in SONIDOS]
    + ["item.nova3.movil", "item.nova3.movil.ayuda1", "item.nova3.movil.ayuda2", "key.nova3.movil", "key.categories.nova3"]
    + [f"movil.nova3.luna{i}" for i in range(8)]
    + ["block.nova3.cajero", "movil.nova3.app.banco", "banco.nova3.miles"]
    + ["item.nova3.palo_selfie", "item.nova3.palo_selfie.ayuda1", "item.nova3.palo_selfie.ayuda2",
       "movil.nova3.camara.sin_palo", "movil.nova3.camara.ayuda3.selfie.sin_palo"]
)

fallos = []


def fallo(texto):
    fallos.append(texto)


def leer(ruta):
    """El JSON de un archivo, o None (y un fallo apuntado) si falta o está mal. Una clave repetida también es un fallo:
    el juego se queda con la última sin avisar."""
    if not ruta.is_file():
        fallo(f"falta {ruta.relative_to(RAIZ)}")
        return None

    def sin_repetidas(pares):
        visto = {}
        for clave, valor in pares:
            if clave in visto:
                fallo(f"{ruta.relative_to(RAIZ)}: la clave {clave} está repetida")
            visto[clave] = valor
        return visto

    try:
        return json.loads(ruta.read_text(encoding="utf-8"), object_pairs_hook=sin_repetidas)
    except ValueError as e:
        fallo(f"JSON mal formado en {ruta.relative_to(RAIZ)}: {e}")
        return None


def ruta_de(ident, carpeta, extension):
    """nova3:block/x -> assets/nova3/<carpeta>/block/x.<extension> (None si es de otro espacio de nombres)."""
    espacio, _, ruta = ident.partition(":") if ":" in ident else ("minecraft", "", ident)
    if espacio != "nova3":
        return None
    return ASSETS / carpeta / f"{ruta}.{extension}"


def comprobar_modelo(ident, visto):
    """Un modelo existe, y también sus texturas y su modelo padre."""
    ruta = ruta_de(ident, "models", "json")
    if ruta is None or ident in visto:
        return
    visto.add(ident)
    modelo = leer(ruta)
    if modelo is None:
        return
    if "render_type" in modelo:
        fallo(f"{ruta.relative_to(RAIZ)}: 'render_type' es de Forge, quítalo")
    for textura in modelo.get("textures", {}).values():
        if textura.startswith("#"):
            continue
        png = ruta_de(textura, "textures", "png")
        if png is not None and not png.is_file():
            fallo(f"{ruta.relative_to(RAIZ)}: falta la textura {textura}")
    if "parent" in modelo:
        comprobar_modelo(modelo["parent"], visto)


def comprobar_peluche(n):
    ident = f"peluche_{n}"
    visto = set()

    estados = leer(ASSETS / "blockstates" / f"{ident}.json")
    if estados is not None:
        casos = estados.get("multipart", [])
        giros = sorted(int(c.get("when", {}).get("rotation", -1)) for c in casos)
        if giros != list(range(16)):
            fallo(f"blockstates/{ident}.json: tiene que haber un caso por cada giro 0..15, hay {giros}")
        for caso in casos:
            aplica = caso.get("apply", {})
            for a in aplica if isinstance(aplica, list) else [aplica]:
                comprobar_modelo(a.get("model", ""), visto)

    for sufijo in ("", "_22", "_45", "_m22"):
        comprobar_modelo(f"nova3:block/{ident}{sufijo}", visto)
    comprobar_modelo(f"nova3:item/{ident}", visto)
    if not (ASSETS / "textures" / "block" / f"{ident}.png").is_file():
        fallo(f"falta textures/block/{ident}.png")

    botin = leer(DATA / "loot_tables" / "blocks" / f"{ident}.json")
    if botin is not None:
        nombres = [e.get("name") for p in botin.get("pools", []) for e in p.get("entries", [])]
        if nombres != [f"nova3:{ident}"]:
            fallo(f"loot_tables/blocks/{ident}.json: tiene que soltar nova3:{ident}, suelta {nombres}")


def comprobar_movil():
    comprobar_modelo("nova3:item/movil", set())
    for nombre in ["carcasa", "marco", "iconos"] + [f"fondo_{i}" for i in range(4)]:
        if not (ASSETS / "textures" / "gui" / "movil" / f"{nombre}.png").is_file():
            fallo(f"falta textures/gui/movil/{nombre}.png")
    for receta in ("movil", "movil_tinte"):
        leer(DATA / "recipes" / f"{receta}.json")


def comprobar_palo_selfie():
    comprobar_modelo("nova3:item/palo_selfie", set())
    if not (ASSETS / "textures" / "item" / "palo_selfie.png").is_file():
        fallo("falta textures/item/palo_selfie.png")
    if not (ASSETS / "textures" / "entity" / "palo_selfie.png").is_file():
        fallo("falta textures/entity/palo_selfie.png")
    receta = leer(DATA / "recipes" / "palo_selfie.json")
    if receta is not None and receta.get("result", {}).get("item") != "nova3:palo_selfie":
        fallo("recipes/palo_selfie.json: tiene que dar nova3:palo_selfie")


def comprobar_cajero():
    visto = set()
    estados = leer(ASSETS / "blockstates" / "cajero.json")
    if estados is not None:
        for variante in estados.get("variants", {}).values():
            comprobar_modelo(variante.get("model", ""), visto)
    comprobar_modelo("nova3:item/cajero", visto)
    leer(DATA / "recipes" / "cajero.json")
    botin = leer(DATA / "loot_tables" / "blocks" / "cajero.json")
    if botin is not None:
        nombres = [e.get("name") for p in botin.get("pools", []) for e in p.get("entries", [])]
        if nombres != ["nova3:cajero"]:
            fallo(f"loot_tables/blocks/cajero.json: tiene que soltar nova3:cajero, suelta {nombres}")


def comprobar_sonidos():
    sonidos = leer(ASSETS / "sounds.json")
    if sonidos is None:
        return
    for s in SONIDOS:
        if s not in sonidos:
            fallo(f"sounds.json: falta el evento {s}")
            continue
        if sonidos[s].get("subtitle") != f"subtitles.nova3.{s}":
            fallo(f"sounds.json: {s} tiene que llevar el subtítulo subtitles.nova3.{s}")
        for entrada in sonidos[s].get("sounds", []):
            nombre = entrada if isinstance(entrada, str) else entrada.get("name", "")
            ogg = ruta_de(nombre, "sounds", "ogg")
            if ogg is None or not ogg.is_file():
                fallo(f"sounds.json: {s} nombra {nombre}, que no existe en assets/nova3/sounds")


def comprobar_idiomas():
    es = leer(ASSETS / "lang" / "es_es.json")
    en = leer(ASSETS / "lang" / "en_us.json")
    if es is None or en is None:
        return
    for clave in sorted(set(es) ^ set(en)):
        fallo(f"idiomas: la clave {clave} está en un idioma y no en el otro")
    for clave in CLAVES:
        for nombre, idioma in (("es_es", es), ("en_us", en)):
            if not str(idioma.get(clave, "")).strip():
                fallo(f"lang/{nombre}.json: falta {clave}")


def comprobar_sin_miscelanea():
    for ruta in sorted(RAIZ.rglob("*")):
        if ruta.is_file() and ruta.suffix in (".json", ".mcmeta"):
            if "miscelanea" in ruta.read_text(encoding="utf-8", errors="replace").lower():
                fallo(f"{ruta.relative_to(RAIZ)}: todavía nombra a miscelanea")


def main():
    for n in PELUCHES:
        comprobar_peluche(n)
    comprobar_movil()
    comprobar_palo_selfie()
    comprobar_cajero()
    comprobar_sonidos()
    comprobar_idiomas()
    comprobar_sin_miscelanea()
    if fallos:
        print(f"{len(fallos)} fallo(s) en los recursos:")
        for f in fallos:
            print(f"  - {f}")
        return 1
    print("OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
