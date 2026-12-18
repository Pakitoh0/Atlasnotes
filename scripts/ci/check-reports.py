#!/usr/bin/env python3
"""Verifica los resultados de una ejecución y escribe la evidencia trazable.

- Tests: suma los JUnit XML; falla si hay fallos/errores, si no hay informes o si hay menos de --min-tests.
  Cero tests nunca es PASS.
- APK: debe existir; con --since, además no puede ser anterior a esa marca (para candidatos
  reconstruidos). Si Gradle lo reutiliza por estar al día, se acepta sin --since.
- Escribe en --out: build-info.json, SHA256SUMS.txt y summary.md.

Uso: check-reports.py --junit DIR --min-tests N --apk RUTA --out DIR [--since EPOCH] [--sha SHA] [--run ID]
Salida: 0 PASS, 1 FAIL.
"""
import argparse
import glob
import hashlib
import json
import os
import sys
import xml.etree.ElementTree as ET
import zipfile


def junit_totals(directory):
    t = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0, "files": 0}
    for path in glob.glob(os.path.join(directory, "**", "*.xml"), recursive=True):
        root = ET.parse(path).getroot()
        for suite in [root] if root.tag == "testsuite" else root.iter("testsuite"):
            for k in ("tests", "failures", "errors", "skipped"):
                t[k] += int(suite.get(k, 0))
        t["files"] += 1
    return t


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--junit", required=True)
    ap.add_argument("--min-tests", type=int, required=True)
    ap.add_argument("--apk", required=True)
    ap.add_argument("--since", type=float, default=0, help="epoch opcional: el APK no puede ser anterior")
    ap.add_argument("--out", required=True)
    ap.add_argument("--sha", default=os.environ.get("GITHUB_SHA", "local"))
    ap.add_argument("--run", default=os.environ.get("GITHUB_RUN_ID", "PENDING"))
    ap.add_argument("--variant", default="debug")
    a = ap.parse_args()

    problems = []
    t = junit_totals(a.junit)
    if t["files"] == 0 or t["tests"] == 0:
        tests = "NO_TESTS"
        problems.append("no hay resultados JUnit")
    elif t["failures"] or t["errors"]:
        tests = "FAIL"
        problems.append(f"{t['failures']} fallos y {t['errors']} errores")
    elif t["tests"] < a.min_tests:
        tests = "FAIL"
        problems.append(f"{t['tests']} tests, mínimo {a.min_tests}")
    else:
        tests = "PASS"

    apk = {"status": "FAIL"}
    if not os.path.isfile(a.apk):
        problems.append(f"falta el APK {a.apk}")
    elif os.path.getmtime(a.apk) < a.since:
        problems.append("el APK es de una compilación anterior")
    else:
        required = {
            f"lib/{abi}/libatlasnotes_{bridge}.so"
            for abi in ("arm64-v8a", "armeabi-v7a", "x86_64")
            for bridge in ("pdf", "ts")
        }
        try:
            with zipfile.ZipFile(a.apk) as archive:
                missing = required.difference(entry.filename for entry in archive.infolist() if entry.file_size)
            if missing:
                problems.append("faltan bibliotecas JNI en el APK: " + ", ".join(sorted(missing)))
            else:
                with open(a.apk, "rb") as f:
                    digest = hashlib.sha256(f.read()).hexdigest()
                apk = {"status": "PASS", "file": os.path.basename(a.apk), "bytes": os.path.getsize(a.apk), "sha256": digest}
        except zipfile.BadZipFile:
            problems.append("APK ilegible")

    os.makedirs(a.out, exist_ok=True)
    info = {"commit": a.sha, "ci_run": a.run, "variant": a.variant, "tests": {"status": tests, **t}, "apk": apk}
    with open(os.path.join(a.out, "build-info.json"), "w") as f:
        json.dump(info, f, indent=2)
    if apk["status"] == "PASS":
        with open(os.path.join(a.out, "SHA256SUMS.txt"), "w") as f:
            f.write(f"{apk['sha256']}  {apk['file']}\n")
    summary = [f"## AtlasNotes CI · `{a.sha[:12]}`", "",
               f"- Tests JVM: **{tests}** ({t['tests']} ejecutados, {t['failures']} fallos, {t['errors']} errores, {t['skipped']} omitidos; mínimo {a.min_tests})",
               f"- APK {a.variant}: **{apk['status']}**" + (f" ({apk['bytes'] / 1e6:.1f} MB, sha256 `{apk['sha256'][:16]}…`)" if apk["status"] == "PASS" else ""),
               "- Pruebas físicas (S Pen, guardar/reabrir, rendimiento): PENDIENTE"]
    summary += [f"- Problema: {p}" for p in problems]
    with open(os.path.join(a.out, "summary.md"), "w") as f:
        f.write("\n".join(summary) + "\n")
    print("\n".join(summary))
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
