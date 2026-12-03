# ADR 0001 — Base XNotes y Claude Code como único agente

- Estado: aceptado (propietario, plan.md rev. 3.1, 2026-12-03)
- Decisión: AtlasNotes evoluciona el fork de XNotes (upstream shardulvs/xnotes-android, base `f2110141`). No se importa código de Folio ni se usa otro proyecto como donante. Claude Code es el único agente; no se usa Codex.
- Consecuencias: instrucciones activas con Folio, Codex o «proyecto desde cero» quedan sin efecto (historial en Git). Cambios de motor, formato, dependencias o permisos exigen ADR y autorización.
