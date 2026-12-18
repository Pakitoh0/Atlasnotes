"""Genera los iconos del carrusel del bolígrafo Focus (boceto B elegido por el propietario, 16 dic 2026).

Cada instrumento son tres capas que el carrusel apila:
  ic_carousel_<n>_fill.xml  cuerpo relleno (se tiñe de gris al 25 %)
  ic_carousel_<n>_ink.xml   punta y muestra de trazo (se tiñen con la tinta)
  ic_carousel_<n>.xml       contorno fino y detalle (se tiñen con el color del texto)
Instrumento en horizontal, girado -45° sobre el centro; se encuadra en 1..24 como en la vista previa.

Uso: python3 tools/icons/gen_carousel_icons.py app/src/main/res/drawable
"""
import pathlib
import sys

BODY = "M9 9 H18 A3 3 0 0 1 18 15 H9 Z"
# nombre: (cuerpo, punta (rellena o ("S", trazo)), contorno de la punta, detalle, muestras [(path, grosor)])
ICONS = {
    "speed": ("M7.5 12 C11 7.2 17 6.2 22 7.2 C19 11.6 13 13.6 7.5 12 Z", ("S", "M7.5 12 L3 13.2", 1.2), None,
              "M8.5 11.8 L19 8.6", [("M10 21.3 Q13 19.6 15.7 20.9 T21.5 21.3", 1.6)]),
    "fountain": (BODY, "M9 9 Q5.5 9.5 2.5 12 Q5.5 14.5 9 15 Z", "M9 9 Q5.5 9.5 2.5 12 Q5.5 14.5 9 15",
                 "M2.5 12 H5.5", [("M10 21.3 Q13 19.8 15.7 21 T21.5 21.1", 1.3)]),
    "regular": (BODY, "M9 9 L4.5 11 V13 L9 15 Z", "M9 9 L4.5 11 V13 L9 15", "M4.5 12 H3", [("M10.5 21.3 H21", 1.2)]),
    # Punteado: trazos de longitud ~0 con remate redondo, cada 1,6.
    "graphite": (BODY, "M9 9 L4.5 11.2 V12.8 L9 15 Z", "M9 9 L4.5 11.2 V12.8 L9 15", "M4.5 11.2 L2.5 12 L4.5 12.8",
                 [(f"M{10.5 + 1.6 * i:.1f} 21.3 h0.01", 1.5) for i in range(7)]),
    # Botones de la barra (mismo estilo): subrayador con franja ancha y goma sin muestra.
    "highlighter": ("M9 8.5 H18.5 A3.5 3.5 0 0 1 18.5 15.5 H9 Z M9 9.5 L6 10.5 V14.5 L9 15.5 Z", "M6 10.5 L3 12 V14.5 H6 Z",
                    "M6 10.5 L3 12 V14.5 H6", "M12 8.5 V15.5", [("M10.5 21.3 H21", 3.2)]),
    "eraser": ("M9 8 H19 A2 2 0 0 1 21 10 V14 A2 2 0 0 1 19 16 H9 Z", "M9 8 H6 A2.5 2.5 0 0 0 3.5 10.5 V13.5 A2.5 2.5 0 0 0 6 16 H9 Z",
               "M9 8 H6 A2.5 2.5 0 0 0 3.5 10.5 V13.5 A2.5 2.5 0 0 0 6 16 H9", "M12 8 V16", []),
}


def stroke(d, w):
    return (f'        <path android:strokeColor="#FF000000" android:strokeWidth="{w}" android:strokeLineCap="round"\n'
            f'            android:strokeLineJoin="round" android:pathData="{d}"/>\n')


def fill(d):
    return f'        <path android:fillColor="#FF000000" android:pathData="{d}"/>\n'


def vector(rotated, flat=""):
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<!-- AtlasNotes: generado por tools/icons/gen_carousel_icons.py. -->\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:width="24dp" android:height="24dp" android:viewportWidth="23" android:viewportHeight="23">\n'
            '    <group android:translateX="-1" android:translateY="-1">\n'
            '    <group android:rotation="-45" android:pivotX="12" android:pivotY="12">\n'
            f'{rotated}    </group>\n{flat}    </group>\n</vector>\n')


out = pathlib.Path(sys.argv[1])
for name, (body, tip, tip_line, detail, samples) in ICONS.items():
    (out / f"ic_carousel_{name}_fill.xml").write_text(vector(fill(body)))
    ink_tip = stroke(tip[1], tip[2]) if isinstance(tip, tuple) else fill(tip)
    (out / f"ic_carousel_{name}_ink.xml").write_text(vector(ink_tip, "".join(stroke(d, w) for d, w in samples)))
    lines = stroke(body, 0.7) + (stroke(tip_line, 0.7) if tip_line else "") + stroke(detail, 0.5)
    (out / f"ic_carousel_{name}.xml").write_text(vector(lines))
