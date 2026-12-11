#!/usr/bin/env python3
"""Genera un lienzo infinito de prueba con N trazos (formato xcanvas v1) para medir carga y fotogramas.

Uso: gen_canvas.py N salida.atlascanvas [semilla]
Los trazos son garabatos de ~24 muestras repartidos en una rejilla (unos 2:1), siempre los mismos
para una semilla dada, de modo que las mediciones se pueden repetir.
"""
import json, math, random, sys, zipfile
from datetime import datetime, timezone

def main(n, out, seed=7):
    rnd = random.Random(seed)
    cols = int(math.sqrt(n * 2)) or 1
    items = []
    for i in range(n):
        ox, oy = (i % cols) * 90.0, (i // cols) * 55.0
        samples, x, y = [], ox, oy
        ang = rnd.uniform(0, math.tau)
        for _ in range(24):
            ang += rnd.uniform(-0.6, 0.6)
            x += math.cos(ang) * 2.5
            y += math.sin(ang) * 2.5
            samples.append([round(x, 2), round(y, 2), round(rnd.uniform(0.4, 1.0), 2)])
        items.append({"kind": "stroke", "tool": "pen",
                      "config": {"base_width": 5, "pressure_enabled": True, "pressure_min_factor": 0.35,
                                 "direction_strength": 0, "rgba": [0, 78, 255, 255]},
                      "samples": samples})
    manifest = {"format": "xcanvas", "version": 1, "writer": 47,
                "created": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.000Z"), "dpi": 150,
                "background": {"pattern": "grid", "pattern_color": [150, 150, 150, 64], "spacing": 64},
                "view": {"cx": 0, "cy": 0, "zoom": 1}, "items": items}
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=1) as z:
        z.writestr("manifest.json", json.dumps(manifest, separators=(",", ":")))

if __name__ == "__main__":
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    main(int(sys.argv[1]), sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 7)
