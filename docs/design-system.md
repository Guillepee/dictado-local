# Voice — sistema de diseño

A partir de 0.14.0 toda vista propia de Android usa `VoiceDesign.kt` y los recursos de `res/values/voice.xml`. No añadir estilos aislados en los controladores de cada funcionalidad.

## Identidad y tokens

- Azul Francia `#1746D1`: acción principal, iconos, estado activo, foco.
- Blanco `#FFFFFF`: fondo y texto sobre azul/rojo.
- Tinta `#0B0D12`: texto principal; gris `#526176`: texto secundario.
- Superficie `#EFF2F6` y azul suave `#EAF0FF`: agrupación o selección.
- Bordes `#CBD2DC`: separadores y estados desactivados.
- Rojo `#A72C2F`: detener grabación o confirmar una acción destructiva.
- Los colores se definen en XML con nombres semánticos; leerlos desde VoiceDesign.

Tipografía: sans-serif de Android, tamaños en sp (adaptables al tamaño de texto del sistema).

| Rol | Tamaño | Peso |
|---|---:|---|
| Display / nombre Voice | 46 | negrita |
| Título de pantalla | 25 | negrita |
| Título de diálogo | 22 | negrita |
| Título de sección | 17 | negrita |
| Texto | 16 | normal |
| Texto secundario | 14 | normal |
| Botón | 15 | negrita |

Escala de separación (dp): 4, 8, 12, 16, 20, 24. Radio: 10 para chips, 14 para controles, 18 para tarjetas, 24 para diálogos. Objetivo de toque mínimo 48 dp. Mantener el botón flotante de 48 dp de área interactiva; el control de cancelar compacto existente conserva su tamaño.

Iconos: Lucide 0.456.0, 24 dp, trazo 2, extremos redondeados, vectores originales adaptados a VectorDrawable. La marca y STOP de Voice son recursos propios. No redibujar iconos Lucide a mano. Licencia en `res/raw/lucide_license.txt`.

## Componentes

- `design.text(..., TextRole)`: jerarquía de texto.
- `design.button(..., Action)`: primario relleno, secundario delineado, destructivo rojo. Estado desactivado, seleccionado y respuesta visual al toque centralizados.
- `design.field(...)`: campos y foco.
- `design.panel()`, `design.section()`, `design.rounded()`, `design.divider()`, `design.toggle()`: superficies, agrupación y controles.
- `design.listAdapter()`, `design.catalogAdapter()`: listas y selección.
- `design.dialog()`: constructor común sobre AlertDialog; conserva callbacks, selección nativa, teclado, atrás y cancelación. Usar `setDestructiveButton` para una confirmación irreversible.
- `design.commandGuide()`: guía de referencia agrupada, desplazable, con salida de cada comando visible.
- `design.recordBackground()`, `design.overlayButton()`, `design.circle()`, `design.stopSquare()`: estado de grabación y flotante.

## Reglas para nuevas vistas

Priorizar una acción por pantalla o diálogo; distinguir las acciones secundarias. Usar los roles tipográficos y espacios existentes en vez de crear variantes locales; un nuevo componente de uso repetido debe integrarse en VoiceDesign. Mantener recursos XML de respaldo alineados con los tokens Kotlin. No cambiar colores/forma de la marca sin aprobación. No incorporar estados o botones que no tengan función.

Permisos, selector de archivos, instalador y Play Protect son interfaces del sistema Android y no deben reemplazarse ni imitarse. El sistema de diseño no modifica la inferencia local ni guarda audio, textos o historial.

## Validación de una nueva vista

- Ejecutar `python3 scripts/check-design.py` (comprueba que no se añadan constructores de diálogos ni colores aislados y valida los XML). Compilar con las pruebas habituales.
- Revisar en un teléfono real: pantalla principal, grabación, ajuste expandido, guía de comandos, selección de idioma/caché/puntuación, catálogo y diccionario, confirmaciones y actualizador.
- Comprobar teclado, atrás/cancelar, orientación, tamaños de texto aumentados, scroll, contraste y que no se corten botones. Mantener estados de carga y errores legibles.
- Revisar cada cambio de icono contra el vector original. Si no se dispone de emulador ni teléfono, marcar la revisión visual como pendiente en lugar de afirmar que se ha verificado.
