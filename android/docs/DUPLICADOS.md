# Motor de duplicados (etapa 1)

Código: `core/duplicates` (Kotlin puro) y `feature/duplicates` (lectura en Android y pantalla de prueba).

## Reglas
- **Idénticos:** mismo tamaño y SHA-256.
- **Misma toma, fotos:** misma proporción, parecido general alto y ninguna zona pequeña distinta. A igual
  resolución se exige más. Si las dos fotos traen horas de captura distintas, nunca pasa de «parecidos».
- **Videos (motor 3):** huella con un cuadro cada ¼ s, leída de corrido, más el volumen. Se comparan todas
  las parejas, con cualquier duración: se busca el desfase que mejor alinea y, si hace falta, otro encuadre
  (recorte central) o el espejo. Las franjas negras fijas se quitan.
  - *Misma toma:* mismo video de principio a fin, ≥92 % de cuadros y sonido compatible.
  - *Fragmento:* ≥92 % en un tramo de al menos el 60 % del más corto. Si falta el sonido o difiere, solo
    con ≥97 %, 60 s o más y escenas que cambian.
  - *Parecidos:* comparte 40–92 %, sonido distinto, sin sonido que confirme una imagen casi fija, o en espejo.
- Las imágenes animadas solo comparan el primer cuadro: como mucho «parecidos».
- Ante un error de lectura no se emite veredicto; se informa.

## Límites conocidos
- Los umbrales (`Limits`) se fijaron con imágenes sintéticas. **Falta medirlos con casos reales.**
- Un cambio muy pequeño (una cifra en una captura) puede pasar por «misma toma» si además cambia la resolución.
- El filtro previo descarta parejas de fotos muy distintas: un recorte fuerte puede no llegar a compararse.
- «Archivos sueltos» solo analiza; la papelera funciona con lo elegido por álbumes.

## Etapa 2: flujo
1. Elegir álbumes. Al terminar queda una notificación.
2. Copias idénticas (hash), filtro barato (huella de miniatura en fotos) y comparación a fondo.
3. Servicio en primer plano con notificación y cancelar.
4. Grupos: se propone conservar el de mayor resolución (luego tamaño y antigüedad). Cada miembro se comparó
   con ese archivo; no se encadena. No se puede enviar un grupo entero a la papelera.
5. Parecidos y fragmentos van aparte, sin acciones en bloque.
6. Papelera de Android, con confirmación del sistema y «Deshacer». Antes se comprueba que no hayan cambiado.

Lo calculado se guarda en `files/analisis.tsv` (privado, sin copia en la nube). Al cambiar las reglas hay que
subir `ENGINE_VERSION`. «No son duplicados» se recuerda.
