# Registro de pruebas y cambios del detector de duplicados

**Estado: abierto.** El detector no se da por terminado. Todo cambio en él actualiza este archivo.

El repositorio es público: aquí no van nombres de archivo ni contenido; cada caso tiene un alias (P1, P2…).

## Cómo anotar un caso nuevo
| Campo | Qué poner |
|---|---|
| Alias y fecha | P6, 2027-01-02 |
| Archivos | tipo, duración, resolución, qué cambia entre ellos |
| Se esperaba | Misma toma / Fragmento / Parecidos / Distintos |
| Salió | categoría y motivos del informe, versión de la app |
| Tipo de fallo | falso positivo · falso negativo · categoría equivocada · lento · cierre |

## Casos reales
Resultado con la última versión probada en el POCO (0.1.7).

| Caso | Qué es | Esperado | 0.1.7 |
|---|---|---|---|
| P1 | 551 s y 1629 s, pista de audio en silencio; el corto es el principio del largo | Fragmento | ✅ Fragmento (13/13) |
| P2 | 218 s los dos, 368×816 y 720×1600 | Misma toma | ✅ Misma toma |
| P3 | 42 s y 676 s; el sonido coincide solo un 23 % | Por confirmar qué cambia | ⚠️ Parecidos (6/13) |
| P4 | 276 s y 167 s, 598×1024, mismo sonido | Fragmento | ⚠️ Parecidos (11/13, sonido 100 %) |
| P5 | 1257 s los dos, 720×1600 y 864×1920; inicio distinto y un parche en la esquina inferior derecha que tapa un cuadro blanco; mismo final | Misma toma | ✅ Misma toma (13/13) |

Referencia: según DrLight, la versión web anterior detectaba los cinco (tras varios arreglos).

## Historial

### 0. Motor web anterior (antes de la reconstrucción)
- **Cómo se comportaba:** firma de 16×16 en gris; en videos bastaba una alineación.
- **Problema:** falsos positivos.
- **Cómo se detectó:** casos sintéticos sobre su `matchPair` (chats y páginas con texto distinto, ráfaga con ojos
  cerrados, mismo cierre de 6 s). Los cuatro salían «duplicado», incluso en Estricto.
- **Decisión:** reconstruir en nativo con cuatro categorías.

### 1. Motor nativo 1–2 (etapas 1 y 2, app 0.1.4)
- **Cambio:** verificación por zonas, audio y cobertura completa. Filtro previo: videos solo si duraban casi igual.
- **Prueba:** carpeta de 10 videos = P1–P5.
- **Resultado:** ❌ 2 comparaciones de 45, 359 s. Solo P2, como «parecidos». El comparador mostraba cuadros distintos.
- **Causa:** el filtro de duración dejaba fuera casi todo; saltos a cuadros poco precisos.
- **Lección:** 15 pruebas sintéticas en verde no anticiparon nada de esto.

### 2. Motor 3 (0.1.5): huella densa, un cuadro cada ¼ s
- **Cambio y motivo:** comparar todas las parejas con cualquier desfase; cuadro exacto en el comparador;
  notificación al terminar (pedida por DrLight).
- **Resultado:** 45/45, **2942 s**. P2 ✅. P1, P3, P4 «parecidos». P5 ❌.
- **Problema nuevo:** 8 veces más lento.

### 3. Motor 4 (0.1.6)
- **Cambios:** búsqueda de desfase en dos pasos, dos lecturas a la vez, ventana de audio de ±3 s, tramo largo sin
  sonido = fragmento, informe con diagnóstico. Para P5 se eligió la pista de video más larga (hipótesis: portada).
- **Resultado:** 1222 s. P1 ✅, P2 ✅, P4 ✅ (sonido 70 % → 100 %). P5 ❌ con 0 % de cuadros.
- **No funcionó:** la hipótesis de la portada. DrLight: «no hay mejora».

### 4. Motor 5 (0.1.7): pocos cuadros por zonas (ideas de DrLight)
- **Cambios:** unos 13 cuadros repartidos; 16 zonas y se toleran 4; desfases por sonido, inicio y final; el sonido
  como prueba aparte. Se retiraron el espejo automático en casos sin ningún indicio y el recorte al 80 %.
- **Resultado:** 921 s. **P5 ✅**. P1 ✅, P2 ✅. P3 sigue en «parecidos». **P4 empeoró** (antes fragmento).
- **Causa probable de P5:** el parche pesaba demasiado al comparar el cuadro entero. No se aisló cuál de los
  cambios lo resolvió.
- **Coste:** ya no se encuentra un fragmento del medio si no hay sonido útil.

### 5. Motor 6 (compilación posterior a 0.1.7) — **sin probar en el POCO**
- **Cambios:** con sonido ≥95 % basta el 75 % de los cuadros (por P4); lectura de sonido más ligera; las parejas
  sin relación se descartan antes.
- **Esperado:** P4 como fragmento y menos tiempo. **Pendiente de informe.**

## Pendiente de probar con archivos reales
- [ ] P3: confirmar si es duplicado y qué cambia.
- [ ] Motor 6 sobre P1–P5 (categorías y tiempo de la primera lectura).
- [ ] **Falsos positivos:** nunca se ha probado con archivos reales que no sean duplicados.
- [ ] **Fotos:** el detector de fotos no tiene ninguna prueba real (recompresión, ráfagas, capturas de texto).
- [ ] Videos con la misma intro o cierre; misma sala y persona; misma música.
- [ ] Espejo, recorte, texto encima, otra velocidad.

## Límites conocidos
- Una cifra distinta en una captura puede pasar por «misma toma» si además cambia la resolución.
- Fragmento del medio sin sonido, o cambiado de velocidad: no se encuentra.
- Imágenes animadas: solo el primer cuadro.
