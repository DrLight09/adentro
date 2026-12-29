# Arquitectura y rendimiento (29 dic 2026)

## Decisión propuesta: una sola app, modular (ya lo es)
`app` depende de `feature:{gallery,duplicates,viewer,editor}`; ninguna `feature` importa otra. La lógica vive en `core:*` (dos de ellos Kotlin puro). Unas 5000 líneas de Kotlin: no es un tamaño que justifique dividir.

| Opción | A favor | En contra |
|---|---|---|
| Un solo módulo | Menos configuración | Recompila todo; se pierden los límites |
| Modular, una app (actual) | Compila por partes, reutiliza, APK único | Algo de configuración Gradle |
| Varias apps | APK menor cada una; fallos aislados entre apps | Duplica tema, permisos, firma, flujo y galería; pasar video entre apps; reintegrar cuesta |
| Repositorios/proyectos separados | Contexto pequeño | Versionar y publicar librerías propias; cambios cruzados dobles |

Revisar si: una función necesita permisos incompatibles (p. ej. red) o se quiere publicar por separado. Las `feature` ya permiten extraerla.

## Por qué se siente lento (observado; no se han cronometrado compilaciones)
1. Tres productos en el repositorio: web (`src/`), APK Capacitor (`apk/`) y nativo (`android/`).
2. `CONTEXTO.md` había llegado a 47 KB de entradas apiladas, que cada chat debía leer. Ahora es corto.
3. Se entrega sin compilar: cada error cuesta una ronda en GitHub y en el teléfono.
4. El flujo nativo no guardaba nada entre ejecuciones. **Hecho:** caché de Gradle (`setup-gradle`, `org.gradle.caching`). La mejora se ve a partir de la segunda ejecución.
5. `docs/` (salida generada, 37 MB, 31 de FFmpeg) está versionado.

## Siguientes pasos, por orden
1. Mirar en GitHub Actions cuánto tarda cada paso antes y después de la caché.
2. Añadir un flujo rápido que solo compile y pruebe (`compileReleaseKotlin`), sin R8 ni firma, para ramas.
3. Cuando el nativo cubra lo necesario (etapa 7), retirar `apk/` y decidir qué hacer con la web.
No afecta al APK nativo: `docs/` y `src/`; separarlos a otro repositorio es posible, pero `apk/` aún los usa.

## Referencia de diseño del editor
CapCut e InShot son de código cerrado. Patrón visible: vista previa arriba con el espacio restante, línea de tiempo y herramientas abajo, el panel sustituye a las herramientas. CapCut indica que en móvil previsualiza con copias de baja resolución (idea a evaluar si falta fluidez).
