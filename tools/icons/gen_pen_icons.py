"""AN1-04: genera los iconos de bolígrafo (res/drawable/ic_stroke_*.xml) en el estilo de línea de AtlasNotesIcons.

Rejilla 24x24, trazo 2, extremos y uniones redondos. Cada instrumento se dibuja en horizontal
(punta a la izquierda, centro y=12) y se gira -45° sobre el centro: la punta queda abajo a la izquierda.
Las muestras de trazo van en la línea de base, sin girar. Un path con prefijo F se rellena.

Uso: python3 tools/icons/gen_pen_icons.py <dir salida> [--preview <res/drawable actual> <AtlasNotesIcons.kt>]
"""
import html
import pathlib
import re
import sys

BODY = "M9 9 H18 A3 3 0 0 1 18 15 H9 Z M12 9 V15"  # cuerpo con remate redondo y anilla
BODY_WIDE = "M9 8.5 H18.5 A3.5 3.5 0 0 1 18.5 15.5 H9 Z M12 8.5 V15.5"
BALL = [BODY, "M9 9 L4.5 11 V13 L9 15", "M4.5 12 H3"]
Y = 21.3  # línea de base de la muestra


def wedge(half_width, x0=10.0, x1=21.5, n=24, round_end=True):
    """Muestra rellena de grosor variable half_width(t) sobre la línea de base."""
    xs = [x0 + (x1 - x0) * i / n for i in range(n + 1)]
    # Envolvente elíptica en los extremos para que no queden cortados en seco.
    cap = (lambda t: (1 - (2 * t - 1) ** 8) ** 0.5) if round_end else (lambda t: (1 - (1 - t) ** 8) ** 0.5)
    hw = half_width
    half_width = lambda t: max(hw(t) * cap(t), 0.05)
    top = [(x, Y - half_width(i / n)) for i, x in enumerate(xs)]
    bot = [(x, Y + half_width(i / n)) for i, x in enumerate(xs)][::-1]
    return "FM" + " L".join(f"{x:.2f},{y:.2f}" for x, y in top + bot) + " Z"


ICONS = {
    # nombre: (comentario, paths girados, paths en pantalla)
    "regular": ("bolígrafo de bola con muestra de trazo uniforme", BALL, [f"M10.5 {Y} H21"]),
    "dashed": ("rotulador fino con muestra discontinua",
               [BODY, "M9 9 L6.5 11 V13 L9 15", "M6.5 12 H3"],
               [f"M10.5 {Y} H12", f"M15 {Y} H16.5", f"M19.5 {Y} H21"]),
    # Punteado: el mismo rotulador; los puntos son trazos de longitud ~0 con remate redondo.
    "dotted": ("rotulador fino con muestra punteada",
               [BODY, "M9 9 L6.5 11 V13 L9 15", "M6.5 12 H3"],
               [f"M{x} {Y} h0.01" for x in (10.5, 14.0, 17.5, 21.0)]),
    "calligraphy": ("plumín de caligrafía con hendidura",
                    [BODY, "M9 9 L6.5 9 L2.5 12 L6.5 15 L9 15", "M2.5 12 H6"], []),
    # Velocidad (propietario, 2026-12-16): pluma de ave; la muestra sigue adelgazando al ir rápido.
    "speed": ("pluma de ave con muestra que adelgaza al ir rápido",
              ["M7.5 12 C11 7.2 17 6.2 22 7.2 C19 11.6 13 13.6 7.5 12 Z",
               "M7.5 12 L3 13.2",
               "M8.5 11.8 L19 8.6 M12.5 9.6 L13.6 11.3 M15.6 8.4 L16.8 10"],
              [wedge(lambda t: 1.6 - 1.2 * (1 - abs(2 * t - 1)) ** 1.5)]),
    "taper": ("punta afilada con muestra que se afina", [BODY, "M9 9 L2.5 12 L9 15"],
              [wedge(lambda t: 1.7 * (1 - t) + 0.15, round_end=False)]),
    # Grafito: madera afilada en cono y mina; la muestra, granulada en puntos irregulares.
    "graphite": ("lápiz de grafito con muestra granulada",
                 [BODY, "M9 9 L4.5 11.2 V12.8 L9 15", "M4.5 11.2 L2.5 12 L4.5 12.8"],
                 [f"M{x} {Y + d} h0.01" for x, d in ((10.5, 0), (12.6, -0.5), (14.4, 0.4), (16.5, -0.2), (18.6, 0.5), (20.8, -0.3))]),
    # Estilográfica: plumín redondeado con hendidura y respiradero; la muestra engorda y adelgaza con la dirección.
    "fountain": ("pluma estilográfica con plumín, hendidura y respiradero",
                 [BODY, "M9 9 Q5.5 9.5 2.5 12 Q5.5 14.5 9 15", "M2.5 12 H5.5"],
                 [wedge(lambda t: 0.35 + 1.25 * abs(__import__("math").sin(__import__("math").pi * 1.5 * t)))]),
    "highlighter": ("subrayador de punta biselada",
                    [BODY_WIDE, "M9 9.5 L6 10.5 V14.5 L9 15.5", "M6 10.5 L3 12 V14.5 H6"], []),
}


