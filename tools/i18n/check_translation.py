#!/usr/bin/env python3
"""Check a values-XX/strings.xml against the base values/strings.xml.

Fails (exit 1) on: missing or extra keys, placeholder mismatches (%1$s, %d, %%...),
plurals missing 'one'/'other', string-arrays of a different length, and unescaped
apostrophes (an aapt2 error outside a quoted string). Usage:
    check_translation.py app/src/main/res/values/strings.xml app/src/main/res/values-es/strings.xml
"""
import re
import sys
import xml.etree.ElementTree as ET

PH = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z%]")


def load(path):
    out = {}
    for el in ET.parse(path).getroot():
        if el.get("translatable") == "false":
            continue
        name = el.get("name")
        if el.tag == "string":
            out[("string", name)] = ["".join(el.itertext())]
        elif el.tag == "plurals":
            out[("plurals", name)] = {i.get("quantity"): "".join(i.itertext()) for i in el}
        elif el.tag == "string-array":
            out[("array", name)] = ["".join(i.itertext()) for i in el]
    return out


def phs(text):
    return sorted(p for p in PH.findall(text))


def unescaped_apostrophe(text):
    t = text.strip()
    if len(t) >= 2 and t[0] == '"' and t[-1] == '"':
        return False
    return re.search(r"(?<!\\)'", text) is not None


def check(base_path, tr_path):
    base, tr = load(base_path), load(tr_path)
    errors = []
    for k in sorted(set(base) - set(tr)):
        errors.append(f"missing {k[0]} {k[1]}")
    for k in sorted(set(tr) - set(base)):
        errors.append(f"extra {k[0]} {k[1]}")
    for k in sorted(set(base) & set(tr)):
        kind, name = k
        b, t = base[k], tr[k]
        if kind == "plurals":
            for q in ("one", "other"):
                if q not in t:
                    errors.append(f"plurals {name}: no '{q}'")
            want = phs(b["other"])
            for q, text in t.items():
                if phs(text) != want:
                    errors.append(f"plurals {name}[{q}]: placeholders {phs(text)} != {want}")
                if unescaped_apostrophe(text):
                    errors.append(f"plurals {name}[{q}]: unescaped apostrophe")
        else:
            if len(b) != len(t):
                errors.append(f"{kind} {name}: {len(t)} items, base has {len(b)}")
            for bi, ti in zip(b, t):
                if phs(bi) != phs(ti):
                    errors.append(f"{kind} {name}: placeholders {phs(ti)} != {phs(bi)}")
                if unescaped_apostrophe(ti):
                    errors.append(f"{kind} {name}: unescaped apostrophe")
    return base, tr, errors


if __name__ == "__main__":
    base, tr, errors = check(sys.argv[1], sys.argv[2])
    for e in errors:
        print(e)
    print(f"{len(tr)}/{len(base)} entries, {len(errors)} problems")
    sys.exit(1 if errors else 0)
