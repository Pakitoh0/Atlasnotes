#!/usr/bin/env python3
"""Scope guard de AtlasNotes: compara BASE...HEAD y clasifica cada ruta según ci/policy.json.

- Las rutas del motor y los datos generan avisos informativos.
- review: Gradle, manifiesto, CI, licencias... Se listan para revisión del propietario; no fallan.
- no_delete: borrarlos o renombrarlos falla.
- forbidden_permissions: añadirlos al manifiesto falla; cualquier otro <uses-permission> nuevo pasa a revisión.
En renombres y copias se evalúan las dos rutas.

Uso: check-scope.py --base <rev> [--head <rev> | --worktree] [--notify] [--policy ci/policy.json] [--repo .]
Salida: 0 PASS, 1 FAIL, 2 error (base inexistente, política ilegible).
"""
import argparse
import html
import json
import os
import re
import subprocess
import sys

MANIFEST = "app/src/main/AndroidManifest.xml"


def git(repo, *args):
    return subprocess.run(["git", "-C", repo, *args], check=True, capture_output=True).stdout


def changes(repo, revision, worktree):
    """Lista de (estado, [rutas]) a partir de git diff --name-status -z."""
    out = git(repo, "diff", "--name-status", "-z", "-M", "-C", revision, "--").split(b"\0")
    res, i = [], 0
    while i < len(out) and out[i]:
        st = out[i].decode()
        n = 2 if st[0] in "RC" else 1
        res.append((st[0], [p.decode() for p in out[i + 1:i + 1 + n]]))
        i += 1 + n
    if worktree:
        new = git(repo, "ls-files", "--others", "--exclude-standard", "-z")
        res.extend(("A", [p.decode()]) for p in new.split(b"\0") if p)
    return res


def matches(path, prefixes):
    return any(path == p or (p.endswith("/") and path.startswith(p)) for p in prefixes)


def check(repo, base, head, policy, worktree=False):
    """Devuelve (fallos, revisiones)."""
    revision = git(repo, "merge-base", base, head).decode().strip() if worktree else f"{base}...{head}"
    fail, review = [], []
    for status, paths in changes(repo, revision, worktree):
        for p in paths:
            if matches(p, policy["review"]):
                review.append(f"{status} {p}")
        if status in "DR" and matches(paths[0], policy["no_delete"]):
            fail.append(f"{status} {paths[0]}: no se puede borrar ni renombrar")
    diff = git(repo, "diff", revision, "--", MANIFEST).decode()
    for line in re.findall(r'^\+.*<uses-permission[^>]*>', diff, re.M):
        perm = re.search(r'android:name="([^"]+)"', line)
        if not perm:
            continue
        if 'tools:node="remove"' in line:
            # Taking a library's permission out of the merged manifest is the opposite of adding it.
            review.append(f"permiso retirado {perm.group(1)}")
            continue
        (fail if perm.group(1) in policy["forbidden_permissions"] else review).append(f"permiso nuevo {perm.group(1)}")
    return fail, review


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", required=True)
    target = ap.add_mutually_exclusive_group()
    target.add_argument("--head", default="HEAD")
    target.add_argument("--worktree", action="store_true")
    ap.add_argument("--notify", action="store_true")
    ap.add_argument("--policy", default="ci/policy.json")
    ap.add_argument("--repo", default=".")
    a = ap.parse_args()
    try:
        with open(a.policy) as f:
            policy = json.load(f)
        git(a.repo, "rev-parse", "--verify", f"{a.base}^{{commit}}")
        fail, review = check(a.repo, a.base, a.head, policy, a.worktree)
    except (OSError, ValueError, subprocess.CalledProcessError) as e:
        print(f"ERROR: {getattr(e, 'stderr', None) or e}", file=sys.stderr)
        return 2
    for line in review:
        safe = line.replace("\r", "\\r").replace("\n", "\\n")
        print(f"REVIEW  {safe}")
        if os.getenv("GITHUB_ACTIONS") == "true":
            print("::warning title=AtlasNotes::" + safe.replace("%", "%25"))
    if review and a.notify:
        body = "\n".join(html.escape(line) for line in review[:5])
        if len(review) > 5:
            body += f"\nY {len(review) - 5} más en la terminal."
        try:
            subprocess.run(["notify-send", "AtlasNotes · Cambios detectados", body],
                           timeout=3, check=True, capture_output=True)
        except (OSError, subprocess.SubprocessError):
            print("Aviso de escritorio no disponible. Consulta la lista anterior.", file=sys.stderr)
    for line in fail:
        print(f"FAIL    {line}")
    print(f"scope: {'FAIL' if fail else 'PASS'} ({len(fail)} bloqueos, {len(review)} para revisión)")
    return 1 if fail else 0


if __name__ == "__main__":
    sys.exit(main())
