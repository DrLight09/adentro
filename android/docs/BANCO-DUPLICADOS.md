# Banco de pruebas de duplicados

Los archivos son privados: viven en el teléfono o el PC, **nunca en este repositorio**.

## Categorías
| Categoría | Ejemplo | ¿Borrado en bloque? |
|---|---|---|
| IDENTICO | la misma descarga dos veces | Sí |
| MISMA_TOMA | recomprimido por WhatsApp, redimensionado | No: revisión por grupo |
| FRAGMENTO | un video contiene parte del otro | Nunca |
| PARECIDO | ráfaga, misma serie, misma plantilla | Nunca (solo informa) |
| DISTINTO | nada en común | No aparece |

Solo IDENTICO permite borrado en bloque; el código no debe poder ofrecerlo en las demás.

## Cómo reunirlos
Una carpeta por caso, con los dos archivos originales sin reenviar, y en el nombre la categoría correcta:
`MISMA_TOMA-01/`, `DISTINTO-07/`. Sirven mucho los pares que la app actual marcó mal.

## Qué se mide, por categoría y separado para fotos y videos
- **Verdaderos positivos (VP), falsos positivos (FP), falsos negativos (FN):** en números, con la lista de casos.
- **Precisión** = VP / (VP + FP).
- **Exhaustividad** = VP / (VP + FN).
- Matriz de confusión entre las cinco categorías. El error más grave: algo PARECIDO o DISTINTO dado como seguro.

## Límites de la medición
- Cero FP en el banco **no** garantiza cero FP. Con n casos negativos y ningún fallo, el límite superior
  aproximado al 95 % es 3/n: con 20 casos, hasta 15 %; con 100, hasta 3 %; con 300, hasta 1 %.
- Los umbrales se ajustan con una parte del banco y se miden con otra que no se usó para ajustar.
  Las variantes de un mismo original quedan en la misma parte.
- Para ampliar el volumen se generarán variantes (recompresión, escalado, recorte). Se informan aparte de los reales.
