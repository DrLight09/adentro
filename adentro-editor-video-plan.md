# Adentro: plan del editor de video (traspaso)

**Actualización (27 dic):** el editor de video se piensa para el APK; la web puede quedar atrás. Ver «DECISIÓN VIGENTE» en `CONTEXTO.md`.

Fecha: 27 de diciembre de 2026. Idioma de trabajo: español.

**Para el siguiente chat:** pide el ZIP más reciente del proyecto (`adentro.zip`) y lee su `CONTEXTO.md`. Este archivo no contiene código. La etapa 1 (cortes) está empezada; el estado real está en `CONTEXTO.md`. Donde este plan difiera del análisis anterior, vale este.

**Actualización:** unir varios videos ya funciona (sin probar en APK); carpetas añadidas: `audio/` (mezcla) y `media/` (fuentes abiertas).

**Actualización:** el usuario pide un editor general. El estado real está al inicio de `CONTEXTO.md`.

## 1. Lo que pide el usuario

Un editor de video dentro de Adentro, escalable, preciso y cómodo en el celular. Se puede rediseñar o cambiar de tecnología si es mejor.

**Combinar dos videos del mismo momento**
- Sirve para **cualquier par de videos**, no solo para sus casos.
- Primero lo resuelve solo; las mejoras son opcionales.
- Superponer, ajustar tamaño, posición, escala y recorte de cada uno, elegir qué parte se usa y cuál va encima, alinear en el tiempo y en el espacio.
- Al hacer **zoom en cualquier parte del resultado** debe verse igual que en los videos por separado.
- Donde ninguno tenga imagen: negro o fondo borroso, a elección.

**Cortes por fotograma, al estilo InShot**
- Dividir en segmentos y mover el inicio y el final de cada uno, cuadro por cuadro.
- Los límites son independientes: dos segmentos pueden compartir contenido.
- Siempre se puede recuperar lo recortado desde el original.
- Los cortes no deben moverse por accidente.

**Exportación**
- Los originales nunca se modifican.
- Resolución y FPS automáticos, aprovechando lo mejor de ambos.
- Evitar recomprimir sin necesidad, sin deformar la imagen y manteniendo la sincronía.

## 2. Sus dos casos reales (no hay archivos, solo datos)

**Parche**

| | Sin parche | Con parche (base) |
|---|---|---|
| Resolución | 480×544 | 752×848 |
| Tamaño | 23,2 MB | 34,8 MB |
| Datos | 1.386 kbps | 2.077 kbps |
| Duración y FPS | 2:21, 27,33 | 2:21, 27,33 |

- Coincidencia 99 %. El parche es **fijo**.
- La región reemplazada se verá borrosa y eso se acepta.
- El ancho escala 1,567 y el alto 1,559: hay que poder ajustar ambos por separado.
- Salida: 752×848 a 27,33 FPS.

**Bordes**

| | Video 1 | Video 2 (base) |
|---|---|---|
| Resolución | 848×384 | 1088×644 |
| Tamaño | 3,3 MB | 11,7 MB |
| Datos | 1.461 kbps | 1.895 kbps |
| Duración | 0:19 | 0:52 |
| FPS | 29,89 | 30 |

- Coincidencia 76 %. El usuario ve los dos de calidad muy parecida.
- Al video 2 le quitaron un trozo de arriba. **Se añade desde el video 1**, y el video 2 queda encima.
- Al video 1 le falta un poco a los lados, así que en la franja añadida quedarán huecos laterales (negro o borroso).
- Al principio se describió como recortado arriba y abajo; luego se precisó lo de arriba.
- **Deducción por las proporciones, sin verificar:** el video 2 tiene además algo que al 1 le falta (probablemente abajo), o hay franjas negras o estiramiento.
- El tamaño de salida solo se sabe al alinearlos.

## 3. Reglas acordadas

**Resolución:** ninguna fuente se reduce. La salida se mide según la que tenga más píxeles por detalle y las demás se amplían. No es simplemente la resolución mayor, ni necesariamente la del video base. El lienzo abarca la unión de ambas. Redondear a pares y comprobar que el teléfono pueda codificarlo. Ampliar no recupera detalle.

**Zona superpuesta:** solo se ve una fuente. Debe poder alternarse con zoom. Más píxeles no garantiza mejor imagen.

**FPS (propuesta, sin respuesta expresa del usuario):** usar los más altos, salvo que vengan solo del video que rellena un parche o una franja; ahí se proponen los de la base y el usuario elige. Conservar los instantes reales si la frecuencia es variable.

**Antes de exportar:** comparación ampliada entre el resultado y cada original.

**Límites que ya se explicaron:** al combinar hay que recomprimir (con calidad alta apenas se nota, pero no es idéntico y puede pesar más).

## 4. Diseño técnico

Un solo editor: los dos videos alineados forman una **fuente combinada**, que luego se corta como un video normal.

