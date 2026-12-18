#!/usr/bin/env python3
"""Verifica el APK release antes de publicarlo.

- Manifiesto fusionado (aapt2 badging): paquete local.atlasnotes.app, no depurable, sin permisos prohibidos
  por ci/policy.json y, con --version, el versionName esperado.
- Contenido: bibliotecas JNI de las tres ABI y avisos de licencias (XNotes y terceros).
- R8: las clases de ONNX Runtime que el JNI busca por nombre siguen enteras y sin renombrar.
- Con --apksigner: firma válida (esquema v2 o superior) y huella SHA-256 del certificado.
- Escribe en --out: SHA256SUMS.txt, release-info.json y summary.md.

Uso: check-release.py --apk RUTA --mapping mapping.txt --aapt2 RUTA --out DIR [--version X.Y.Z] [--apksigner RUTA]
Salida: 0 PASS, 1 FAIL.
"""
import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import zipfile

PACKAGE = "local.atlasnotes.app"
ABIS = ("arm64-v8a", "armeabi-v7a", "x86_64")
REQUIRED_FILES = {f"lib/{abi}/libatlasnotes_{b}.so" for abi in ABIS for b in ("pdf", "ts")} | {
    "lib/arm64-v8a/libonnxruntime4j_jni.so",
    "assets/licenses/xnotes.txt",
    "assets/licenses/third-party.txt",
}
# libonnxruntime4j_jni.so las busca con FindClass: si R8 las quita o renombra, el reconocimiento falla.
JNI_CLASSES = ("ai.onnxruntime.TensorInfo", "ai.onnxruntime.OrtException", "ai.onnxruntime.OnnxTensor",
               "ai.onnxruntime.OnnxSequence", "ai.onnxruntime.OnnxMap", "ai.onnxruntime.NodeInfo")


def badging_problems(text, forbidden, version=None):
    problems = []
    m = re.search(r"^package: name='([^']*)'.*?versionName='([^']*)'", text, re.M)
    if not m:
        return ["aapt2 no muestra el paquete"]
    if m.group(1) != PACKAGE:
        problems.append(f"paquete {m.group(1)}, se esperaba {PACKAGE}")
    if version is not None and m.group(2) != version:
        problems.append(f"versionName {m.group(2)}, la etiqueta dice {version}")
    if re.search(r"^application-debuggable", text, re.M):
        problems.append("el APK es depurable")
    for perm in re.findall(r"^uses-permission: name='([^']*)'", text, re.M):
        if perm in forbidden:
            problems.append(f"permiso prohibido: {perm}")
    return problems


def mapping_problems(text):
    kept = {}
    for line in text.splitlines():
        if line and not line[0].isspace() and " -> " in line:
            src, dst = line.rstrip(":").split(" -> ", 1)
            kept[src] = dst
    return [f"R8 ha quitado o renombrado {c}" for c in JNI_CLASSES if kept.get(c) != c]


def signature(apksigner, apk):
    r = subprocess.run([apksigner, "verify", "--verbose", "--print-certs", apk], capture_output=True, text=True)
    if r.returncode != 0:
        return None, ["firma no válida: " + (r.stderr or r.stdout).strip()[:300]]
    out = r.stdout
    if not re.search(r"Verified using v[2-4] scheme \(APK Signature Scheme v[2-4]\): true", out):
        return None, ["falta la firma v2 o superior"]
    m = re.search(r"certificate SHA-256 digest: ([0-9a-f]{64})", out)
    return (m.group(1) if m else None), ([] if m else ["sin huella del certificado"])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True)
    ap.add_argument("--mapping", required=True)
    ap.add_argument("--aapt2", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--version")
    ap.add_argument("--apksigner")
    ap.add_argument("--policy", default=os.path.join(os.path.dirname(__file__), "../../ci/policy.json"))
    ap.add_argument("--sha", default=os.environ.get("GITHUB_SHA", "local"))
    a = ap.parse_args()

    with open(a.policy) as f:
        forbidden = set(json.load(f)["forbidden_permissions"])
    problems = []
    if not os.path.isfile(a.apk):
        problems.append(f"falta el APK {a.apk}")
    else:
        r = subprocess.run([a.aapt2, "dump", "badging", a.apk], capture_output=True, text=True)
        problems += badging_problems(r.stdout, forbidden, a.version) if r.returncode == 0 else ["aapt2 no puede leer el APK"]
        try:
            with zipfile.ZipFile(a.apk) as z:
                names = {e.filename for e in z.infolist() if e.file_size}
            problems += [f"falta {p}" for p in sorted(REQUIRED_FILES - names)]
        except zipfile.BadZipFile:
            problems.append("APK ilegible")
    if os.path.isfile(a.mapping):
        with open(a.mapping) as f:
            problems += mapping_problems(f.read())
    else:
        problems.append(f"falta el mapping de R8 {a.mapping}")
    cert = None
    if a.apksigner and not problems:
        cert, sig = signature(a.apksigner, a.apk)
        problems += sig

    os.makedirs(a.out, exist_ok=True)
    info = {"commit": a.sha, "variant": "release", "signed": bool(cert), "status": "FAIL" if problems else "PASS"}
    if os.path.isfile(a.apk):
        with open(a.apk, "rb") as f:
            info["sha256"] = hashlib.sha256(f.read()).hexdigest()
        info["file"], info["bytes"] = os.path.basename(a.apk), os.path.getsize(a.apk)
        with open(os.path.join(a.out, "SHA256SUMS.txt"), "w") as f:
            f.write(f"{info['sha256']}  {info['file']}\n")
    if cert:
        info["certificate_sha256"] = cert
    with open(os.path.join(a.out, "release-info.json"), "w") as f:
        json.dump(info, f, indent=2)
    summary = [f"## APK release · `{a.sha[:12]}`", "",
               f"- Comprobación: **{info['status']}**" + (f" ({info['bytes'] / 1e6:.1f} MB, sha256 `{info['sha256'][:16]}…`)" if "sha256" in info else ""),
               f"- Firma: {'certificado `' + cert + '`' if cert else 'sin firmar' if not a.apksigner else 'no verificada'}"]
    summary += [f"- Problema: {p}" for p in problems]
    with open(os.path.join(a.out, "summary.md"), "w") as f:
        f.write("\n".join(summary) + "\n")
    print("\n".join(summary))
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
