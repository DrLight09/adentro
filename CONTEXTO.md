# Adentro: traspaso (actualizado 29 dic 2026)

Este archivo se mantiene corto: **se reescribe el estado, no se apilan entradas**. La historia está en `android/docs/HISTORIAL.md` (consultar solo si hace falta). Pedir siempre el ZIP más reciente.

## Criterios del usuario
Solución de raíz, sin parches. Prioridad: video, en el APK nativo (`android/`). Idioma: español. No afirmar que algo funciona sin probarlo. Sin permisos de red. Web y `apk/` pueden quedar atrás; no borrarlos.

## Estado
- **Cierre al abrir el editor (corregido, sin probar en teléfono).** `onSizeChanged` de la vista previa pedía `seekTo(0)` antes de `setComposition`; en Media3 1.11.2 `handleSeekInternal` hace `checkNotNull(compositionPlayerInternal)`, que solo existe tras `setComposition`. Ahora todo pasa por `PreviewGate` (`core/editor/Preview.kt`). No llamar `seekTo` directo al reproductor.
- **Bordes / adaptación (rehecho, sin probar en teléfono).** El arreglo anterior solo superponía los paneles para que el hueco no cambiara. Ahora los paneles ocupan sitio, la vista previa toma el espacio restante (`PreviewSurface.kt`, `fit`), usa `TextureView` + `setVideoSurface(tamaño)` y en apaisado los controles van al lado.
  - Causa probable del fallo visual antiguo, **no confirmada**: `SurfaceView` dentro de Compose (androidx/media#1237, Android 14).
- Comprobado: `core/editor` compila y `PreviewGate`/`fit` pasan las mismas comprobaciones que `PreviewTest.kt` (fuera de Gradle; el test JUnit corre en GitHub). Las pantallas Android **no se han compilado**.

## Por comprobar en el teléfono
1. Abrir video suelto, desde el visor y con borrador guardado; cerrar mientras carga.
2. Abrir/cerrar Velocidad y Lona, pantalla completa, girar el teléfono: el video se ajusta sin franjas ni estirarse, también en pausa.
3. Que el cuadro se redibuje tras cambiar de tamaño en pausa; fluidez al arrastrar.
4. Encuadre y Exportar.

## Pendiente
- Liberar el reproductor en segundo plano y durante la exportación (hoy solo se pausa y compite por los decodificadores).
- `setComposition` recrea los reproductores internos en cada edición: medir antes de cambiar.
- Lista de borradores, corte previo, ordenar arrastrando.

Arquitectura y rendimiento: `android/docs/ARQUITECTURA.md`.
