# Auditoría del editor nativo (30 dic 2026)

Alcance: lectura del código de `core/editor` y `feature/editor`. **No se compiló Android ni se probó en teléfono ni se compararon exportaciones** (no hay SDK ni videos reales). No es todavía la auditoría completa.

## Estado general
El modelo (`Timeline`) está bien separado y vista previa y exportación salen de la misma función. Los puntos débiles están en la fidelidad, en la pantalla (demasiado grande) y en la falta de pruebas en aparato.

## Comprobado en el código y corregido (sin probar en APK)
| Prioridad | Problema | Solución |
|---|---|---|
| Alta | La reproducción normal usaba la copia de 544p | Original; la copia queda para arrastre, bordes y bloques transformados |
| Alta | La superficie de vista previa tenía tope de 1280 px | 1920 px |
| Alta | El reproductor de arrastre y las copias no desactivaban métricas de Android | Desactivadas |
| Alta | Fuente HEVC/VP9/AV1 exportada en H.264 con un presupuesto pensado para su códec | ×1,5 de bitrate (factor estimado, sin medir) |
| Alta | «Original» recomprimía aun sin cambios | Copia exacta si es un MP4 sin cambios (conserva metadatos; la pantalla lo avisa) |
| Alta | Un borrador que no abría podía quedar pisado al editar | Se guarda una copia `.roto` (aún sin botón para recuperarla) |
| Media | Volumen distinto de 100 sin matriz para más de 2 canales | Matrices hasta 8 canales |
| Media | Cancelar antes de arrancar no impedía exportar; quedaba el temporal | Corregido |
| Media | Las copias y las imágenes congeladas no se borraban | Tope de 1 GB; congeladas se borran al descartar desde el editor |
| Baja | Guardado manual y automático podían escribir a la vez | `@Synchronized` |

## Comprobado y pendiente
- El cabezal se actualiza cada 40 ms (25 veces por segundo): se ve a pasos en videos de 30 o 60 FPS.
- `EditorScreen.kt` (unas 700 líneas) lee la posición arriba del todo: cada avance recompone la pantalla entera. Conviene separar estado de reproducción, herramientas y paneles **antes** de subir la frecuencia del cabezal.
- HDR sale en SDR.
- Fuera del caso sin cambios, todo se recomprime; no hay corte sin recompresión.
- `ExactFrame.kt` está vacío.

## Riesgos (sin confirmar)
- El `ViewModel` por proyecto no se libera al cerrar el editor.
- CompositionPlayer es experimental y sus reproductores internos pueden registrar métricas.
- Sin la copia ligera, el salto exacto en videos con pocos cuadros clave puede ser más lento.

## Plan
1. Compilar en GitHub y probar lo de abajo.
2. Separar `EditorScreen` y mover la posición a un estado propio; cabezal por cuadro de pantalla.
3. Medir exportaciones (original frente a salida: SSIM/VMAF, FPS, color, audio) y ajustar el factor de bitrate.
4. Audio al bitrate de origen, espacio libre, limpieza desde Proyectos.
5. Decidir HDR y corte sin recompresión.

## Probar en el teléfono
1. Abrir un video, reproducir: ¿se ve tan nítido como en la galería? ¿Va fluido?
2. Arrastrar la línea de tiempo y soltar: ¿se aclara la imagen al soltar, sin parpadeo?
3. Exportar sin cambios (Original + Como el original): debe decir «copia exacta».
4. Cortar y exportar un video grabado con el teléfono; comparar con zoom.
5. Girar un bloque y reproducir; bajar el volumen y exportar.

## Segunda pasada (31 dic, sin compilar)
Revisados corte previo, orden y avisos de deshacer. Corregido: aceptar un tiempo sin cambiarlo movía el borde; audio exportado a 192 kbps (antes 128); aviso de espacio insuficiente; las copias se detienen al exportar; borrar un proyecto borra sus imágenes congeladas.
Riesgo nuevo: 192 kbps en audio mono de muy baja frecuencia podría no ser admitido por algún codificador.
Sigue pendiente: fluidez del cabezal y división de `EditorScreen`, HDR, medir exportaciones, probar todo en el teléfono.