def path(d, indent="    "):
    if d.startswith("F"):
        attrs = ['android:fillColor="#FF000000"', f'android:pathData="{d[1:]}"']
    else:
        attrs = ['android:strokeColor="#FF000000"', 'android:strokeWidth="2"', 'android:strokeLineCap="round"',
                 'android:strokeLineJoin="round"', f'android:pathData="{d}"']
    return f"{indent}<path\n" + "\n".join(f"{indent}    {a}" for a in attrs[:-1]) + f"\n{indent}    {attrs[-1]}/>"


def vector(comment, rotated, screen):
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
             f"<!-- AtlasNotes — {comment}. Generado por tools/icons/gen_pen_icons.py. -->",
             '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
             '    android:width="24dp"', '    android:height="24dp"',
             '    android:viewportWidth="24"', '    android:viewportHeight="24">',
             '    <group android:rotation="-45" android:pivotX="12" android:pivotY="12">',
             path(" ".join(rotated), "        "),
             "    </group>"]
    lines += [path(d) for d in screen]
    lines.append("</vector>")
    return "\n".join(lines) + "\n"


def to_svg(xml, size, color):
    """Vector Android -> SVG, solo para la vista previa."""
    vw = re.search(r'viewportWidth="([\d.]+)"', xml).group(1)

    def conv(chunk):
        res = []
        for p in re.findall(r"<path(.*?)/>", chunk, re.S):
            a = dict(re.findall(r'android:(\w+)="([^"]*)"', p))
            s = f'd="{a["pathData"]}"'
            s += (f' fill="{color}" fill-opacity="{a.get("fillAlpha", "1")}"' if "fillColor" in a else ' fill="none"')
            if "strokeColor" in a:
                s += (f' stroke="{color}" stroke-width="{a["strokeWidth"]}" stroke-opacity="{a.get("strokeAlpha", "1")}"'
                      f' stroke-linecap="{a.get("strokeLineCap", "butt")}" stroke-linejoin="{a.get("strokeLineJoin", "miter")}"')
            res.append(f"<path {s}/>")
        return "".join(res)

    out = []
    g = re.search(r'<group android:rotation="([-\d.]+)" android:pivotX="([\d.]+)" android:pivotY="([\d.]+)">(.*?)</group>', xml, re.S)
    if g:
        out.append(f'<g transform="rotate({g.group(1)} {g.group(2)} {g.group(3)})">{conv(g.group(4))}</g>')
        xml = xml.replace(g.group(0), "")
    out.append(conv(xml))
    return f'<svg width="{size}" height="{size}" viewBox="0 0 {vw} {vw}">{"".join(out)}</svg>'


