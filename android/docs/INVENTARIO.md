# Inventario de funciones

Sacado del código y de LEEME.md (`ff53633`). Falta contrastarlo con el uso real en el teléfono.
Nada se retira de la app actual sin estar aquí marcado como hecho y aprobado.

| Función | Destino | Etapa | Estado |
|---|---|---|---|
| Fotos por mes y álbumes | Nativo | 0 | Base instalada y actualizada en el POCO |
| Selección múltiple, compartir, papelera | Nativo | 2 | En prueba |
| Búsqueda y columnas ajustables | Nativo (nueva) | 3 | Pendiente |
| Visor de foto y reproductor de video | Nativo | 3 | En prueba |
| «Abrir con» y «Compartir a Adentro» | Nativo | 3 | Pendiente |
| Duplicados | Reconstruir | 1–2 | En prueba, sin medir con casos reales |
| Comparar básico (lado a lado, cortina, alternar, zoom) | Nativo | 2 | En prueba (desde duplicados) |
| Comparar avanzado (hasta 4, desfase, cuadro a cuadro, diferencia, calidad) | Nativo | 3b | Pendiente |
| «Unir lo mejor» / combinar dos videos | Nativo | 5 | Pendiente |
| Editor: cortar, ordenar, velocidad, silenciar, unir, exportar | Nativo | 4–5 | Prueba técnica |
| Editor: encuadre, lona, resolución/calidad, exportar por bloques | Nativo | 5 | Sin compilar ni probar |
| Editor: quitar bordes | Nativo | 5 | Pendiente |
| Borradores del editor | Nativo | 5 | Pendiente |
| Exportar en segundo plano con progreso y cancelación | Nativo | 5 | Pendiente |
| Convertir y comprimir video | Nativo | 6 | Pendiente |
| Imagen: recortar, formas, tamaño, mejorar, quitar fondo, vectorizar | Nativo | 6 | Pendiente |
| Guardar conservando fecha y metadatos | Nativo | 6 | Pendiente |
| Ver, editar y borrar metadatos; limpiar en lote | Nativo | 6 | Pendiente |
| Huella SHA-256 | Nativo | 6 | Pendiente |
| Proyectos, renombrar, «creado desde», importar `.adentro` | Nativo | 7 | Pendiente |
| Ajustes: tema | Nativo | 0 | Hecho, sin probar |
| Herramientas PDF (unir, ordenar, rotar, dividir, sellar, numerar, firmar) | Web por ahora | sin fecha | En la web |
| Editor SVG (nodos, optimizador, variantes, referencia) | Web por ahora | sin fecha | En la web |
| Markdown (leer y editar), crear archivo, pegar, atajos | Web por ahora | sin fecha | En la web |

## Comparar
- **Importancia:** alta. La usan la revisión de duplicados y la combinación de videos.
- **Esfuerzo:** medio (unas 900 líneas propias hoy, más análisis de alineación y calidad). Lo difícil es
  sincronizar varios videos con precisión.
- **Propuesta:** adelantar la parte básica a la etapa 2, porque decidir qué borrar exige ver los dos archivos.
  La avanzada va después del reproductor (3b), cuyo motor reutiliza.
