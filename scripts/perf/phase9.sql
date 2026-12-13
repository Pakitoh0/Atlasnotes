-- El proceso puede conservar el nombre de zygote al arrancar. Localizarlo por el marcador.
WITH app AS (
    SELECT DISTINCT upid FROM slice
    JOIN thread_track ON thread_track.id = slice.track_id
    JOIN thread USING (utid)
    WHERE slice.name = 'AN9.add'
)
SELECT slice.name, COUNT(*) AS samples,
       ROUND(AVG(dur)/1e6, 3) AS mean_ms,
       ROUND(PERCENTILE(dur, 95)/1e6, 3) AS p95_ms
FROM slice
JOIN thread_track ON thread_track.id = slice.track_id
JOIN thread USING (utid)
JOIN app USING (upid)
WHERE dur > 0 AND slice.name IN ('AN9.add', 'eglSwapBuffers', 'AN9.cut', 'AN9.undo', 'AN9.redo')
GROUP BY slice.name;
