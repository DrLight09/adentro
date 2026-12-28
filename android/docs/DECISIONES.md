# Decisiones (28 dic 2026)

## Compatibilidad
- **minSdk 30 (Android 11).** 31 no hacía falta. Desde 30 hay papelera y borrado con confirmación del sistema
  (`createTrashRequest`), miniaturas del sistema y un solo modelo de almacenamiento. Bajar a 26–29 es posible,
  pero obligaría a mantener otras rutas de borrado y permisos que no se pueden probar en el POCO.
- **compileSdk 37.1:** lo exige Compose 1.13.1. No cambia el comportamiento de la app.
- **targetSdk 36.** Pasar a 37 queda pendiente de: revisar la lista oficial de cambios para apps que apuntan a
  Android 17, probar cada uno y que DrLight lo apruebe.
- **Android 17** se prueba en cada etapa cuando el POCO lo reciba (memoria, permisos, segundo plano, video).

## Versiones
AGP 9.5.3 · Gradle 9.9.4 · Kotlin 2.5.0 · Compose BOM 2026.12.00 (Compose 1.13.1, Material 3 1.5.0) ·
Activity 1.13.1 · Lifecycle 2.11.1. **Media3 1.11.2** es la estable (1.12 está en candidata); entra en la etapa 3.

## Identificador y transición
- App nueva: `io.github.drlight09.adentro.app`, **definitivo**. La beta ya es la app final: se actualiza encima.
- App actual: `io.github.drlight09.adentro`. Conviven hasta la etapa 7.
- En la etapa 7 el nombre pasa de «Adentro β» a «Adentro» y se desinstala la antigua. Hay una sola migración.

| Dato de la app actual | Qué pasa |
|---|---|
| Archivos guardados en el teléfono (p. ej. Documentos/Adentro) | Siguen ahí al desinstalar |
| Proyectos | Exportar como `.adentro`; la nueva debe importarlos (antes de la etapa 7) |
| Borradores del editor | No tienen exportación. Terminarlos, o pedirla antes de retirar la app |
| Pares descartados en duplicados | No se migran: el detector nuevo decide con otras reglas |
| Ajustes | Se vuelven a elegir |
| Caché de análisis y miniaturas | Se recalcula |

No desinstalar la app actual hasta completar esa lista.

## Firma
- Clave RSA 4096 creada en un equipo propio; nunca en el repositorio ni generada en GitHub.
- GitHub la recibe como secreto y la borra del equipo de compilación al terminar.
- Dos copias de seguridad fuera del repositorio. El flujo falla si aparece un archivo de clave versionado.
- El flujo no se ejecuta en pull requests, así que código ajeno no recibe los secretos.
