# Adentro: traspaso (actualizado 2 ene 2027)

Este archivo se mantiene corto: **se reescribe el estado, no se apilan entradas**. La historia está en `android/docs/HISTORIAL.md` (consultar solo si hace falta). Pedir siempre el ZIP más reciente.

## Criterios del usuario
Solución de raíz, sin parches. Prioridad: video, en el APK nativo (`android/`). Idioma: español. No afirmar que algo funciona sin probarlo. Sin permisos de red. La web puede quedar atrás; no borrarla. El APK viejo (`apk/`, `apk.yml`) se eliminó del repositorio por decisión del usuario; está en el historial de Git.

## Estado
- **2 ene 2027, ocultos en toda la app (reglas probadas fuera de Gradle; app sin compilar ni probar):** `core/media` entrega solo lo visible (`visibleMedia`, `LibraryState.items`; `queryMedia` es interna). Lo metido en un oculto también se oculta (`AlbumRules.kt`). Proyectos y análisis con archivos ocultos no se muestran (`concealment`). Pantallas nuevas: usar `visibleMedia`/`MediaPicker`/`MultiMediaPicker` y, para enlaces guardados, `concealment`; nunca el selector de Android (el flujo de GitHub lo rechaza).
- **31 dic, vista original y calidad (núcleo probado; pantallas sin compilar ni probar):** Lona → «Vista al editar» (preferencia `vista-original`, fuera del proyecto). `previewComposition` y `composition` (exportar) van separadas. «Calidad original» (`ExportPlan.kt`) copia el archivo, la imagen o el sonido cuando no cambian; si no, bitrate ×2 y AAC 256 kbps. Además (sin compilar ni probar): recorte con `experimentalSetTrimOptimizationEnabled` y unión de videos de formato idéntico sin recodificar, ambos con respaldo que recodifica; HDR se conserva (HEVC) si todo el archivo es HDR; el lienzo crece hasta 3840 para no encoger; opción HEVC. Falta comparar en el teléfono. Un exportado de 428×480 salió a 416×464 (Media3 reescala si el codificador no acepta la medida): ahora se rellena hasta múltiplos de 16 sin reescalar (`encodable`). Comparador: «Copiar datos».
- **31 dic, color de bordes (sin compilar ni probar):** es solo de la vista previa (ayuda visual, el usuario ve poco con tema oscuro); se guarda para todos los proyectos. Lo exportado lleva borde negro.
- **31 dic, compilado y probado por el usuario: «todo bien».** Después (sin compilar): el editor sigue el tema claro/oscuro, color de los bordes (`ColorBorders.kt`) y girar o voltear conserva el encuadre.
- **31 dic, unir videos (sin compilar ni probar en teléfono):** el primer bloque fija proporción y resolución; los demás se ajustan a él (con bordes si hace falta).
- **31 dic, Proyectos (sin compilar ni probar):** el proyecto sin portada abría bien; la portada se saca del video si Android no da miniatura. Si falta algún video, sale como roto y al tocarlo ofrece borrarlo.
- **31 dic, 2ª ronda de encuadre (sin compilar ni probar en teléfono):** el marco sale cuando el cuadro completo ya está; «Quitar bordes» sigue mientras la orilla sea más de la mitad negra (máx. 45 % por lado); Proyectos guarda su portada y abrir no cambia la fecha. Pendiente saber por qué un proyecto viejo no muestra portada (posible pérdida de acceso al video compartido).
- **31 dic, encuadre y corte previo (sin compilar ni probar en teléfono):** la recarga se tapa con el cuadro visible; tocar el video reproduce en Encuadre; pausar en Corte previo ya no vuelve a buscar; «Quitar bordes» detecta franjas negras o blancas con letras encima (prueba `TextBordersTest`, pasada con imágenes generadas).
- **30 dic, auditoría del editor (sin compilar ni probar):** correcciones de fidelidad, privacidad, exportación y limpieza. Detalle, pendientes y pruebas en `android/docs/AUDITORIA-EDITOR.md`.
- **31 dic, auditoría de exportación (sin compilar ni probar):** el aviso final dice el tamaño real; bitrate calculado si falta; «Como el original» con 25 % de margen. HDR sale en SDR. Falta comparar un archivo exportado con su original.
- **31 dic, escala de la tira (sin compilar ni probar):** 30 dp por segundo al abrir (antes 60), como InShot; marcas cada 2 s.
- **31 dic, corte previo como la foto (sin compilar ni probar):** solo ✓, tiempos tocables, pestañas grandes, fotograma ant./sig., ▶ sobre el video. Atrás descarta.
- **31 dic, arrastre (sin compilar ni probar):** copia en múltiplos de 16 para evitar el corrimiento; sin letreros; modo de pruebas (5 toques en el tiempo): Copia, Original, Sin capa, Superficie directa.
- **30 dic, proyectos separados (sin compilar ni probar):** cada edición nueva tiene su propio id; el mismo video puede estar en varios proyectos. Solo Proyectos continúa una edición.
- **30 dic, 10 mejoras (sin compilar ni probar):** corte previo con reproducción, barra, flechas verdes y recortado atenuado (`Clip.originMs`); avisos de deshacer/rehacer/sonido (`Changes.kt`); duración sujeta al bloque; se suelta la selección al salir del bloque.
- **30 dic, rediseño parte 3 (sin compilar ni probar):** Herramientas, Proyectos y grupos de Duplicados en tarjetas, carpetas con miniatura, tema en Ajustes como botones. Las partes 1 y 2 compilaron. Falta: Exportar como pantalla aparte, visor, comparar, Comprimir, iconos de la barra y de las tarjetas.
- **30 dic, rediseño parte 2 (sin compilar ni probar):** Álbumes (`gallery/Albums.kt`) con portadas, buscador, filtros, orden, fijar, cambiar portada y ocultar (preferencias `albumes`).
- **30 dic, rediseño aprobado, parte 1 (sin compilar ni probar):** editor en una fila, Girar y Voltear dentro de Encuadre, resolución a medida, cuadro Guardar/Borrar al salir. Pendiente según la maqueta: Galería, Álbumes (portadas, ocultar, filtros), Herramientas, Duplicados, Proyectos, Ajustes, Exportar como pantalla nueva.
- **30 dic, Congelar (sin compilar ni probar):** bloque con `holdMs`; su origen es un PNG en `files/congelados`. Sigue: rediseño (mostrar antes) y revisión de pantallas y consumo. Arrastre: mejoró (21 c/s), falta acercarlo a InShot.
- **30 dic, 2ª ronda (sin compilar):** arrastre con ExoPlayer aparte (`ScrubLayer.kt`) solo en bloques sin giro, volteo ni encuadre y con la proporción de la lona; reintento ante ERROR_CODE_TIMEOUT. Falta saber si el lag mejora en el teléfono.
- **30 dic (sin compilar ni probar):** copias de todo cuadros clave para la vista previa (`Proxies.kt`), miniaturas en disco, posición guardada, volumen 0–200, ordenar con pulsación larga, sin botones de cuadro. **Pendiente:** Congelar fotograma con Duración.
- **Cierre al abrir el editor (corregido, sin probar en teléfono).** `onSizeChanged` de la vista previa pedía `seekTo(0)` antes de `setComposition`; en Media3 1.11.2 `handleSeekInternal` hace `checkNotNull(compositionPlayerInternal)`, que solo existe tras `setComposition`. Ahora todo pasa por `PreviewGate` (`core/editor/Preview.kt`). No llamar `seekTo` directo al reproductor.
- **Bordes / adaptación (rehecho, sin probar en teléfono).** El arreglo anterior solo superponía los paneles para que el hueco no cambiara. Ahora los paneles ocupan sitio, la vista previa toma el espacio restante (`PreviewSurface.kt`, `fit`), usa `TextureView` + `setVideoSurface(tamaño)` y en apaisado los controles van al lado.
  - Causa probable del fallo visual antiguo, **no confirmada**: `SurfaceView` dentro de Compose (androidx/media#1237, Android 14).
- Comprobado: `core/editor` compila y `PreviewGate`/`fit` pasan las mismas comprobaciones que `PreviewTest.kt` (fuera de Gradle; el test JUnit corre en GitHub). Las pantallas Android **no se han compilado**.

## Por comprobar en el teléfono
1. Abrir video suelto, desde el visor y con borrador guardado; cerrar mientras carga.
2. Abrir/cerrar Velocidad y Lona, pantalla completa, girar el teléfono: el video se ajusta sin franjas ni estirarse, también en pausa.
3. Que el cuadro se redibuje tras cambiar de tamaño en pausa; fluidez al arrastrar.
4. Encuadre y Exportar.

## APK viejo retirado
El ZIP no borra archivos: hay que ejecutar `rm -rf apk .github/workflows/apk.yml` antes de subir. La app vieja instalada en el teléfono no se desinstala hasta terminar sus borradores (no se migran; ver `DECISIONES.md`).
Añadido además «Compartir» → editor para videos. `INFORME-PRIVACIDAD.md` describe la app vieja; el flujo nativo solo comprueba permisos de red.

Añadido (sin compilar ni probar): pantalla Proyectos (`Projects.kt`) y «Comprimir o convertir» (`CompressScreen.kt`).
Orden propuesto en video: probar en teléfono → ordenar arrastrando → «Abrir con» → comparar avanzado y unir lo mejor.

## Compilación en GitHub (ejecución #15)
Falló por `panel` sin declarar en `EditorScreen.kt` (borrado al extraer `ExportControls.kt`). Corregido; falta confirmar con otra ejecución. `:app` aún no se ha compilado con estos cambios. `setup-gradle` pasa de v4 a v6 con `cache-provider: basic` (licencia MIT).
Antes de entregar, revisar que un recorte de código no se lleve declaraciones: la comprobación local de sintaxis no detecta referencias sin resolver.

## Cambios tras la primera prueba en el teléfono (sin compilar)
- Cortar elige el bloque derecho. Tocar otro bloque salta a su borde cercano (`core/editor/Views.kt`).
- La superficie del video tiene tamaño fijo y solo se escala (`PreviewSurface.kt`); no volver a redimensionarla con la interfaz.
- Bordes, corte previo y encuadre usan el propio reproductor mostrando solo ese bloque. No superponer fotos (`ExactFrame` eliminado).
- Encuadre sobre el video, con reproducción (`Crop.kt`). Topes de las pestañas en `Filmstrip.kt`.
- Propuesto, no hecho: prueba con emulador en GitHub que abra un video en el editor.
- Si el arrastre salta en videos con pocos cuadros clave: copias ligeras para la vista previa.

## Pendiente
- Liberar el reproductor en segundo plano y durante la exportación (hoy solo se pausa y compite por los decodificadores).
- `setComposition` recrea los reproductores internos en cada edición: medir antes de cambiar.
- (Ordenar arrastrando ya está: `OrderSheet.kt` + `core/editor/Order.kt`, sustituye a «Mover antes/después»; sin compilar ni probar.)
- Siguiente: «Abrir con» y luego comparar avanzado, pero antes compilar en GitHub.

## Corte previo (añadido, sin compilar ni probar)
Modelo en `core/editor/PreCut.kt`; pantalla en `PreCutSheet.kt`. `ExactFrame.kt` sirve a este y al arrastre de bordes (antes podía no refrescar al arrastrar sin parar y no aplicaba giro ni volteo). Cuadro a cuadro según FPS medios.

Arquitectura y rendimiento: `android/docs/ARQUITECTURA.md`.
