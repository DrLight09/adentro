# Adentro: traspaso para continuar en otro chat

## LEER PRIMERO: vista previa estable, tira y exportar (29 dic, lo más nuevo). Sin compilar ni probar
- Se mantiene Kotlin + Compose + Media3 para el APK.
- El editor no se desmonta: Encuadre y Exportar van encima; paneles y mensajes no cambian el tamaño del video.
- Tira: miniaturas de todo el video una sola vez (`Frames.prepare`), dibujada en lienzo con rejilla anclada al original; círculo en cada corte.
- Sin selección al abrir; tocar de nuevo o fuera la quita. Sin selección, las herramientas usan el bloque bajo el cursor.
- Búsquedas de una en una (la última gana). Exportar arriba a la derecha, con pantalla propia.
- Por comprobar en el teléfono: bordes en pantalla completa y fluidez. Si `CompositionPlayer` sigue lento al buscar, evaluar `ExoPlayer` para la vista previa.

## LEER PRIMERO: quitar bordes y borradores en el editor nativo (29 dic, lo más nuevo). Android sin compilar ni probar
- Arreglado `panel` usado antes de declararse (`EditorScreen.kt`).
- «Encuadre»: Quitar bordes (`core/editor/Borders.kt`, portado de `project/crop.js`), tiradores en los lados, más proporciones y medidas en píxeles.
- Borradores (`Drafts.kt`): uno por video de partida, se retoma al volver a abrirlo. **Falta** la lista para verlos, renombrar y borrar.
- Faltan del editor web: corte previo y ordenar arrastrando.
- `core/editor`: compilado y pruebas pasadas fuera de Gradle.

## LEER PRIMERO: encuadre, lona y exportación (29 dic, lo más nuevo). Sin compilar ni probar
- Modelo (`core/editor`): `Clip.crop` (`Area`) y `Timeline.format` (`Format`), con deshacer. `Output.kt` calcula tamaño y bitrate; lo usan vista previa y exportación.
- Editor nativo: «Encuadre» (esquinas y proporciones), «Lona» (proporción, ajustar/rellenar) y panel de exportación (resolución, calidad, peso aproximado, cada bloque aparte). `Panels.kt`.
- `Exporter` lleva una cola (`ExportJob`). Girar y voltear son efectos separados y quitan el encuadre.
- **Faltan:** quitar bordes (iría en `CropScreen`, devolviendo un `Area`) y borradores (guardar `ProjectState`: fuentes, `Timeline`, historial).

## LEER PRIMERO: editor con diseño nuevo (29 dic). Sin compilar ni probar
- Disposición según captura del usuario; inercia en la tira, pestañas por fuera, regla, botón rojo para unir, girar y voltear.
- Se quitaron «Empezar aquí» y «Terminar aquí» (no le veía sentido).
- Faltan del editor web: recortar encuadre, formato (lona), resolución/calidad al exportar, exportar por bloques, quitar bordes, borradores.

## LEER PRIMERO: controles del reproductor (29 dic). Sin compilar ni probar
- Barra propia como la anterior: tiempos, avance, Ver/Pausa, sonido (se recuerda entre videos), velocidad; audio y subtítulos si hay.
- Tocar el video pausa o sigue; los controles se esconden a los 3 s. Fondo del tema y miniatura al deslizar.

## LEER PRIMERO: tira que volvía al inicio (29 dic). Sin compilar ni probar
- Causa: la tira conservaba el `seek` del primer dibujo, con duración 0.
- Asas de recorte por fuera del bloque. Vista previa con la forma del video, sin franjas negras.
- Ojo: al unir videos de distinto tamaño las franjas siguen dentro del video exportado.

## LEER PRIMERO: bordes arrastrables y zoom en video (29 dic). Sin compilar ni probar
- Editor: se arrastran los bordes del tramo elegido (`Timeline.setEdge`); mientras tanto se ve el cuadro del borde.
- Reproductor: pellizco y arrastre; doble toque a los lados ±10 s, en el centro acerca.
- `.gitignore` excluye lo de Voy Pagando. Extraer el ZIP no borra archivos viejos: hay que borrarlos a mano.
- `feature/editor` y `feature/viewer` nunca se han subido a GitHub: su primera compilación está pendiente.
- Falta: borradores del editor.

## LEER PRIMERO: app nativa `android/`, visor y editor (29 dic, lo más nuevo). Sin compilar ni probar
- El trabajo del APK sigue en `android/` (Kotlin + Compose). Ver `android/docs/`. `apk/` es la app anterior.
- Editor: tira de fotogramas (`Filmstrip.kt`) con cursor central, bloques y pellizco; reemplaza la barra. Paso por cuadro según FPS del origen (aproximado si son variables). Miniaturas del fotograma clave más cercano.
- Visor: la barra superior se oculta con los controles del video; se conserva la posición al girar; la foto no se sale al arrastrar; doble toque acerca el punto tocado.
- Se retiraron archivos de Voy Pagando mezclados (java, pruebas, google-services.json, 4 recursos, `web.yml`). No volver a copiarlos: el repositorio es público.
- Falta: arrastrar bordes de los bloques, zoom en video, borradores.

## LEER PRIMERO: Proyectos + Herramientas (27 dic, lo más nuevo). Sin compilar ni probar
- Al tocar un proyecto: «Continuar editando» / «Abrir proyecto» en la web. Ese toque es necesario: sin él el WebView no abre el selector que recupera archivos (causa probable de que no pasara nada).
- Herramientas nativa: tipo de archivo → elegir → hoja nativa con las acciones que sirven (`nativeTools` / `offer` en `ui/drafts-list.js`). Un proyecto guardado ofrece la misma hoja.
- El editor oculta la barra de secciones (`immersive`) y al cerrar vuelve a donde se abrió.
- Falta: pantallas nativas de cada herramienta (hoy solo el editor de video es de pantalla completa; las demás siguen siendo web), y «Ver» en proyectos.

## LEER PRIMERO: galería nueva (27 dic, lo más nuevo). Java sin compilar ni probar
- `apk/java/Gallery.java`: pestañas «Fotos» (fotos y videos por mes) y «Álbumes» (Cámara = DCIM/Camera, Videos, Favoritos, y un álbum por carpeta del teléfono; Utilidades → Duplicados). Ajustes es el icono ⚙.
- Lectura en segundo plano, listas que reciclan filas, miniaturas (lo visible primero). Selección larga: compartir y borrar. Sin chips Todo/Fotos/Videos/Carpetas.
- `NativeShell` conserva permisos y visor. «Atrás»: selección → álbum → galería.
- Falta: deslizar entre pestañas, pellizcar para cambiar columnas, buscar, crear o mover álbumes.

