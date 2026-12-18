#!/usr/bin/env python3
"""Mide las transiciones y animaciones de AtlasNotes en la tablet, y compara versiones (A/B).

Sirve para ajustar las animaciones desde el código con números: cambias una duración o un efecto,
compilas, y la batería dice si la pantalla tarda más en quedar lista o si hay más fotogramas lentos.

Uso:
  measure_transitions.py                              mide la versión instalada (3 repeticiones)
  measure_transitions.py --apk antes.apk --apk despues.apk [--reps 5]
                                                      instala cada APK (conservando datos), mide y compara
  measure_transitions.py --solo pizarra_abrir,menu_nuevo_cerrar
  measure_transitions.py --listar                     escenarios disponibles
  measure_transitions.py --autotest                   comprueba el análisis sin tablet
Opciones de presupuesto (la salida es 1 si alguno no se cumple):
  --max-ms 250        tiempo máximo hasta pantalla quieta, por escenario (mediana)
  --max-extra-ms 30   en A/B: cuánto puede alargar la última versión respecto a la primera
  --max-lentos-extra 5  en A/B: puntos de % de fotogramas lentos que puede añadir
Requisitos (datos sintéticos, nunca documentos personales):
  - Tablet desbloqueada, AtlasNotes debug con la biblioteca a la vista.
  - Una pizarra vacía llamada como --pizarra (por defecto zz-prueba-animacionx) en la biblioteca.
  - Para los escenarios de nota, una nota llamada como --nota (por defecto zz-prueba-nota). Si no existe, se omiten.
Qué mide cada escenario (tiempos del vídeo de screenrecord, fotograma a fotograma, en la zona del escenario):
  estable_ms  desde el primer fotograma que cambia tras el toque hasta que la zona ya no cambia (< 0,3 niveles)
  contenido_ms (solo al abrir pizarra) hasta que la cuadrícula del lienzo tiene el 90 % de su contraste final
  pasos       fotogramas con cambio visible: 1 = corte seco; varios = transición
  salto       mayor cambio entre dos fotogramas seguidos (0-255): alto = brusco
  inicio_s    cuándo empieza el cambio dentro de la grabación; el toque va siempre a 1,5 s, así que sirve para
              comparar la respuesta entre versiones, no como latencia absoluta
  lentos_%, p90_ms, p99_ms  gfxinfo del proceso (fotogramas de la interfaz, no del lienzo GL)
Los vídeos se borran tras analizarlos (pueden enseñar la biblioteca); --guardar-videos los deja en build/perf/.
"""
import argparse, datetime, json, os, re, statistics, subprocess, sys, time

PKG = "local.atlasnotes.app.debug"
W, H = 264, 165          # imagen reducida para analizar
TAP_AT = 1.5             # segundos de grabación antes del toque
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "build", "perf")

# Zonas en fracciones de pantalla (x0, y0, x1, y1). Cada escenario: estado de partida, toque, estado esperado.
# Toque: ("texto", t) / ("desc", d) = centro del elemento; ("encima", t) = 100 px sobre ese texto (miniatura
# de una tarjeta); ("punto", fx, fy) = fracción de pantalla; ("tecla", código) = tecla de Android.
SCENARIOS = {
    "pizarra_abrir": dict(desde="biblioteca", toque=("encima", "{pizarra}"), espera="pizarra",
                          zona=(0.23, 0.24, 0.95, 0.91), contenido=True, grabar=4),
    "pizarra_volver": dict(desde="pizarra", toque=("desc", "Volver a la biblioteca"), espera="biblioteca",
                           zona=(0.17, 0.09, 0.99, 0.97), grabar=4),
    "menu_nuevo_abrir": dict(desde="biblioteca", toque=("texto", "Nuevo"), espera="menu_nuevo",
                             zona=(0.82, 0.08, 0.97, 0.28), grabar=3),
    "menu_nuevo_cerrar": dict(desde="menu_nuevo", toque=("punto", 0.71, 0.53), espera="biblioteca",
                              zona=(0.82, 0.08, 0.97, 0.28), grabar=3),
    "biblioteca_recientes": dict(desde="biblioteca", toque=("texto", "Recientes"), espera="biblioteca",
                                 zona=(0.17, 0.09, 0.99, 0.97), grabar=3),
    "biblioteca_todas": dict(desde="biblioteca", toque=("texto", "Todas"), espera="biblioteca",
                             zona=(0.17, 0.09, 0.99, 0.97), grabar=3),
    "nota_abrir": dict(desde="biblioteca", toque=("encima", "{nota}"), espera="nota",
                       zona=(0.0, 0.0, 1.0, 1.0), grabar=4, nota=True),
    # El menú del bolígrafo (en las notas es un menú de la ventana, el de la salida suave). Se cierra con Atrás:
    # un toque en la hoja podría dibujar.
    "nota_menu_abrir": dict(desde="nota", toque=("desc", "Bolígrafo"), espera="menu_nota",
                            zona=(0.12, 0.12, 0.34, 0.86), grabar=3, nota=True),
    "nota_menu_cerrar": dict(desde="menu_nota", toque=("tecla", "KEYCODE_BACK"), espera="nota",
                             zona=(0.12, 0.12, 0.34, 0.86), grabar=3, nota=True),
    "nota_volver": dict(desde="nota", toque=("desc", "Volver a la biblioteca"), espera="biblioteca",
                        zona=(0.17, 0.09, 0.99, 0.97), grabar=4, nota=True),
}
ORDER = ["pizarra_abrir", "pizarra_volver", "menu_nuevo_abrir", "menu_nuevo_cerrar",
         "biblioteca_recientes", "biblioteca_todas", "nota_abrir", "nota_menu_abrir", "nota_menu_cerrar", "nota_volver"]


