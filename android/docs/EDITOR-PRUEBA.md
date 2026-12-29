# Etapa 4: prueba técnica del motor del editor

La arquitectura no depende de CompositionPlayer: el modelo de proyecto y la función «(proyecto, instante) → capas»
son propios, y el motor queda detrás de una interfaz.

## Lo que ya se sabe
La guía de Android sobre CompositionPlayer da como admitidos un archivo, una secuencia, y video más una pista de
audio. La vista previa con **varias secuencias de video** figura en desarrollo, y la API es experimental.
Combinar dos videos la necesita. Hay que comprobarlo otra vez con la versión vigente al empezar.
https://developer.android.com/media/media3/transformer/compositionplayer

## Candidatos
| Motor | A favor | En contra |
|---|---|---|
| A. CompositionPlayer + Transformer | Mismo modelo para ver y exportar; poco código | Experimental; varias pistas sin cubrir |
| B. Compositor propio OpenGL (MediaCodec → sombreadores → pantalla o codificador, Muxer de Media3) | El mismo dibujo para ver y exportar; control total | Lo más costoso: reloj, audio y sincronía son nuestros |
| C. ExoPlayer con efectos | Sencillo y estable | Una sola pista: no cubre combinar |
| Mezcla (A o C para cortes, B para combinar) | Menos trabajo inicial | Vuelve a haber dos motores |

## Casos (vista previa y exportación)
1. Recorte y cortes exactos por fotograma, con FPS raros (27,33) y variables.
2. Velocidad 0,25×–4× con el mismo tratamiento del tono en ambos lados.
3. Audio: sin pista, dos pistas, volumen, frecuencias distintas.
4. Rotación, recorte, escala X e Y independientes (1,567 y 1,559), posición.
5. Dos videos superpuestos con desfase (casos «parche» y «bordes»).
6. Fondo negro o borroso en los huecos.
7. HDR de 10 bits grabado con el POCO.
8. Exportar en segundo plano, cancelar, quedarse sin espacio, video de más de 10 minutos.

## Criterios propuestos
- El cuadro de la vista previa coincide con el exportado en posición, recorte y color.
- Desfase audio/video menor de 40 ms al final de un video largo.
- Arrastrar la línea de tiempo responde sin saltos visibles; el salto exacto tarda menos de 200 ms.
- Sin cuadros perdidos perceptibles en 1080p con dos capas; memoria estable.

Se prueba A primero por ser barato. Si falla algún caso obligatorio, se prototipa B con los casos 5 y 1 y se
decide con las medidas. No se sigue sin aprobación.

## Prueba del motor A (en curso)
Implementado: `core/editor` (línea de tiempo), `feature/editor` (CompositionPlayer para ver, Transformer para
exportar, desde la misma composición). Todavía sin recorte de imagen, escala, segunda pista ni HDR conservado
(se convierte a SDR).

| Comprobar en el POCO | Resultado |
|---|---|
| La vista previa se ve y suena al abrir un video | |
| Arrastrar la barra responde con fluidez | |
| Cortar, quitar y mover; la unión no da saltos | |
| 0,25× a 4×: el tono de la voz se conserva y el audio no se desfasa | |
| Unir dos videos de distinto tamaño | |
| Lo exportado coincide con la vista previa | |
| Exportar con la pantalla apagada y cancelar | |

**Privacidad:** el reproductor y la exportación desactivan las métricas de Android (`setUsePlatformDiagnostics`).
CompositionPlayer no permite desactivarlas en sus reproductores internos: Android puede registrar métricas de
reproducción de la vista previa (la app sigue sin permiso de red). Cuenta en contra del motor A.