## LEER PRIMERO: borradores del editor (27 dic, lo más nuevo). Sin compilar ni probar en navegador o teléfono
- `project/drafts.js` (IndexedDB `adentro-borradores`): varios borradores con montaje, historial, posición y miniatura. Videos: ubicación en el APK; sin ella, copia hasta 100 MB.
- `ui/drafts-list.js`: «Videos en edición» dentro de Proyectos (seguir, renombrar, duplicar, borrar). La pantalla sigue siendo web.
- Abrir un video suelto retoma su borrador más reciente. Lo de localStorage se migra al abrirlo.
- Proyectos ya tiene pantalla nativa (`NativeShell.projects`, datos por `nativeProjects` en `ui/drafts-list.js`). Importar y guardar la bandeja siguen en el diálogo web. Java sin compilar.
- Ajustes ya tiene pantalla nativa (`NativeShell.settings`, datos por `Visor.nativeSettings` en `core/15-ajustes.js`). El tema no cambia las pantallas nativas (siempre oscuras). Java sin compilar.
- Falta: Herramientas y PDF nativos, por partes.

## LEER PRIMERO: vista previa, reanudar y bordes (27 dic). Sin probar en el teléfono
- `scrub.js` dibuja mientras el dedo se mueve; `player.prepare` al pausar; bordes medidos a resolución original y sin orla.
- Pruebas: `node --test tests/preview.test.mjs tests/level.test.mjs` (no entran en `npm test`).
- Borradores: SIGUEN pendientes.

## LEER PRIMERO: selección inmediata y 3 secciones (27 dic). Sin probar en el teléfono
- Aprobado el prototipo (claude.ai/artifact/NSdoGsGtdSdY2xgPydaARL): Galería, Herramientas, Proyectos; Ajustes desde Galería.
- Hecho: elegir ya no reconstruye la galería.
- **Siguiente pedido:** Proyectos como borradores (varios, autoguardado, retomar exactamente). Hoy `keep()` en editor.js guarda el montaje por video en localStorage, sin lista, ni posición, ni deshacer, ni ubicación del archivo.
- Falta: Herramientas, Proyectos, PDF y Ajustes nativos; revisar fluidez de todos los controles.

## LEER PRIMERO: nivel H.264, menú y galería (27 dic). Sin probar en el teléfono
- Video que no abría: declaraba avc1.640003; `media/level.js` corrige el nivel (prueba en tests/level.test.mjs).
- Visor: «Volver», deslizar siguiendo el dedo. Galería: duración, elegir con pulsación larga, compartir, borrar.
- **Pendiente pedido:** Proyectos, Ajustes y Herramientas nativos (rediseñar «Tus archivos»). No importa si la web se rompe.

## LEER PRIMERO: parpadeo, scroll, esquinas y MP4 (27 dic). Sin compilar el Java ni probar en el teléfono
- Herramientas/Proyectos/Ajustes SIGUEN siendo web: el usuario pide pasarlas a nativo (pendiente, siguiente paso).
- Editor: ahora dice por qué no abre un video; causa probable HEVC sin confirmar. "Convertir a MP4" ya no sale para .mp4/.m4v.
- PCAPdroid: las conexiones a nextdns (53/853, app «Desconocido») son el DNS privado del sistema.

## LEER PRIMERO: privacidad (27 dic)
- Ver `INFORME-PRIVACIDAD.md`. El APK ya no pide INTERNET; `apk.yml` falla si reaparece y genera `privacidad.txt`. **Sin compilar ni probar.** No añadir nada que necesite red sin avisar al usuario.

## LEER PRIMERO: tras la primera prueba en el teléfono (27 dic)
- El usuario compiló la primera versión nativa. Fallos vistos: barra arriba y hueco gris (cuerpo en GONE), sin iconos, permiso con toque extra. Corregidos, **sin probar en el teléfono**.
- Galería: filtros, carpetas, deslizar, altavoz, barra de avance, acceso parcial. Barra: añadida «Herramientas».
- Privacidad: CSP sin red externa; `apk.yml` pone `allowBackup=false` y sin métricas de WebView. La plantilla conserva el permiso INTERNET.
- **Pendiente pedido:** rediseñar Ajustes, Proyectos y Herramientas en nativo; zoom; transición desde la miniatura; elegir varios y borrar. Si la web cierra una sección o importa un proyecto, el menú puede no marcar bien.

## LEER PRIMERO: pantalla principal y galería nativas (27 dic, lo más nuevo)
- `apk/java/NativeShell.java`: Inicio, menú inferior (Inicio, Galería, Proyectos, Ajustes), galería (MediaStore) y visor. `MainActivity` la conecta con la web; el `.appnav` web se oculta en el APK.
- Herramientas, duplicados, Proyectos y Ajustes siguen en la web. «Herramientas» en el visor manda el archivo a la web.
- **Comprobado:** `NativeShell.java` compila contra Android API 23. **Sin compilar:** `MainActivity.java`. **Nada probado en el teléfono.**
- Falta en la galería: zoom y deslizar en el visor, carpetas, elegir varios, borrar, datos del archivo.

## DECISIÓN VIGENTE: primero el APK (27 dic). Manda sobre todo lo demás
- El usuario usa sobre todo el APK: debe quedar lo mejor posible, aunque la web se quede atrás.
- En la web no usa nada de video (editor, duplicados, comparar, comprimir, convertir) ni otras herramientas: pueden quedar **desactualizadas hasta nuevo aviso**. No hace falta mantener paridad. No borrarlas.
- La edición de SVG puede quedar solo en el navegador; en el APK, el visor y las demás herramientas.
- Se abre la puerta a pasar el APK a nativo. Reemplaza la regla anterior de «sin dañar la PWA ni la web» en cuanto a paridad.
- **Orden (el usuario pidió 1 y 2; hay primera versión):** 1) pantalla principal y menú inferior nativos; 2) visor/galería; 3) duplicados; 4) editor de video y comparar. Lo no migrado sigue como está dentro del APK.
- Ojo: hoy el APK empaqueta `docs/` (generado desde `src/`); lo nativo va en `apk/java/` y se compila en GitHub (`.github/workflows/apk.yml`).
- Mantener los `.md` actualizados en cada cambio.

Fecha: 23 de diciembre de 2026. Idioma de trabajo: español.
**Para el siguiente chat:** pide el ZIP más reciente del proyecto; este documento no contiene el código.

