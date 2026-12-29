# Adentro: informe de privacidad del APK (27 dic 2026)

## Se guarda en el teléfono
- Datos privados de la app: proyectos, copias automáticas, análisis de duplicados, ajustes, carpeta elegida.
- Caché: copias temporales de videos al exportar (no se comprobó que siempre se borren).
- Documentos o la carpeta elegida: lo que guardas. Otras apps con permiso pueden leerlo.

## Puede salir del teléfono
- Lo que compartes, a la app que elijas.
- Lo guardado en carpetas que otra app sincronice con una nube.
- Métricas técnicas que Android registre al reproducir o codificar video; si tienes activado el envío de diagnósticos, Google puede recibirlas. No son los archivos.
- Lo que escribas lo ve tu teclado.

## Dependencias y capacidad de transmitir
| Componente | Código de red | Estado |
|---|---|---|
| Capacitor (núcleo) | Sí: HTTP nativo que la web puede invocar, fuera de las restricciones del WebView | Bloqueado al quitar INTERNET |
| Filesystem (+ ionfilesystem 2.0.0) | Sí en el plugin (descargas); ionfilesystem sin revisar | Bloqueado |
| App, notificaciones, servicio en primer plano | No se halló en su código fuente | Bloqueado |
| Media3 1.6.1 | Pide ACCESS_NETWORK_STATE (solo estado). Transformer enviaba métricas a Android por defecto (API 35+) | Métricas desactivadas en ExportService |
| AndroidX, Cordova framework | Sin revisar por dentro | Bloqueado |
| Web: JSZip, pdf-lib, pdf.js, FFmpeg WASM, mediabunny | CSP sin orígenes externos | Bloqueado además por falta de INTERNET |

«Bloqueado» = la app no pide el permiso INTERNET. No cubre lo que hagan otros procesos del sistema por encargo de la app (compartir, métricas).

## Motor de video de la app nativa (Media3, de Google)
- Por defecto entrega a Android (MediaMetricsManager) estados de reproducción, formatos, errores y rendimiento; en edición, datos de la exportación. Si el teléfono comparte diagnósticos, Google puede recibirlos.
- Desactivado en el reproductor y en la exportación. CompositionPlayer (vista previa del editor) no lo permite en sus reproductores internos.
- Android puede registrar datos de sus códecs con cualquier motor.

## Conexiones
- Necesarias: ninguna. La web se sirve desde dentro del APK.
- Eliminada: permiso INTERNET (vale para WebView, parte nativa y librerías).
- Se conserva ACCESS_NETWORK_STATE: no transmite y quitarlo podría romper la exportación.

## Copias de seguridad
allowBackup=false y reglas que excluyen todo de la nube y del traspaso entre equipos. Algún fabricante podría no respetarlas. Copias hechas antes pueden seguir en la cuenta.

## Comprobado
- Parte web en Chromium de escritorio: 11 peticiones, 0 externas (cargar una imagen y abrir 6 herramientas).
- Lectura del código de los plugins de Capacitor y de partes de Media3 1.6.1.

## Sin verificar
- El APK: sin compilar ni probar con estos cambios. Riesgo: que sin INTERNET la parte web no cargue.
- Binarios y dependencias transitivas: se listan al compilar (artefacto «informe-privacidad»).
- Tráfico real en el teléfono.

## Cómo probar en el teléfono
1. Instala el APK y abre Herramientas, Galería, un PDF, editar y exportar un video.
2. Con PCAPdroid (gratuita, sin root), captura solo Adentro mientras repites eso: no debe aparecer ninguna conexión.
