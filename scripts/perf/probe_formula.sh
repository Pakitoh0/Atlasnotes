#!/usr/bin/env bash
# Ejecutar solo en la tablet autorizada, con el APK debug y el de androidTest ya instalados.
set -euo pipefail
model=${1:?Indica la carpeta del modelo TexTeller int8}
samples=${2:?Indica la carpeta de recortes sintéticos con truth.tsv}
package=local.atlasnotes.app.debug
probe=cache/an803-probe
files=(truth.tsv)
while IFS=$'\t' read -r name expected || [[ -n "$name" ]]; do
    [[ "$name" =~ ^[0-9]+\.png$ && -n "$expected" && -f "$samples/$name" ]] || exit 2
    files+=("$name")
done < "$samples/truth.tsv"
(( ${#files[@]} > 1 ))
# mkdir sin -p evita sobrescribir una carpeta preexistente.
adb shell run-as "$package" mkdir "$probe"
cleanup() {
    adb shell run-as "$package" rm -r "$probe"
}
trap cleanup EXIT
tar -C "$model" --transform='s|^onnx/encoder_model_int8.onnx$|formula/encoder.onnx|;s|^onnx/decoder_model_int8.onnx$|formula/decoder.onnx|;s|^tokenizer.json$|formula/tokenizer.json|' \
    -chf - onnx/encoder_model_int8.onnx onnx/decoder_model_int8.onnx tokenizer.json \
    -C "$samples" "${files[@]}" | adb shell -T run-as "$package" tar -xf - -C "$probe"
if [[ -n "${4:-}" ]]; then
    tar -C "$4" -chf - latin.onnx -C "$samples/.." lines evaluation | adb shell -T run-as "$package" tar -xf - -C "$probe"
fi
result=$(adb shell am instrument -w -r "$package.test/com.atlasnotes.formula.FormulaProbe")
printf '%s\n' "$result"
grep -q '^INSTRUMENTATION_CODE: -1$' <<<"$result"
if [[ -n "${3:-}" ]]; then
    mkdir -p "$3"
    for name in "${files[@]:1}"; do
        adb exec-out run-as "$package" cat "$probe/render-$name" > "$3/render-$name"
    done
fi
