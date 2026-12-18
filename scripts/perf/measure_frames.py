#!/usr/bin/env python3
"""Mide fotogramas del lienzo infinito en la tablet (SM-X400, 90 Hz) con un lienzo de gen_canvas.py.

Uso: measure_frames.py NOMBRE [--wait S (carga, por defecto 30)] [--secs S] [--serial ID]
  NOMBRE   lienzo de la biblioteca (p. ej. QA-L2). Debe estar ya en Notes/ de la tablet.
Método: `dumpsys SurfaceFlinger --timestats` (el `--latency` de LEARNINGS.md ya no da datos en Android 17): se limpia,
se hace el gesto y se lee el histograma present2present de la capa SurfaceView de la app, sin el límite de ~128
fotogramas. Los percentiles son el cubo de 1 ms donde caen; intervalos > 100 ms son reposo entre gestos y no cuentan. La tablet debe estar
desbloqueada. Abre el lienzo, hace «Ajustar todo» (todo a la vista) y mide dos gestos:
  mover: el dedo desplaza   |   tinta: el lápiz (input stylus) dibuja trazos nuevos (descartar el lienzo después).
"""
import argparse, re, subprocess, time

PKG = "local.atlasnotes.app.debug"
VSYNC_MS = 1000 / 90

def adb(*a, serial=None, check=False):
    cmd = ["adb"] + (["-s", serial] if serial else []) + list(a)
    return subprocess.run(cmd, capture_output=True, text=True).stdout

def find_text(serial, text):
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", serial=serial)
    xml = adb("shell", "cat", "/sdcard/ui.xml", serial=serial)
    m = re.search(r'text="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(text), xml)
    return tuple(map(int, m.groups())) if m else None

def percentile_hist(hist, q):
    """hist: [(ms, n)] ordenado; devuelve el cubo (ms) donde cae el cuantil q."""
    total = sum(n for _, n in hist)
    acc = 0
    for ms, n in hist:
        acc += n
        if total and acc >= q * total:
            return ms
    return float("nan")

def timestats(serial):
    """Histograma present2present de la capa SurfaceView de la app con más fotogramas desde el último -clear.

    `--latency` ya no da datos en Android 17; `--timestats` acumula sin el límite de ~128 fotogramas.
    """
    out = adb("shell", "dumpsys", "SurfaceFlinger", "--timestats", "-dump", serial=serial)
    best = None
    for block in out.split("layerName = ")[1:]:
        name = block.splitlines()[0]
        if PKG not in name or "SurfaceView" not in name or "BLAST" not in name:
            continue
        frames = int(re.search(r"totalFrames = (\d+)", block).group(1))
        m = re.search(r"present2present histogram is as below:\n(.*)\n", block)
        hist = [(int(k), int(v)) for k, v in re.findall(r"(\d+)ms=(\d+)", m.group(1))] if m else []
        fps = re.search(r"averageFPS = ([\d.]+)", block)
        if best is None or frames > best[0]:
            best = (frames, hist, float(fps.group(1)) if fps else float("nan"))
    return best

def gesture(serial, kind, secs):
    end, i = time.time() + secs, 0
    while time.time() < end:
        x0, x1 = (500, 1500) if i % 2 == 0 else (1500, 500)
        if kind == "mover":
            adb("shell", "input", "swipe", str(x0), "800", str(x1), "800", "300", serial=serial)
        else:
            adb("shell", "input", "stylus", "swipe", str(x0), str(500 + (i % 5) * 60), str(x1), str(600 + (i % 5) * 60), "300", serial=serial)
        i += 1

def measure(serial, kind, secs):
    adb("shell", "dumpsys", "SurfaceFlinger", "--timestats", "-enable", "-clear", serial=serial)
    gesture(serial, kind, secs)
    got = timestats(serial)
    if not got or not got[0]:
        raise SystemExit("sin fotogramas de la capa SurfaceView de la app: ¿está el lienzo abierto?")
    frames, hist, fps = got
    live = [(ms, n) for ms, n in hist if ms <= 100]   # más de 100 ms es reposo entre gestos
    n = sum(c for _, c in live)
    return {"frames": frames, "fps": fps, "n": n, "p50": percentile_hist(live, .5), "p95": percentile_hist(live, .95),
            "p99": percentile_hist(live, .99), "lentos": sum(c for ms, c in live if ms >= 2 * VSYNC_MS),
            "pausas": sum(c for ms, c in hist if ms > 100)}  # reposo entre gestos o fotogramas de más de 100 ms

def main():
    ap = argparse.ArgumentParser(); ap.add_argument("name"); ap.add_argument("--wait", type=int, default=30)  # L4 tarda ~23 s en cargar
    ap.add_argument("--secs", type=int, default=20); ap.add_argument("--serial")
    a = ap.parse_args(); s = a.serial
    adb("shell", "am", "force-stop", PKG, serial=s); adb("shell", "am", "start", "-n", PKG + "/com.xnotes.MainActivity", serial=s)
    time.sleep(5)
    b = find_text(s, a.name)
    if not b:
        raise SystemExit("no veo «%s» en la biblioteca" % a.name)
    t0 = time.time()
    adb("shell", "input", "tap", str((b[0] + b[2]) // 2), str(b[1] - 120), serial=s)
    time.sleep(a.wait)
    adb("shell", "input", "tap", "2057", "42", serial=s); time.sleep(1)       # menú ⋯
    adb("shell", "input", "tap", "1803", "270", serial=s); time.sleep(2)      # «Ajustar todo»
    adb("shell", "input", "keyevent", "KEYCODE_BACK", serial=s); time.sleep(2)  # cierra el menú
    for kind in ("mover", "tinta"):
        r = measure(s, kind, a.secs)
        print("%s | %s | n=%d | p50 %s ms | p95 %s ms | p99 %s ms | lentos(>=2 vsync) %d | >100ms %d | fotogramas %d | fps medios %.0f" %
              (a.name, kind, r["n"], r["p50"], r["p95"], r["p99"], r["lentos"], r["pausas"], r["frames"], r["fps"]))

if __name__ == "__main__":
    main()