## LEER PRIMERO: scroll que mueve el menú inferior (27 dic, lo más nuevo)
- Cambio: `MainActivity.java` quita el estirón de Android (`OVER_SCROLL_NEVER`) y `30-app.css` frena el rebote en el APK.
- **Causa probable, sin confirmar. Sin compilar ni probar en el teléfono.**
- En discusión: rehacer el APK en nativo, con edición SVG solo en el navegador. No decidido.

## LEER PRIMERO: fondos y recorte de bordes (27 dic, lo más nuevo)
- Donde no hay imagen se ve el fondo de la app (editor, resultado, comprimir, calidad, comparar). El negro del video exportado se conserva.
- «Quitar bordes» (`contentBox`): franjas lisas de cualquier color en los 4 lados; botón aparte para franjas con texto quieto. **Sin probar con los videos del usuario ni en el APK.**

## LEER PRIMERO: corte previo y orden de bloques (27 dic, lo más nuevo)
- Cortar → «Corte previo» (`ui/precut.js`, `C.precut`): Recortar, Cortar (quita lo de en medio), Dividir; con cuadro anterior/siguiente.
- Mantener pulsado un bloque (o Cortar → «Ordenar», `ui/order.js`): cuadrados para elegir, borrar y arrastrar. Se quitaron «Mover antes/después».
- Tras dividir queda elegido el bloque derecho.
- **Sin probar en el APK.**

## LEER PRIMERO: fluidez al mover la barra (27 dic, lo más nuevo)
- `preview/scrub.js`: el decodificador queda abierto y los cuadros ya vistos se guardan (128 MB). Antes cada movimiento decodificaba desde el fotograma clave.
- Límite: retroceder más allá de lo guardado (unos 2 s) vuelve a decodificar desde el fotograma clave. Si aún pesa en el teléfono: copia ligera de vista previa o decodificación nativa.
- **Sin probar en el APK.**

## LEER PRIMERO: exportar cada bloque por separado (27 dic, lo más nuevo)
- En «Exportar», con 2 o más bloques: «Cada bloque por separado». Un MP4 por bloque (`-bloque-N`), con su proporción tras giro y recorte, sin bordes negros; ignora el «Formato» del montaje (`apart` en `project/project.js`).
- APK: `ExportService` hace la cola solo y guarda cada uno; en este modo no hay vista previa ni «Compartir». Web: enlaces para guardar cada uno.
- **Java sin compilar y sin probar en el teléfono.**

## LEER PRIMERO: estado al 27 dic (manda sobre lo de abajo)
**Criterio del usuario:** siempre la mejor solución de raíz. Orden para lo nativo: selector, análisis de duplicados, comprimir/convertir/combinar, compartir.

**Hecho**
- Editor: tira con casillas fijas solo visibles y zoom con dos dedos (`ui/strip.js`); vista previa a 960 px.
- Exportación: pantalla con avance y resultado (`ui/export-screen.js`); en el APK la hace `ExportService.java` (Media3 1.6.1), guarda sola, avisa y permite compartir. La web usa `render.js`.
- `shared/background.js` es el único dueño del servicio en primer plano y las notificaciones. Carpeta de guardado en Ajustes.
- Selector nativo: recuerda el origen de cada archivo (exportar sin copiar, borrar, recuperar). Mismo nombre y tamaño = sin origen, a propósito.
- Comprimir y convertir nativos (`window.AdentroVideo`); FFmpeg para muestras, FPS, audio recodificado, «más a fondo» y fallos. Bitrates .65/.45/.25 estimados.
- Duplicados casi quietos: sonido con desfase, zonas suavizadas con 2 px de tolerancia; diagnóstico y tiempos desde Comparar.

**Compilación:** el usuario confirmó que compiló antes del cambio de comprimir/convertir; ese último está sin compilar.

**Por probar en el teléfono** (nada de lo nativo está confirmado)
1. Exportar en segundo plano: cortes, velocidad, giro, volteo, formato, unir videos.
2. Elegir sueltos, borrar un duplicado (con copias), recuperar un proyecto.
3. Cambiar carpeta de guardado; compartir.
4. Comprimir en los tres niveles (peso y calidad); convertir un no MP4.
5. Fluidez al reproducir y arrastrar la tira.

**Cortar y unir lo mejor (nuevo, sin probar)**
- Comparar → Desfase → «Unir lo mejor»: `editor/project/join.js` arma los segmentos (en lo común, mayor resolución y luego bitrate) y abre el editor para revisar y exportar.
- Usa el desfase puesto: antes, «Alinear solo» o «Buscar parte repetida» (este tiene precisión de 2 s: ajustar a mano).
- No mezcla el audio de una copia con la imagen de la otra, ni contempla copias en espejo.

**Scroll sobrante en Editar video (arreglado, probado solo en Chromium de escritorio)**
- Era la página de atrás, que seguía desplazándose. Ahora se bloquea con cualquier diálogo modal (`styles/30-app.css`); el editor no tiene scroll propio salvo la tira.

**Editor rediseñado y arreglo de «Leyendo…» (sin probar en el teléfono)**
- La causa: la acción pasaba su contexto como plan de unión (`montage.reduce is not a function`). Los errores ahora salen dentro del editor.
- Disposición tipo InShot con estilo propio e iconos SVG (`ui/icons.js`). Abre sin esperar a leer todos los cuadros.
- Quedan caracteres como icono en el visor SVG («◀») y quizá en otras pantallas: revisar.

**Pestañas de recorte (probado en Chromium con video simulado, no en el teléfono)**
- Van por fuera del bloque elegido, tapando el vecino; al llegar al borde de la pantalla se quedan fijas y la tira sigue recortando.
- Para nuevas funciones inspiradas en InShot: pedir al usuario la lista y capturas o grabaciones; no usar código ni recursos de su APK.

**Exportar: «Muxer error» y calidad (sin compilar ni probar en el teléfono)**
- Causa deducida: `ExportService` no creaba `cache/export/` cuando no se copiaba ningún video. Ahora la crea y el error muestra el motivo de fondo.
- Antes de exportar se elige resolución y calidad (`export/quality.js`); «Igual al original» usa su bitrate, pero recodificar no es sin pérdida.

**Recorte, selección y barra (probado en Chromium con video simulado; Java sin compilar)**
- «Recortar» por segmento (`ui/crop.js`, `project/crop.js`): proporciones y ancho/alto editables; igual en vista previa, web y `ExportService`. Girar o voltear quita el recorte.
- Al tocar otro segmento la barra va a su borde más cercano; «Borrar» está en la barra principal; deshacer y rehacer se apagan.