**Motor**
- Inicial: WebCodecs con Mediabunny (ya es dependencia, `^1.66.5`), WebGL2 en un Web Worker.
- Alternativa si las pruebas lo piden: exportación nativa con Media3 Transformer. `CompositionPlayer` sigue siendo experimental.
- FFmpeg.wasm solo como respaldo para formatos raros y cortos.
- El PC del usuario (4 GB) no corre Android Studio; el APK se compila en GitHub Actions.

**Estructura**

    src/features/editor/
      project/   modelo, historial, guardado, migraciones
      timing/    cuadros, segmentos, correspondencia entre fuentes
      align/     desfase, escala, posición, color
      compose/   función pura: (proyecto, instante) → capas
      engines/   web/ (luego native/)
      preview/   reproducción, miniaturas, cachés
      export/    cola, progreso, cancelar, verificación
      ui/        línea de tiempo, lienzo, paneles

**Proyecto**

    { version,
      sources:    [{ id, ref, fingerprint, metadata }],
      composites: [{ id, base, layers: [{ source, timeMap, transform, crop, mask, color, z }] }],
      tracks:     [{ type, clips: [{ input, in, out }] }],
      output:     { size: 'auto', fps: 'auto', codec, quality } }

- Vista previa y exportación usan la misma función de composición.
- Cada corte guarda el instante exacto del cuadro; la salida excluye el cuadro final.
- La lógica de tiempos y geometría no toca el DOM, para probarla con `npm test`.
- Paquete aparte en `tools/bundle.mjs`, cargado al abrir el editor.

**Alineación**
- Tiempo: desfase, velocidad distinta y varios tramos; verificar al principio, medio y final.
- Espacio: búsqueda propia de escala X e Y y posición, comparando contornos e ignorando franjas negras y el parche.
- Parche: rectángulo sobre la base; borde suave e igualado de color como ayudas.

**Interfaz**
- **Como InShot (pedido del usuario):** barra rectangular con los fotogramas, cada corte es un bloque.
- Cursor fijo central; la tira se desliza debajo.
- Los extremos solo se mueven con el segmento seleccionado.
- Botones −1 / +1, zoom de la línea de tiempo, deshacer, rehacer y autoguardado.
- Marcar cuántos cuadros comparten dos segmentos (se verán dos veces).

**Exportación**
- MP4, H.264 (HEVC opcional), bitrate alto. No depender de la «calidad constante» (dio salida rota en su prueba).
- Un tramo, o segmentos en archivos separados: copia sin recomprimir con lista de edición. Algunos reproductores la ignoran: ofrecer «Máxima compatibilidad».
- Segmentos unidos: recomprimir al principio; corte inteligente más adelante.
- Audio: copiar si se puede; al unir, AAC. SDR BT.709; avisar si la fuente es HDR.

- **Todo con diseño de app moderna** (pedido del usuario), en el editor y en el resto de Adentro.

## 5. Qué reutilizar y qué cambiar

- Reutilizar: `analysis/tracks.js` (instantes de cuadros; resta el primer instante, cuidado con el audio), `offset.js`, `overlap.js`, `moment.js`, los modos del comparador, `app/router.js`, `Visor.actions`.
- No sirve: `signature.js` (16×16) para alinear en el espacio; los `<video>` de `compare/player.js` para editar.
- Cambiar: el guardado base64 de `core/02-apk.js` (escritura por partes); ampliar `AdentroPlugin.java` para elegir videos sueltos con permiso persistente.
- Añadir Mediabunny (MPL-2.0) a `THIRD-PARTY-NOTICES.md`.

## 6. Riesgos por comprobar

- Que el teléfono aguante dos decodificadores, composición y codificación.
- Chrome en Android tiene un error abierto: un cuadro decodificado puede dibujarse bien solo una vez; copiarlo a una textura propia.
- Codificar en segundo plano desde el WebView. El servicio `mediaProcessing` de Android está limitado a 6 h por cada 24.
- Memoria: cerrar cada cuadro, limitar colas, no cargar archivos enteros y comprobar espacio libre.

## 7. Etapas

0. Prueba en el teléfono: decodificar dos, componer, codificar, paso por cuadros, pantalla apagada.
1. Cortes: proyecto, línea de tiempo, segmentos, deshacer y exportar. **Se puede empezar ya**, con videos generados.
2. Parche.
3. Bordes.
4. Motor nativo, solo si hace falta.
5. Después: más pistas, puntos clave, transiciones, corte inteligente, HDR.

**Pruebas:** videos generados con el número de cuadro dibujado; frecuencia variable, cuadros B, rotación, desfases, tamaños distintos, parte de arriba recortada y parche.

## 8. Pendiente de saber

- Si el editor debe funcionar también en la PWA o basta el APK al principio.
- En qué teléfono se mide (Xiaomi 17 o Poco X6 Pro).

## 9. Cómo trabajar con él

Edita en el celular y hace todas las pruebas en el celular con el APK. Mantener los .md actualizados. Explicar los pasos del teléfono sin jerga, resolver de raíz y no afirmar que algo funciona sin haberlo comprobado.