class Device:
    def __init__(self, serial, board, note):
        self.serial, self.board, self.note = serial, board, note
        size = self.adb("shell", "wm", "size")
        w, h = map(int, re.findall(r"(\d+)x(\d+)", size)[-1])
        # La app va en horizontal en la tablet; screencap y uiautomator usan la orientación actual.
        self.sw, self.sh = max(w, h), min(w, h)

    def adb(self, *a):
        return subprocess.run(["adb", "-s", self.serial, *a], capture_output=True, text=True).stdout

    def nodes(self):
        self.adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        xml = self.adb("shell", "cat", "/sdcard/ui.xml")
        out = []
        for m in re.finditer(r'<node [^>]*?text="([^"]*)"[^>]*?content-desc="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
            out.append((m.group(1), m.group(2), tuple(map(int, m.groups()[2:]))))
        return out

    def state(self):
        n = self.nodes()
        texts = [t for t, _, _ in n if t]
        if "Importar PDF" in texts and "Pizarra" in texts: return "menu_nuevo"
        if texts[:1] == [self.board]: return "pizarra"
        if texts[:1] == [self.note]:
            return "menu_nota" if "Tipo de trazo" in texts else "nota"
        if "Biblioteca" in texts: return "biblioteca"
        return "otro:" + ",".join(texts[:4])

    def point(self, toque):
        kind = toque[0]
        if kind == "tecla":
            return toque[1]
        if kind == "punto":
            return int(toque[1] * self.sw), int(toque[2] * self.sh)
        target = toque[1].format(pizarra=self.board, nota=self.note)
        for t, d, (x1, y1, x2, y2) in self.nodes():
            if (kind in ("texto", "encima") and t == target) or (kind == "desc" and d == target):
                return ((x1 + x2) // 2, (y1 + y2) // 2) if kind != "encima" else (x1 + 100, y1 - 100)
        return None

    def library_top(self):
        """Lleva la biblioteca arriba (deslizar hacia abajo no abre ni cambia nada), para que se vean las tarjetas de prueba."""
        for _ in range(3):
            self.adb("shell", "input", "swipe", str(self.sw * 6 // 10), str(self.sh * 4 // 10), str(self.sw * 6 // 10), str(self.sh * 9 // 10), "200")
        time.sleep(0.8)

    def gfx(self):
        s = self.adb("shell", "dumpsys", "gfxinfo", PKG)
        num = lambda pat: (lambda m: float(m.group(1)) if m else None)(re.search(pat, s))
        return {"fotogramas": num(r"Total frames rendered: (\d+)"), "lentos_%": num(r"Janky frames: \d+ \(([\d.]+)%\)"),
                "p90_ms": num(r"90th percentile: (\d+)ms"), "p99_ms": num(r"99th percentile: (\d+)ms")}


def frames(mp4, zona):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", mp4, "-vf", f"setpts=N,scale={W}:{H},format=gray",
                          "-fps_mode", "passthrough", "-f", "rawvideo", "-"], capture_output=True).stdout
    ts = [float(x) for x in subprocess.run(["ffprobe", "-v", "error", "-show_entries", "frame=pts_time", "-select_streams", "v",
                                            "-of", "csv=p=0", mp4], capture_output=True, text=True).stdout.split()]
    x0, y0, x1, y1 = int(zona[0] * W), int(zona[1] * H), int(zona[2] * W), int(zona[3] * H)
    n = min(len(raw) // (W * H), len(ts))
    crop = lambda f: bytes(f[y * W + x] for y in range(y0, y1) for x in range(x0, x1))
    return [crop(raw[i * W * H:(i + 1) * W * H]) for i in range(n)], ts[:n]


def analyse(fr, ts, contenido):
    """Métricas de un vídeo ya recortado a la zona. None si no hubo cambio."""
    d = lambda a, b: sum(abs(p - q) for p, q in zip(a, b)) / len(a)
    base, last = fr[0], fr[-1]
    start = next((i for i in range(1, len(fr)) if d(fr[i], base) > 0.5), None)
    if start is None:
        return None
    settled = next(i for i in range(start, len(fr)) if all(d(fr[k], last) < 0.3 for k in range(i, len(fr))))
    steps = [d(fr[i], fr[i - 1]) for i in range(start, settled + 1)]
    r = {"inicio_s": round(ts[start], 3), "estable_ms": round((ts[settled] - ts[start]) * 1000),
         "pasos": sum(1 for s in steps if s > 0.3), "salto": round(max(steps), 1)}
    if contenido:
        final = statistics.pstdev(last)
        c = next(i for i in range(start, len(fr)) if statistics.pstdev(fr[i]) >= 0.9 * final)
        r["contenido_ms"] = round((ts[c] - ts[start]) * 1000)
    return r


def autotest():
    """Comprueba el análisis con vídeos sintéticos: un corte seco y un fundido de 10 fotogramas."""
    ts = [i / 90 for i in range(30)]
    cut = [bytes([0] * 100)] * 10 + [bytes([200] * 100)] * 20
    a = analyse(cut, ts, False)
    assert a["pasos"] == 1 and a["estable_ms"] == 0 and a["salto"] == 200, a
    fade = [bytes([0] * 100)] * 10 + [bytes([20 * k] * 100) for k in range(1, 11)] + [bytes([200] * 100)] * 10
    b = analyse(fade, ts, False)
    assert b["pasos"] == 10 and b["estable_ms"] == round(9 / 90 * 1000) and b["salto"] == 20, b
    assert analyse([bytes([5] * 100)] * 5, ts, False) is None
    grid = [bytes([255] * 100)] * 5 + [bytes([255, 200] * 50)] * 5
    assert analyse(grid, ts, True)["contenido_ms"] == 0
    print("autotest: OK")


def run_scenario(dev, name, label, rep, keep):
    sc = SCENARIOS[name]
    now = dev.state()
    if now != sc["desde"]:
        raise RuntimeError(f"{name}: esperaba «{sc['desde']}» y la pantalla está en «{now}»")
    tap = dev.point(sc["toque"])
    if tap is None:
        raise RuntimeError(f"{name}: no encuentro {sc['toque']}")
    remote = f"/sdcard/an_{name}.mp4"
    dev.adb("shell", "dumpsys", "gfxinfo", PKG, "reset")
    rec = subprocess.Popen(["adb", "-s", dev.serial, "shell", "screenrecord", "--time-limit", str(sc["grabar"]), remote])
    time.sleep(TAP_AT)
    if isinstance(tap, str):
        dev.adb("shell", "input", "keyevent", tap)
    else:
        dev.adb("shell", "input", "tap", str(tap[0]), str(tap[1]))
    rec.wait()
    g = dev.gfx()
    local = os.path.join(OUT, f"{label}_{name}_{rep}.mp4")
    dev.adb("pull", remote, local)
    dev.adb("shell", "rm", "-f", remote)
    fr, ts = frames(local, sc["zona"])
    if not keep:
        os.remove(local)
    m = analyse(fr, ts, sc.get("contenido")) or {"estable_ms": None}
    after = dev.state()
    if after != sc["espera"]:
        raise RuntimeError(f"{name}: tras el toque esperaba «{sc['espera']}» y está en «{after}»")
    return {"version": label, "escenario": name, "rep": rep, **m, **g}


def median(rows, key):
    v = [r[key] for r in rows if r.get(key) is not None]
    return round(statistics.median(v), 1) if v else None


def summary(rows):
    out = {}
    for label in dict.fromkeys(r["version"] for r in rows):
        for name in dict.fromkeys(r["escenario"] for r in rows):
            rs = [r for r in rows if r["version"] == label and r["escenario"] == name]
            if rs:
                out[(label, name)] = {k: median(rs, k) for k in
                                      ("estable_ms", "contenido_ms", "pasos", "salto", "inicio_s", "lentos_%", "p90_ms", "p99_ms")}
    return out


def report(rows, args, labels):
    s = summary(rows)
    names = list(dict.fromkeys(r["escenario"] for r in rows))
    cols = ["estable_ms", "contenido_ms", "pasos", "salto", "inicio_s", "lentos_%", "p90_ms", "p99_ms"]
    lines = [f"# Transiciones · {datetime.datetime.now():%Y-%m-%d %H:%M:%S}", "",
             f"Repeticiones: {args.reps} · medianas · versiones: {', '.join(labels)}", "",
             "| escenario | versión | " + " | ".join(cols) + " |", "|---|---|" + "---|" * len(cols)]
    for n in names:
        for l in labels:
            if (l, n) in s:
                lines.append(f"| {n} | {l} | " + " | ".join("" if s[(l, n)][c] is None else str(s[(l, n)][c]) for c in cols) + " |")
    fails = []
    for n in names:
        last = s.get((labels[-1], n))
        if last and last["estable_ms"] is not None and last["estable_ms"] > args.max_ms:
            fails.append(f"{n}: {last['estable_ms']} ms > {args.max_ms} ms ({labels[-1]})")
        first = s.get((labels[0], n))
        if len(labels) > 1 and first and last:
            if None not in (first["estable_ms"], last["estable_ms"]) and last["estable_ms"] - first["estable_ms"] > args.max_extra_ms:
                fails.append(f"{n}: +{last['estable_ms'] - first['estable_ms']:.0f} ms frente a {labels[0]} (máx. +{args.max_extra_ms})")
            if None not in (first["lentos_%"], last["lentos_%"]) and last["lentos_%"] - first["lentos_%"] > args.max_lentos_extra:
                fails.append(f"{n}: +{last['lentos_%'] - first['lentos_%']:.1f} puntos de fotogramas lentos (máx. +{args.max_lentos_extra})")
    lines += ["", "## Presupuestos", ""] + ([f"- NO CUMPLE: {f}" for f in fails] or ["- Todos cumplen."])
    return "\n".join(lines) + "\n", fails


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--serial", default=None)
    ap.add_argument("--apk", action="append", default=[], help="APK a instalar y medir (repetible: A/B)")
    ap.add_argument("--reps", type=int, default=3)
    ap.add_argument("--solo", default="", help="escenarios separados por comas")
    ap.add_argument("--pizarra", default="zz-prueba-animacionx")
    ap.add_argument("--nota", default="zz-prueba-nota")
    ap.add_argument("--max-ms", type=float, default=250)
    ap.add_argument("--max-extra-ms", type=float, default=30)
    ap.add_argument("--max-lentos-extra", type=float, default=5)
    ap.add_argument("--compilar", action="store_true", help="tras instalar, compila por adelantado (-m speed)")
    ap.add_argument("--guardar-videos", action="store_true")
    ap.add_argument("--listar", action="store_true")
    ap.add_argument("--autotest", action="store_true", help="comprueba el análisis sin tablet")
    args = ap.parse_args()
    if args.autotest:
        autotest()
        return 0
    if args.listar:
        for n in ORDER:
            sc = SCENARIOS[n]
            print(f"{n:22} {sc['desde']} → {sc['espera']}")
        return 0
    serial = args.serial or next((l.split()[0] for l in subprocess.run(["adb", "devices"], capture_output=True, text=True)
                                  .stdout.splitlines()[1:] if l.endswith("device")), None)
    if not serial:
        sys.exit("No hay ninguna tablet conectada por adb.")
    os.makedirs(OUT, exist_ok=True)
    dev = Device(serial, args.pizarra, args.nota)
    wanted = [n for n in ORDER if not args.solo or n in args.solo.split(",")]
    targets = args.apk or [None]
    labels, rows = [], []
    for i, apk in enumerate(targets):
        label = os.path.splitext(os.path.basename(apk))[0] if apk else "instalada"
        label = label if label not in labels else f"{label}-{i}"
        labels.append(label)
        if apk:
            print(f"== instalando {apk}", flush=True)
            if "Success" not in dev.adb("install", "-r", apk):
                sys.exit(f"No se pudo instalar {apk}")
            if args.compilar:
                # Una versión depurable solo se verifica; la no depurable queda compilada como en uso real.
                dev.adb("shell", "cmd", "package", "compile", "-m", "speed", "-f", PKG)
            dev.adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
            time.sleep(5)
        names = list(wanted)
        dev.library_top()
        if dev.point(("texto", args.nota)) is None:
            names = [n for n in names if not SCENARIOS[n].get("nota")]
            print(f"(sin la nota «{args.nota}»: se omiten los escenarios de nota)", flush=True)
        for rep in range(1, args.reps + 1):
            if dev.state() == "biblioteca":
                dev.library_top()
            for n in names:
                try:
                    r = run_scenario(dev, n, label, rep, args.guardar_videos)
                except RuntimeError as e:
                    # Parar antes que tocar algo que no es de la prueba.
                    sys.exit(f"Parado: {e}")
                rows.append(r)
                print(json.dumps(r, ensure_ascii=False), flush=True)
                time.sleep(1.0)
    if not rows:
        sys.exit("No se midió nada: ¿están la biblioteca y las tarjetas de prueba a la vista?")
    stamp = f"{datetime.datetime.now():%Y%m%d-%H%M%S}"
    json.dump(rows, open(os.path.join(OUT, f"transitions-{stamp}.json"), "w"), indent=1, ensure_ascii=False)
    text, fails = report(rows, args, labels)
    open(os.path.join(OUT, f"transitions-{stamp}.md"), "w").write(text)
    print(text)
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