**Recorte automático de bordes negros (sin probar con videos reales)**
- Botón en Recortar: revisa 7 momentos del bloque (`contentBox`/`union`). Solo negro; no quita bordes de color ni desenfocados.

**Falta**
- Análisis de duplicados nativo: esperando los tiempos del diagnóstico.
- Confirmar el par 752×848 / 960×1080.
- Discutir: editor de video solo en APK y SVG solo en PC.
- De antes: videos casi quietos recortados.
- Unión: elegir el audio de la otra copia; barra con las marcas del tramo.

## LEER PRIMERO: unir videos (27 dic, último). Manda sobre lo anterior del editor
**Hecho.** Probado en Chromium de computador a 360 px con tres WebM generados (vertical, horizontal y sin audio): añadir, reproducir, exportar, cerrar y reabrir. **Sin probar en el APK ni con MP4/H.264 como entrada.** `npm test`: 63.
- «Añadir» en el editor (uno o varios videos, detrás del segmento actual). También se abre con varios videos marcados en «Mis archivos».
- El proyecto es `{format, clips}` + fuentes (`project/project.js`); el formato ya no se repite por segmento. Lo guardado por la versión anterior se lee.
- Al reabrir, los videos añadidos se buscan en lo elegido y en «Mis archivos»; si faltan, se piden. El montaje queda guardado bajo el primer video abierto.
- Salida: proporción del formato o del primer segmento; lado largo = el mayor usado; si no se puede codificar, baja a 1920 o 1280 y lo avisa. Audio: estéreo o mono según las fuentes, mezclado por trozos (`audio/mix.js`); 5.1 se mezcla.
- Exportar se puede cancelar, se detiene al cerrar el editor y mantiene la pantalla encendida.

**Probar en el celular:** unir un vertical y un horizontal; unir videos de la cámara (MP4) con otros descargados; oír el paso de uno a otro; guardar; cerrar la app y volver a abrir el primer video (¿pide los otros o los encuentra?).

**Sigue, en orden:** escritura por partes al exportar (todo va en memoria: un montaje largo puede no caber); posición del encuadre; texto y música.

## LEER PRIMERO: informe de duplicados (27 dic)
- Cada grupo (no idéntico) tiene «Copiar informe» (`analysis/report.js`). Sin probar en APK.
- Cuando el usuario pegue un informe de un falso positivo, ajustar `fine-math.js` / `match.js` y añadir esas medidas como caso en `tests/`. Pedirle también informes de pares correctos para no perderlos.
- Los pares que NO se detectan no tienen informe todavía.

## LEER PRIMERO: duplicados (27 dic, último)
- Fallo: dos videos 752×848 de 5:58 (113 y 71 MB, SSIM 0,9898, 100 % en Comparar) no salían en ninguna exigencia. Causa en el código: imagen casi quieta → «sin evidencia» salvo peso ±2 %.
- Arreglo: `match.js` los marca `still` y `fine.js`/`fine-math.js` compara zonas a 128 px y volumen del audio. `RESULTS` .4 recalcula los grupos guardados.
- **Sin probar en APK ni con sus archivos.** Umbrales (zonas 7/10/14, audio .15) sin calibrar con videos reales.
- Falta: videos casi quietos recortados (distinta duración, `deep.js` exige cambios de imagen); juego de pruebas con pares reales (iguales y parecidos pero distintos).

## LEER PRIMERO: estado del editor (27 dic, último)
Manda sobre las secciones antiguas sobre el editor. Pedir el ZIP más reciente.

**Pedido del usuario:** editor de video general (no solo cortes), cambios de raíz y sin parches, diseño de app, .md al día.

**Hecho, nada probado en navegador ni en el APK** (solo `npm test` y compilación)
- «Editar video»: Cortar, Velocidad (0.5 a 2×, cambia el tono), Formato (original, 9:16, 1:1, 16:9, rellenar), Imagen (girar, voltear), Sonido (silenciar).
- Vista previa propia en lienzo (`preview/player.js`), sin `<video>`; composición común con la exportación (`compose/paint.js`).
- Corregido (por confirmar): portada gris, iconos sin imagen en la tira, tirón al pasar un corte, «Mover» cambiaba de bloque.

**Falta, en orden**
1. Que el usuario pruebe en el APK (fluidez, sonido, exportar).
2. ~~Unir varios videos~~ hecho (ver arriba).
3. Ajustar posición del encuadre, texto, música.
4. Escritura por partes al exportar (hoy en memoria); combinado: parche y bordes.

## LEER ANTES QUE TODO: traspaso del 25 de diciembre de 2026 (último)

**Cómo compilar:** reemplazar el proyecto con el ZIP, `npm install`, `bash subir.sh` (regenera `docs/`, que es lo que empaqueta el APK; el ZIP trae `docs/` sin regenerar).

**Hecho en esta sesión**
- Borrar del teléfono desde Duplicados (`duplicates/phone.js`, `AdentroPlugin.remove`). El usuario lo probó en el APK y funciona.
- Flexible ya no cancela el análisis Estricto; se indica «en segundo plano».
- Recuperación: los grupos de duplicados se guardan; el análisis por archivo se guardaba como versión 6 y se leía como 7, por eso se repetía todo. Corregido (`VERSION` en `probe.js`) y comprobado en Chromium (2 imágenes analizadas antes, 0 al recuperar). Falta comprobar en el APK.
- Archivos de 100 MB o más elegidos con «Subir carpeta»: se recuerda su ubicación en vez de copiarlos. Sin probar en Android.
- Ajustes rediseñados con sección Almacenamiento. «Instalar app» y aviso de cierre ocultos en el APK.

**Pendiente, en orden**
1. Recuperación confirmada por el usuario en el APK con videos (no vuelve a analizar). Falta confirmar con un video de más de 100 MB. Si solo el grande se vuelve a analizar, revisar si cambia `lastModified` al reabrirlo (la clave es nombre|tamaño|fecha).
2. Importación: hecho (sin probar en APK) progreso con cancelar, carga directa de carpetas sin pregunta y sin repetir el mismo documento. Falta borrar/recuperar lo elegido como archivos sueltos.
3. Recuperar archivos grandes sueltos o compartidos (hoy solo los de carpeta).
4. Revisar las demás pantallas pensando en el móvil (visor, comparador, herramientas, Proyectos).
5. Ajustes: probar la pantalla nueva; valorar limpiar la caché del conversor de video.
6. Al recuperar sin nada nuevo, evitar que aparezca «Analizando» mientras solo se lee lo guardado.

