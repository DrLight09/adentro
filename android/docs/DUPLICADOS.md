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
- La prueba admite 60 archivos, compara todas las parejas y necesita la app abierta. El escaneo de álbumes
  con filtrado previo y servicio en segundo plano es de la etapa 2.
