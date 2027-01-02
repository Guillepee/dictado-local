# Decisiones

- Local-first: la inferencia reside exclusivamente en el equipo. El audio no viaja a servidor.
- Android como primer cliente (Kotlin + JNI); escritorio después.
- SpeechEngine es el límite entre motor y aplicación. Los paquetes compatibles con un runtime pueden cambiarse mediante datos; nuevos formatos/runtime requieren un adaptador y una versión de app. No se ejecutará código descargado arbitrariamente.
- Sin servidor en MVP. Sin historial por decisión del usuario. La sincronización opcional de diccionario y preferencias no es prioritaria.
- No guardar grabaciones por defecto. Los modelos son archivos privados. Evitar campos de contraseña, no enviar mensajes automáticamente.

## Camino hacia MVP diario

1. Compilar y probar APK arm64 en Moto G56; medir latencia, RAM, exactitud en español rioplatense.
2. Sesión streaming optativa de TinyASR implementada (0.8.0); captura en bloques de 320 ms, inferencia en hilo separado, vista previa reversible, confirmación final, cancelación y liberación confinada al hilo. Caché de una sola pareja de modelos en el proceso (0.9.0), compartida en ambos modos, con cesión exclusiva, vencimiento configurable tras la liberación, invalidación de archivos, presión de memoria y liberación manual. Solo se conserva el modelo; todas las sesiones de audio son nuevas.
3. UI global propia con AccessibilityService, botón de dictado y permisos explícitos, preservar texto y selección. Evaluar alternativa IME. Validar Android 13–16 y restricciones de micrófono/foreground.
4. Gestor de paquetes (0.12.0): catálogo local de 38 paquetes TinyASR oficiales con hashes/idiomas, selección persistente compartida, validación de carga, importación en espacio personalizado y eliminación de paquetes no activos. Se preserva asr.tzf; Silero VAD es compartido. Las operaciones de archivos no se superponen a sesiones de reconocimiento. Otros runtimes requieren un adaptador registrado.
5. Diccionario: reglas locales optativas tras la puntuación (implementado en 0.6.0); bias del motor queda para una evaluación futura. No incorporar historial.
6. Actualizaciones públicas de GitHub con verificación de SHA-256, versión y firma, instalación confirmada por Android (0.7.0).
7. Escritorio y sincronización opcional, sin inferencia remota.
8. Dictados largos (0.13.0): 300 s en streaming, cola acotada independientemente de la duración; comandos de formato optativos en español, aplicados antes del diccionario. Validar con dictados reales y apps externas.
9. Puntuación española configurable (0.13.1): original, natural (0,75 s) y fluida (1,5 s). Heurística sobre marcas temporales y palabras de continuación; no sustituye al modelo ni garantiza la corrección gramatical. Validar con dictados reales.
10. Sistema de diseño (0.14.0): [VoiceDesign y reglas de UI](design-system.md). Separado de la lógica de inferencia, modelos y actualizaciones.
11. Revisión pendiente de las alertas de Google Play Protect: [plan de diagnóstico y apelación](play-protect.md).

## Criterios de aceptación

- Modo avión: transcripción en español sin red ni audio persistido.
- 20 dictados reales de 5–300 s (streaming; hasta 60 s en modo clásico), términos técnicos incluidos. Medir WER y p50/p95 desde detener a texto final; objetivo p95 < 1 s con streaming, sujeto a benchmark.
- Inserción en aplicación destino sin pérdida de texto ni cambios en campos sensibles.
- Cambiar entre dos paquetes compatibles sin reinstalar; si son motores incompatibles, nuevo adaptador independiente.
