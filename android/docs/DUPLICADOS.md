# Motor de duplicados (etapa 1)

Código: `core/duplicates` (Kotlin puro) y `feature/duplicates` (lectura en Android y pantalla de prueba).

## Reglas
- **Idénticos:** mismo tamaño y SHA-256.
- **Misma toma, fotos:** misma proporción, parecido general alto y ninguna zona pequeña distinta. A igual
  resolución se exige más. Si las dos fotos traen horas de captura distintas, nunca pasa de «parecidos».
- **Misma toma, videos:** misma duración, todos los cuadros muestreados coinciden y el audio también.
  Audio ilegible, o presente en uno solo, baja a «parecidos».
- **Fragmento:** el corto entero aparece dentro del largo (imagen y, si ambos tienen, sonido).
- Las imágenes animadas solo comparan el primer cuadro: como mucho «parecidos».
- Ante un error de lectura no se emite veredicto; se informa.

## Límites conocidos
- Los umbrales (`Limits`) se fijaron con imágenes sintéticas. **Falta medirlos con casos reales.**
- Un cambio muy pequeño (una cifra en una captura) puede pasar por «misma toma» si además cambia la resolución.
- Compresión muy fuerte, HDR o video sin audio con mucho movimiento pueden dar falsos negativos.
- Dos videos con audio en los que se cambió la música no se relacionan como fragmento.
- El desfase de los fragmentos depende del filtro de sonido; sin audio, de una búsqueda por imagen.
- El filtro previo descarta parejas de fotos muy distintas: un recorte fuerte puede no llegar a compararse.
- «Archivos sueltos» solo analiza; la papelera funciona con lo elegido por álbumes.

## Etapa 2: flujo
1. Elegir álbumes. «Fragmentos de video» está apagado porque compara todos los videos entre sí.
2. Copias idénticas (hash), filtro barato (huella de miniatura; en videos, duración) y comparación a fondo.
3. Servicio en primer plano con notificación y cancelar.
4. Grupos: se propone conservar el de mayor resolución (luego tamaño y antigüedad). Cada miembro se comparó
   con ese archivo; no se encadena. No se puede enviar un grupo entero a la papelera.
5. Parecidos y fragmentos van aparte, sin acciones en bloque.
6. Papelera de Android, con confirmación del sistema y «Deshacer». Antes se comprueba que no hayan cambiado.

Lo calculado se guarda en `files/analisis.tsv` (privado, sin copia en la nube). Al cambiar las reglas hay que
subir `ENGINE_VERSION`. «No son duplicados» se recuerda.