**26 de diciembre, el usuario respondió «todo bien» tras estos cambios:** aviso de carpeta ancho y visible; «Detener» ya no reanuda solo (botón «Continuar»); vaciar la bandeja detiene el análisis; Proyectos a pantalla completa sin «Cerrar»; Visor sin flecha; Ajustes → Administrar va directo.

**Revisión del motor del Visor (26 dic):** `signatureOf` reduce por mitades (antes, una copia comprimida de una foto con mucho detalle daba 0.739 y no se detectaba); `VERSION` 8, así que todo se analiza una vez más. Un archivo ilegible ya no tumba la búsqueda de duplicados. Falta probar en el APK (incluida la velocidad). Por revisar: videos recortados a la vez al inicio y al final (`deep.js` solo prueba desfases de ±3 s).

**26 dic, por probar en el APK:** desfase guardado; fila de zoom fija; videos horizontales apilados en el teléfono; barra de duplicados marcados reordenada.
**Ideas pendientes:** métricas SSIM/MS-SSIM/VMAF (principales, para comparar calidad) con PSNR, nitidez y ruido de apoyo; grupos de duplicados que se parten (se compara contra un representante); comparar más de 4 a la vez; el zoom de cámara quizá cuente como agitación (falta precisar).

**26 dic, por probar en el APK:** comparación salta a instantes seguros (centro de cuadro) y repinta a los 300 ms; ajuste de desfase de 1 cuadro; A y B no se pueden repetir. Las métricas SSIM/PSNR/nitidez/ruido ya existen («¿Cuál tiene mejor calidad?»); no se agregan más.

**26 dic:** botón «Buscar parte repetida» (comparación → Desfase; `analysis/overlap.js`, precisión de 2 s, sin probar con videos reales). Se quitó el número de cuadro del reproductor. Pendiente: cortar y unir automático con la mejor calidad, y barra con las dos marcas del tramo.

**26 dic:** en Duplicados, «Buscar partes repetidas en mis videos» (todos contra todos, lectura cada 2 s guardada). No se marcan para borrar. Sin probar con videos reales ni en el APK.

**26 dic, por probar en el APK:** quitado el hueco sobre el título; en Duplicados, «Filtros → Ordenar grupos» (por cantidad de archivos o parecido).

**26 dic, por probar en el APK:** las listas de opciones abren un panel inferior propio (`core/27-selector.js`).

**26 dic, por probar en el APK:** duplicados en espejo (`signature.flip`, etiqueta «Volteado») y estirados hasta 35 % (`match.forShape`, más exigente). En «Comparar», botón «Voltear» (se activa solo si es espejo). «Buscar parte repetida» ya entiende espejos.

**26 dic:** se sugiere conservar el más largo (`rank.js`) y hay aviso al quitar o borrar algo más largo que lo que se conserva (`lostContent`). Criterio del usuario: máximo contenido aunque sea peor calidad.

**26 dic:** ±1 cuadro repite al mantener; desfase limitado a la duración; «Alinear solo» busca en todo el video si lo rápido falla (`moment.findAnywhere`). Por revisar: videos con franjas negras o recorte distinto.

**Forma de probar para el usuario:** explicar los pasos del teléfono sin jerga.

---

## LEER PRIMERO (estado al 2026-12-25)

**Producto:** Adentro. Herramientas de archivos que funcionan en el dispositivo; web/PWA y APK. No se publicará en tiendas. El usuario escribe en español, prioriza el **APK en Android** (sin dañar la PWA ni la web), quiere que se sienta una app de verdad y acepta rediseñar o rehacer lo que haga falta. Para duplicados suele guiarse por **Flexible**.

