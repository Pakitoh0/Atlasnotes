#!/usr/bin/env python3
"""Scope guard de AtlasNotes: compara BASE...HEAD y clasifica cada ruta según ci/policy.json.

- block: motor, nativo, formato y persistencia. Cualquier cambio falla (salvo excepción exacta).
- review: Gradle, manifiesto, CI, licencias... Se listan para revisión del propietario; no fallan.
- no_delete: borrarlos o renombrarlos falla.
- forbidden_permissions: añadirlos al manifiesto falla; cualquier otro <uses-permission> nuevo pasa a revisión.
En renombres y copias se evalúan las dos rutas.

Uso: check-scope.py --base <rev> [--head <rev>] [--policy ci/policy.json] [--repo .]
Salida: 0 PASS, 1 FAIL, 2 error (base inexistente, política ilegible).
"""
import argparse
import json
import re
import subprocess
import sys

MANIFEST = "app/src/main/AndroidManifest.xml"


def git(repo, *args):
    return subprocess.run(["git", "-C", repo, *args], check=True, capture_output=True).stdout


def changes(repo, base, head):
    """Lista de (estado, [rutas]) a partir de git diff --name-status -z."""
    out = git(repo, "diff", "--name-status", "-z", "-M", "-C", f"{base}...{head}").split(b"\0")
    res, i = [], 0
    while i < len(out) and out[i]:
        st = out[i].decode()
        n = 2 if st[0] in "RC" else 1
        res.append((st[0], [p.decode() for p in out[i + 1:i + 1 + n]]))
        i += 1 + n
    return res


def matches(path, prefixes):
    return any(path == p or (p.endswith("/") and path.startswith(p)) for p in prefixes)


def check(repo, base, head, policy):
    """Devuelve (fallos, revisiones)."""
    exceptions = {e["path"] for e in policy.get("exceptions", [])}
    fail, review = [], []
    for status, paths in changes(repo, base, head):
        for p in paths:
            if p in exceptions:
                review.append(f"{status} {p} (excepción registrada)")
            elif matches(p, policy["block"]):
                fail.append(f"{status} {p}: zona protegida")
            elif matches(p, policy["review"]):
                review.append(f"{status} {p}")
        if status in "DR" and matches(paths[0], policy["no_delete"]):
            fail.append(f"{status} {paths[0]}: no se puede borrar ni renombrar")
    diff = git(repo, "diff", f"{base}...{head}", "--", MANIFEST).decode()
    for perm in re.findall(r'^\+.*<uses-permission[^>]*android:name="([^"]+)"', diff, re.M):
        (fail if perm in policy["forbidden_permissions"] else review).append(f"permiso nuevo {perm}")
    return fail, review


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", required=True)
    ap.add_argument("--head", default="HEAD")
    ap.add_argument("--policy", default="ci/policy.json")
    ap.add_argument("--repo", default=".")
    a = ap.parse_args()
    try:
        with open(a.policy) as f:
            policy = json.load(f)
        git(a.repo, "rev-parse", "--verify", f"{a.base}^{{commit}}")
    except (OSError, ValueError, subprocess.CalledProcessError) as e:
        print(f"ERROR: {getattr(e, 'stderr', None) or e}", file=sys.stderr)
        return 2
    fail, review = check(a.repo, a.base, a.head, policy)
    for line in review:
        print(f"REVIEW  {line}")
    for line in fail:
        print(f"FAIL    {line}")
    print(f"scope: {'FAIL' if fail else 'PASS'} ({len(fail)} bloqueos, {len(review)} para revisión)")
    return 1 if fail else 0


if __name__ == "__main__":
    sys.exit(main())