def preview(out, old, icons_kt):
    src = icons_kt.read_text()

    def lucide(name):
        ds = re.findall(r'"([^"]+)"', re.search(rf"val {name} = icon\((.*?)\)\n", src, re.S).group(1))
        return "".join(f'<path d="{d}"/>' for d in ds)

    names = {"regular": "Bolígrafo", "dashed": "Discontinuo", "calligraphy": "Caligrafía",
             "speed": "Velocidad", "taper": "Afilado", "highlighter": "Subrayador"}
    rows = []
    for theme, bg, fg in [("Claro", "#f6f6f4", "#1d1d1f"), ("Oscuro", "#1c1c1e", "#e8e8ea")]:
        for label, d in [("Actual", old), ("Propuesta", out)]:
            cells = "".join(f'<td><div class="cell">{to_svg((d / f"ic_stroke_{k}.xml").read_text(), 24, fg)}'
                            f'{to_svg((d / f"ic_stroke_{k}.xml").read_text(), 96, fg)}</div></td>' for k in names)
            rows.append(f'<tr style="background:{bg};color:{fg}"><th>{theme} · {label}</th>{cells}</tr>')
        bar = "".join(to_svg((out / f"ic_stroke_{k}.xml").read_text(), 24, fg) for k in names)
        bar += "".join(f'<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="{fg}" stroke-width="2" '
                       f'stroke-linecap="round" stroke-linejoin="round">{lucide(n)}</svg>' for n in ["eraser", "lasso", "select", "pan"])
        rows.append(f'<tr style="background:{bg};color:{fg}"><th>{theme} · en la barra</th><td colspan="6"><div class="bar">{bar}</div></td></tr>')
    head = "".join(f"<th>{html.escape(v)}</th>" for v in names.values())
    return (f'<!doctype html><meta charset="utf-8"><title>AN1-04</title><style>body{{font:14px system-ui;margin:24px}}'
            f"table{{border-collapse:collapse}}td,th{{padding:12px 16px;text-align:center}}.cell{{display:flex;gap:16px;align-items:center}}"
            f".bar{{display:flex;gap:22px;justify-content:center}}</style><h2>AN1-04 · Bolígrafos (24 dp y ×4)</h2>"
            f"<table><tr><th></th>{head}</tr>{''.join(rows)}</table>")


TIP_INDEX = {"highlighter": 2}  # qué path girado es la punta (por defecto el segundo, tras el cuerpo)


def tip_vector(name, rotated):
    """Silueta rellena del boli: la barra la tiñe con el color activo bajo el icono de línea."""
    # Silueta entera (cuerpo + punta), como un boli de ese color; el contorno de línea va encima.
    d = rotated[0] + " " + rotated[TIP_INDEX.get(name, 1)]
    return "\n".join(['<?xml version="1.0" encoding="utf-8"?>',
                      f"<!-- AtlasNotes — punta de ic_stroke_{name}, teñida con el color activo. Generado por tools/icons/gen_pen_icons.py. -->",
                      '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
                      '    android:width="24dp"', '    android:height="24dp"',
                      '    android:viewportWidth="24"', '    android:viewportHeight="24">',
                      '    <group android:rotation="-45" android:pivotX="12" android:pivotY="12">',
                      path("F" + d, "        "),
                      "    </group>", "</vector>"]) + "\n"


if __name__ == "__main__":
    out = pathlib.Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    for k, (c, r, s) in ICONS.items():
        xml = vector(c, r, s)
        assert xml.count("<path") == 1 + len(s), k
        (out / f"ic_stroke_{k}.xml").write_text(xml)
        (out / f"ic_stroke_{k}_tip.xml").write_text(tip_vector(k, r))
    if "--preview" in sys.argv:
        i = sys.argv.index("--preview")
        (out / "preview.html").write_text(preview(out, pathlib.Path(sys.argv[i + 1]), pathlib.Path(sys.argv[i + 2])))
    print("ok", len(ICONS))