**Identidad:** tema oscuro por defecto (#110F14, coral #FF6B4A), claro (#F4F1EA) y sistema. Símbolo «a» con punto coral.

### Hecho y confirmado por el usuario en el teléfono
- **Recuperar conserva los análisis.** Sondeos y grupos de duplicados van a IndexedDB `ad-mm` (`dups|<exigencia>`) si la copia automática o «Recordar» están activos. La identidad es nombre|tamaño|fecha, sin ruta (`features/visor/library.js`). En el APK se ofrece recuperar aunque se reabra enseguida.
- **Cambiar de exigencia no cancela el análisis en curso**; solo se interrumpe si la elegida no tiene resultados. El progreso dice «en segundo plano».
- **Borrar del teléfono desde Duplicados** (`duplicates/phone.js`, `AdentroPlugin.remove`). Regla que no se debe relajar: en el grupo debe quedar otro documento distinto del mismo proveedor. Tandas de 20.
- **Archivos de 100 MB o más** de una carpeta no se copian: la copia automática guarda su URI y se reabren con `AdentroPlugin.restore`.
- **Ajustes rediseñado** en grupos, con almacenamiento (`core/15-ajustes.js`, `styles/60-ajustes.css`).
- «Instalar app» y el aviso al cerrar ya no salen en el APK.

### Límites conocidos
- Borrar y recuperar archivos grandes solo funciona con «Subir carpeta» cargada en «Mis archivos» (no como proyecto, ni archivos sueltos o compartidos).
- Tras recuperar, solo los grandes reabiertos conservan la referencia para borrar; los demás hay que volver a elegirlos.
- Un archivo renombrado dentro de la app y recuperado por URI vuelve con su nombre original.

### Pendiente, en orden
1. **Importación en Android:** progreso y cancelar al leer carpetas grandes (`walk` en `AdentroPlugin.java` avisa solo al final, tope 20000), no reimportar lo ya cargado, permisos que se conservan también para archivos sueltos (abrirlos con selector nativo) para que se puedan borrar y recuperar.
2. **Revisar las demás pantallas** con criterio móvil: inicio, herramientas (metadatos, PDF, imagen, video, SVG, Markdown, lote), visor, comparador, Proyectos (`core/18-proyectos.js`, mezcla interfaz y datos: conviene separarlo) y «Opciones del visor», que debería integrarse en Ajustes.
3. Textos de `body.html` sobre instalar la app, que aún pueden verse en el APK (sin comprobar).
4. Icono y detalles previos: fuente Sora, marca «Adentro» (conflictos conocidos), firma fija del APK, mudanza a Firebase Hosting y repo privado, decidir conversor con `docs/prueba-conversion.html`.

### Cómo trabajar
- `npm install`, `npm test`, `python3 build.py`, `bash subir.sh`. El APK lo compila GitHub Actions (`.github/workflows/apk.yml`) al cambiar `docs/**` o `apk/**`.
- `docs/` se genera: editar en `src/` y recompilar. **El `docs/` de este ZIP puede estar atrasado** (en el chat no estaba `mediabunny`); no copiarlo encima del repo.
- Claves de almacenamiento `ad-*` y `adentro.*`; `src/core/00-legado.js` traslada las antiguas.

## 1. Qué es
App web de un solo HTML (`docs/index.html`), instalable (PWA), para trabajar archivos sin subirlos a ningún servidor:
metadatos, PDF, Markdown, SVG, imagen, video, lote, huella SHA-256, proyectos y visor.

## 2. Qué se pidió
- Mejorar mucho la experiencia de uso: que se sienta una app, no una página. Se aceptan cambios radicales.
- Revisar también arquitectura y código, no solo lo visual. Ser crítico.
- Un apartado a la vez: analizar, proponer, acordar, implementar, comprobar.

## 3. Hecho: apartado Visor y Comparar
- Un solo Visor a pantalla completa: galería, archivo individual, comparador (hasta 4) y duplicados.
- Comparador: lado a lado, cortina, alternar; reproductor sincronizado, desfase manual y automático, zoom, sonido.
- «Calidad y comparar» retirada como pantalla: sus medidas están en el panel de datos. Admite audio.
- Videos que el navegador no reproduce: aparecen «Sin vista previa» y se miden los datos del contenedor.
- «Atrás» del teléfono cierra capa por capa.
- Decisiones: no declarar un «ganador»; módulos ES + Node + esbuild; salida en un único HTML.

### Duplicados (rehecho)
Las copias exactas y sus versiones recomprimidas caen en el mismo grupo; comprueba color además de forma;
exigencia estricta/normal/flexible; marcar qué quitar por archivo y quitar todo de una vez (nunca el grupo entero);
«No son duplicados» se recuerda. Falta probar los umbrales con fotos y videos reales.
Límite de la web: quita de la lista, no borra de la galería del teléfono.

### Flujo «carpeta → duplicados → comparar» (última mejora)
Botón «Carpeta» en el Visor (lee sin copiar ni guardar); la identidad de un archivo incluye su ruta; pantalla encendida y
tiempo restante; «Revisar uno por uno» por grupos; cuadro exacto y avance manteniendo pulsado; modo «Diferencia»;
«Ver el momento más distinto» tras medir. Pendiente: APK con código nativo compilado en GitHub Actions para poder
borrar de la galería (sin decidir).

## 4. Cómo está organizado
    src/app/router.js              capas a pantalla completa e historial
    src/shared/                    formatos y ayudas de DOM
    src/features/visor/
      analysis/                    firmas, duplicados, desfase, quality/
      gallery/ viewer/ compare/
      library.js  query.js  quality-view.js  settings.js  index.js
    src/core, modules, engines     código anterior (scripts concatenados, globales)
    tools/bundle.mjs               empaqueta los módulos; build.py los inserta
    tests/                         `npm test` (12 pruebas)

Compilar: `npm install` (una vez) y `python build.py`. Requiere Node 20+.
Abrir sobre archivos concretos: `Visor.visor.show([file])`.

## 5. Instalación pendiente de confirmar
Hay que **reemplazar toda la carpeta `src`** (copiar encima deja archivos viejos que duplican cosas) y copiar el resto.

## 6. Sin comprobar
MP4/HEVC grandes reales del teléfono, iPhone, gestos táctiles, pantalla completa, compilación en Windows,
compresor y conversor de video tras los cambios (no cargan abriendo el archivo directamente).
Las pruebas de navegador se hicieron en Chromium con videos cortos.

## 7. Siguiente apartado: Inicio y lista de archivos (solo analizado, nada cambiado)
Problemas vistos a 390 px:
- El Inicio mide 1.882 px: zona de carga, texto, cuatro enlaces y muchas tarjetas compiten.
- Con una herramienta abierta, el título se corta («Hu…») y el botón «Directa» cae a otra fila.
  A 1366 px se sale de la pantalla.
- Se navega simulando clics en botones ocultos (`#m-meta`, etc.) y el estado se deduce de clases del `body`.

Propuesta (falta que el usuario la apruebe):
- Cabecera: atrás, título y un menú (Proyectos, Ajustes, Visor, Directa).
- Inicio: zona de carga, proyectos recientes y herramientas compactas agrupadas (Documentos, Imagen, Video y audio).
- Con archivos: lista a la izquierda (móvil: arriba) y acciones abajo en móvil.
- Ampliar `app/router.js` para navegar entre pantallas; conservar el registro `Visor.actions`, que es buena base.
- Mover el shell a `src/features/home/` y el estado del espacio de trabajo a `src/app/`.

## 8. Compresor de video (documento «contexto-proyecto-video-compressor.md»)
Pide: comprimir sin terminal, web y Android, local, lotes, cola, perfiles, historial, comparar.
Ejemplo: MP4 H.264 720×1280, 59,76 fps, 15:54, ~31,5 Mbps, ~3,5 GB, sin audio.

### Recomendación: no crear un proyecto aparte; hacerlo dentro de Adentro
Ya existen: compresor de un video (`modules/75-comprimir-video.js`), lectura de metadatos, comparador,
SSIM/PSNR, PWA instalable y la regla de no subir nada.

Problema del compresor actual: usa FFmpeg.wasm de un solo hilo con x264. Para 15 minutos a 60 fps
es previsible que sea impracticable por lentitud y memoria (no se ha medido).

Motor propuesto: **WebCodecs mediante Mediabunny** (codifica con el hardware del equipo cuando puede y
lee y escribe por partes). FFmpeg.wasm queda como respaldo para formatos raros en archivos pequeños.

Qué cambiaría del plan original:
- React/TypeScript/Vite: no. Sería reescribir lo que ya hay. Sí módulos ES; tipos con JSDoc si hacen falta.
- Capacitor/Kotlin/Media3: aplazar. Android Studio pide 8 GB de RAM como mínimo y el PC tiene 4 GB.
  Primero PWA; nativo solo si hace falta codificar en segundo plano y la web no alcanza.
- `CompressionEngine`: buena idea. Añadir `capabilities()` para no mostrar controles que el motor no aplique.
- Calidad constante: Mediabunny ofrece `quantizer` (parecido al CRF) solo donde el equipo lo admita.
- Codificar por hardware suele dar peor calidad por bit que x264 lento: hay que comparar con muestras.

Tamaños aproximados para el ejemplo (solo cálculo bitrate × duración): 8 Mbps ≈ 954 MB,
6 Mbps ≈ 715 MB, 4 Mbps ≈ 477 MB. La calidad hay que verla.

Riesgos por comprobar: soporte de codificación H.264/HEVC en su teléfono, pantalla apagada o app en
segundo plano (pausa o corta el trabajo), espacio para guardar la salida, temperatura y batería.

Si solo urge ese video, se puede hacer ya en el PC con FFmpeg instalado (tardará):

    ffmpeg -i entrada.mp4 -c:v libx264 -preset slow -crf 23 -fps_mode passthrough salida.mp4

Probar antes con 30 s (añadir `-t 30`) y subir calidad bajando el CRF.

## 9. Orden recomendado
1. **Prueba técnica** pequeña: página que comprima 30 s del video real con Mediabunny en el teléfono,
   midiendo tiempo, tamaño y calidad con el comparador. Decide si basta la web.
2. Inicio, cabecera y navegación.
3. Compresor nuevo: `src/features/compress/` con `engines/`, `queue/`, `history/`, `ui/`.

### Prueba técnica creada (falta ejecutarla en el teléfono)
`docs/prueba-compresion.html` (fuente en `tools/prueba/`, se regenera con `node tools/prueba.mjs`; Mediabunny 1.66.5).
Comprime 30 s a 4, 6 y 8 Mbps y da tiempo, tamaño estimado y SSIM; tiene botón «Copiar informe».
Necesita https (el sitio publicado). Probada solo en Chromium de escritorio, sin aceleración por hardware.
Primer informe (Poco X6 Pro 5G, Chrome 156; video 1081×1920, 30 fps, 40 min, 1.913,5 MB, H.264 ≈ 6,4 Mbps):
codifica H.264 por hardware; pidiendo 1,9 y 2,9 Mbps salió 4,7 en ambos; 30 s tardaron 16–20 s
(completo ≈ 1.422 MB en 21–27 min); SSIM 0,9952. H.265 dio «no puede codificar» (antes de corregir el ancho impar).
La página ahora prueba 5 modos de control y permite 720p.
Segundo informe: hardware variable 4,7 Mbps (≈1.422 MB, ~24 min); **software variable 3,1 Mbps (≈938 MB, ~44 min, SSIM 0,993)**;
720p: hardware 3,6 Mbps, software 3,1 (≈922 MB, ~31 min). Hardware constante no admitido; «calidad constante» dio salida rota.
**Compresor aparcado por decisión del usuario.** Prioridad: Visor, duplicados y reestructuración.

## 10. Cómo trabajar
Explicar decisiones y comandos, ser crítico, etapas pequeñas verificadas, no añadir dependencias sin motivo,
no afirmar que algo funciona si no se comprobó, conservar siempre los originales.

## 11. Cambios del 24 de diciembre de 2026
- Nombres sin la carpeta raíz (`shortName`); tiempo restante por fase fotos/videos (`analysis/eta.js`); sin parpadeo al cambiar exigencia.
- Inicio tipo app: herramientas tocables y barra inferior (`core/25-inicio.js`, `styles/80-inicio.css`). Sustituye en parte la propuesta del punto 7.
- Pendiente: navegación real entre pantallas (router), pantalla de herramienta, proyectos recientes en Inicio; probar duplicados con archivos reales; decidir APK.
- Duplicados: segunda revisión (`analysis/deep.js`) para videos de distinta duración (final del corto dentro del largo, arranque desfasado, fotogramas lisos).
- Reproductor: el reloj espera a los videos que cargan. «Grupo N de M» centrado en móvil; filtro resaltado al abrirse.
- Con archivo abierto en móvil: cabecera con menú ⋮, ficha y barra de edición compactas. Siguiente: que «atrás» del teléfono vuelva al Inicio desde una herramienta.
- «Atrás» en toda la app: `app/router.js` es el único dueño del historial (`Visor.router`): niveles archivos (1) → herramienta (2) → Visor (10); una capa puede vetar. Pantallas nuevas: `Visor.router.follow(nivel, onBack)`.
- Navegación principal: `app/nav.js` (`Visor.nav.add`) es la única lista; de ella salen cabecera, menú ⋮ y barra inferior.
- Criterio del usuario: resolver de raíz, escalable y coherente con toda la app; sin parches.
- Regla: nada se pierde al cambiar de sección. El shell conserva la pantalla de cada herramienta (`views`); una herramienta de motor declara `resume(files)`. El análisis del Visor sigue al cerrarlo. Los atajos globales deben ignorar pantallas ocultas.

## 12. Duplicados: resultados variables y progreso (24 dic 2026)
Causas: orden de agrupado no total; video sin soltar tras un fallo; fallos de la segunda revisión guardados como «no»;
cuadro leído justo tras `seeked`; resultados de otra exigencia o dos trabajos a la vez.
Cambios: orden total; `seekTo`; reintentos y botón «Reintentar»; aviso de análisis incompleto; barra con porcentaje;
% de parecido por grupo; caché de análisis v7 (lo guardado antes se recalcula).
Comprobado: `npm test` (19 pruebas) y 4 escaneos iguales en Chromium de escritorio con videos cortos.
Sin comprobar: en el teléfono con la carpeta real.

## 13. Ajustes, cabecera del Visor y aviso de duplicados (24 dic 2026)
- Ajustes es pantalla completa (dialog + `Visor.router`, nivel 5). «Opciones del visor» sigue siendo ventana.
- Visor: «Carpeta» arriba a la derecha; buscador, orden y filtros se desplazan con el contenido; quedan fijos cabecera y pestañas.
- Los duplicados se buscan al terminar el análisis, con aviso y barra; tocar la pestaña ya no reinicia la búsqueda.
- Tarjetas de duplicados con botones alineados.
- Comprobado en Chromium a 390 px con videos cortos; falta en el teléfono.

## Identidad

- Nombre: Adentro . Tema oscuro por defecto (#110F14, coral #FF6B4A), claro (#F4F1EA) y sistema: `src/core/02-tema.js` y `src/styles/95-adentro.css`. Iconos: `tools/make_icons.py`. Las claves anteriores se trasladan en `src/core/00-legado.js`.

## APK (Capacitor)

- `apk/` envuelve `docs/` (ya compilado) y `.github/workflows/apk.yml` genera un APK de depuración en GitHub Actions.
- `src/core/02-apk.js` solo actúa dentro del APK: guarda en `Documentos/Adentro` lo que en la web se descarga.
- Pendiente: probar en el teléfono; acceso persistente a carpetas (el botón «Carpeta» no está adaptado); borrar de la galería; firma fija para actualizar sin desinstalar.

## 14. APK en el teléfono (25 dic 2026)
- `features/visor/media.js`: reserva de 4 reproductores compartida por visor y comparador; pone `poster` (sin él Android dibuja su ▶ estirado). Se libera al cerrar el Visor.
- Modos del comparador en fila propia en móvil. Proyectos respeta áreas seguras (`--safe-area-inset-*` de Capacitor 8 con `env()` de respaldo).
- `Visor.native` / `Visor.here` para textos según APK o web. Vibración al mantener pulsado; pausa en segundo plano.
- Comprobado: `npm test` (19) y Chromium 360 px simulando el APK. Falta en el teléfono.

## 15. Funciones nativas (25 dic 2026)
- `apk/java/AdentroPlugin.java`: selector de carpetas, recibir «Compartir», pantalla encendida. Entrega archivos por el selector del WebView (File reales, sin copiar). Sin compilar ni probar en Android.
- `Visor.folderPicker` es el único camino para carpetas; `Visor.awake(motivo, sí/no)` el único para la pantalla.
- `features/visor/swipe.js`: deslizar en el visor; transiciones en `visor.css`.

## 16. Fluidez del visor y del comparador (25 dic 2026)
- El visor tiene barra de reproducción propia (`viewer/transport.js`); no se usan los controles nativos.
- Los videos no se sacan del escenario ni se sueltan al cerrar el Visor (máximo 4, `media.js`); se sueltan si se analizan archivos con el Visor cerrado.
- Cortina, Alternar y Diferencia se dibujan en un lienzo (`compare/screen.js`); las búsquedas van a la par (`player.js`).
- Duplicados: un resultado por exigencia en memoria (`library.js`); se anulan al descartar, recuperar o reintentar.
- Cambio de sección: `router.closeFrom(5)` y apertura en el mismo instante; las secciones no se animan enteras.
- Comprobado: `npm test` y Chromium móvil (también con CPU x4). Sin comprobar: en el APK ni en el teléfono.

## 17. Carpetas, sonido, duplicados y comparador (25 dic 2026)
- Carpetas en APK: el fallo era que Capacitor pisa el WebChromeClient en `loadWebView()`. Ahora `MainActivity` llama `attach()` después de `super.onCreate`. Sin compilar ni probar en Android.
- `analysis/tracks.js` (Mediabunny): pista de audio y tiempo real de cada cuadro. El visor silencia con `volume`, no con `muted` (el tirón está sin confirmar en el teléfono).
- Duplicados: resultado por exigencia que no se oculta (`dupView`); `deep.js` guarda evidencia y la juzga por nivel; el análisis pausa mientras se reproduce.
- Comparador: los 4 modos en un lienzo; en pausa todos buscan y se repinta una vez; paso por cuadros del video de más fps.
- `shared/dom.js` `mount()`: usarlo en vez de `replaceChildren` cuando haya hijos opcionales (origen del texto «null»).
- Comprobado: `npm test` (23) y Chromium a 390 px con WebM de prueba.

## Editor de video (27 dic): estado actual
El usuario prueba todo en el celular con el APK. Quiere el corte como InShot, los .md siempre al día y **todo con diseño de app moderna, sin apariencia de página web**. Plan: `adentro-editor-video-plan.md`.

**Hecho** (47 pruebas pasan; pantalla comprobada solo en Chromium de computador)
- `src/features/editor/`: `timing/` (cuadros, tira), `project/` (segmentos, historial), `ui/editor.js`, `export/render.js`, `editor.css`. Acción «Cortar video» dentro del paquete `visor`.
- Pantalla completa: cursor fijo, tira con miniaturas y bloques, reproducir, dividir, borrar, mover, bordes arrastrables en el bloque elegido, cuadro a cuadro, zoom con botones, deshacer/rehacer, autoguardado, exportar MP4 (recomprime, en memoria).

- «Cortar video» abre el editor directo (acción `run`, sin pantalla intermedia ni barra inferior); barra de herramientas con iconos.

- 27 dic: duplicados de videos casi quietos (causa probable, sin comprobar con los archivos del usuario: 0 duplicados con SSIM 1); la medida de calidad se recuerda con la app abierta; tarjetas «¿Cuál conservas?».

- 27 dic: botón «Encajar recorte» en el comparador (`analysis/place.js`): coloca el pedazo en su sitio en todos los modos y el SSIM usa la zona común. Sin probar en APK.

- 27 dic: «Guardar combinado» (`editor/export/combine.js`), aparece tras «Encajar recorte»: recorte encima, audio del completo, recomprime en memoria. Sin probar en APK.

**Falta**
- Combinado: elegir de cuál sale el audio, suavizar bordes e igualar color, respetar el volteo, fondo negro/borroso cuando ninguno cubre todo.
- Casos donde a los dos les falta algo (el encaje solo cubre uno dentro de otro). Que los duplicados reconozcan recortes.
- Nitidez y demás medidas aún se calculan sobre el cuadro entero.
- Confirmar en el APK que la carpeta con los dos videos da 1 grupo. Si no, revisar firmas (`probe.js`) y parejas descartadas.
- Modernizar las demás pantallas de herramientas (encabezado, «Tus archivos», barra inferior de acciones).
- Probar en el APK (fluidez, arrastre, botón atrás, guardar el archivo).
- Zoom con dos dedos; reordenar manteniendo presionado; varios videos en la tira.
- Copia sin recomprimir y escritura por partes. Vista previa exacta (hoy `<video>`).
- Después: parche y bordes (etapas 2 y 3).

## 27 dic: editor general (sin probar en APK)
- «Editar video»: menú por categorías (Cortar, Imagen, Sonido). Girar, voltear y silenciar por segmento.
- Vista previa propia en lienzo (`editor/preview/player.js`), sin `<video>`; composición común con la exportación (`editor/compose/paint.js`).
- Falta: recorte de encuadre, texto, música.

## 31 dic: Comparar (sin compilar ni probar)
- Entrada propia en Herramientas; reproducción sincronizada A/B; cortina arrastrable sobre el video; alternar sin espera (se quitó el doble toque; el zoom se quita con un botón).

## 31 dic (2): exportado borroso y Comparar (sin compilar ni probar)
- El primer bloque ya no encoge a los demás; mínimo de 0,12 bits/píxel en «Como el original».
- Comparar: desfase con barra, cuadro a cuadro y búsqueda automática; metadatos y prueba de detalle.
