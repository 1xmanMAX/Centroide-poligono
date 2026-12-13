# To-do de mejora continua (revisión completa, 2026-12-13)

Revisión de toda la app (rama `libre`, 1.15.0): funciones, organización, qué pasa al tocar cada cosa, giro del
teléfono, pantallas grandes, accesibilidad, rendimiento y algoritmos. P0 = fallo/rotura, P1 = mejora clara,
P2 = pulido. Cada área la implementa un agente en su rama `libre-mejora-<área>`; se marca [x] al integrar.

Contexto: MainActivity declara `configChanges` completos, así que girar NO recrea la actividad; los riesgos son
layouts solo verticales, falta de insets laterales (`safeDrawing`/`displayCutout`), ausencia de layouts
adaptativos y pérdida de trabajo si Android mata el proceso.

## A. Inicio, navegación, Ajustes, Bóveda y componentes (`libre-mejora-inicio`)
P0
- [x] A1 Bóveda: el bloqueo por inactividad/segundo plano corta operaciones largas (cifrar, sacar, PDF) → contador de operaciones en curso; `touch()` en el progreso.
- [x] A2 Bóveda: el visor no deja pasar de página (gestos) ni limita el arrastre → ceder el gesto al pager sin zoom, límites, doble toque.
- [x] A3 Bóveda: páginas decodificadas a tamaño completo, más grandes que la caché → inSampleSize correcto + cachés separadas.
- [x] A4 Alertas sin scroll: en horizontal/letra grande/teclado los botones quedan fuera → contenido desplazable, botones fijos, imePadding. — Sin imePadding explícito: el Dialog de Compose ya ajusta su ventana al teclado (decorFitsSystemWindows) y añadirlo duplicaría el margen; el contenido desplazable cubre el caso.
- [x] A5 Bóveda: la barra «Abierta con la clave de recuperación» tapa la cabecera y tiene poco contraste.
P1
- [x] A6 Inicio: cuadrícula fija de 2 columnas → adaptativa + ancho máximo centrado.
- [x] A7 Insets laterales (muesca/barra de navegación en horizontal) en Inicio y Bóveda.
- [x] A8 Inicio en horizontal: cabecera compacta, degradado menor.
- [x] A9 Eliminar documento con «Deshacer» (snackbar) en vez de borrado inmediato.
- [x] A10 Selección múltiple en Inicio: Compartir, Mover a la Bóveda, Eliminar, Seleccionar todo.
- [x] A11 Menú ••• sin duplicados (Importar, Bóveda, Foto GPS); icono propio para Álbum; Ordenar.
- [x] A12 Recordar vista cuadrícula/lista entre arranques.
- [x] A13 Errores en español (nada de `t.message` en bruto); Renombrar y Nueva obra avisan si fallan.
- [x] A14 «Mover a la Bóveda» sin Bóveda: tras crearla, completar el traslado.
- [x] A15 Tarjetas legibles con TalkBack (título, páginas, fecha).
- [x] A16 Recordar el último modo de escaneo al abrir la cámara desde Inicio.
- [x] A19 La capa de progreso intercepta el botón atrás.
- [x] A20 Escanear dentro de la Bóveda no debe pedir la huella dos veces.
- [x] A21 Textos: «PinDesk» (no PixPin), sin jerga «extra REVIEW», marca unificada.
- [x] A23 Ajustes sin parpadeo inicial de interruptores.
- [x] A24 Ajustes › Escaneo: explicaciones como subtítulo de cada fila, no un párrafo.
- [x] A25 Ajustes y Bóveda con ancho máximo en tablets.
- [x] A30 Visor de la Bóveda con Compartir y ••• y estado «sin páginas».
- [x] A31 Bóveda: cuadrícula adaptativa, accesibilidad, botón ••• de 48 dp.
- [x] A36 Componentes con altura fija (buscador, filas de menú) que cortan texto con letra grande.
P2
- [x] A16b Objetivos táctiles ≥ 48 dp (más, chips, borrar búsqueda, atrás, botones de texto).
- [x] A17 Fecha relativa que se actualiza; A18 «Recientes» → «Todos», importación en cola o aviso.
- [x] A22 Lista y detalle en pantalla expandida (Ajustes, Bóveda). — HECHO solo en Ajustes (dos paneles ≥ 840 dp). En la Bóveda NO: el visor sigue a pantalla completa a propósito (privacidad: nada descifrado junto a la lista, y menos superficie de fallos).
- [x] A26 Ajustes recuerda el scroll al volver; A27 valores reales en filas (no fijos); A28 sin datos duplicados, licencia legible.
- [x] A29 Apariencia: vista previa fiel, accesible; «Negro puro» solo en oscuro.
- [x] A32 Bóveda: sin acciones duplicadas; A33 crear Bóveda con botones grandes y clave fuera del estado guardado; A34 Restablecer con autenticación, «Copiar» visible; A35 cajas de texto se reinician. — A35 revisado: el estado vive dentro del diálogo y se descarta al cerrarlo; no hacía falta cambio.
- [x] A38 Doble toque en botones de alerta ejecuta la acción dos veces.

## B. Escáner, revisión, editor, DNI, álbum, exportar, PDF, algoritmos (`libre-mejora-escaner`)
P0
- [x] B5 Modo DNI en horizontal: el marco guía desborda la pantalla y el recorte sale mal.
- [x] B13 «Filtro para todas las páginas» se aplica a una selección antigua.
- [x] B19 Editor en horizontal: vista previa diminuta → disposición en dos paneles (también tablets).
- [x] B28 Álbum: guardar en Descargas/Galería falla en Android 7–9 (falta permiso).
P1
- [x] B1 Insets laterales en todas las pantallas del flujo; B2 botones redondos con área táctil de 48 dp; B3 anchos máximos en tablets y degradado menor en horizontal. *(Hecho en Revisión/Exportar/Comprimir/álbum/cámara; el degradado de FloatingBar y el área táctil global de IconCircleButton están en ui/components → agente A.)*
- [x] B6 Cámara de escaneo: en teléfono, bloquear en vertical y girar solo iconos; rail lateral en tablets.
- [x] B8 «Listo» no bloquea con «Preparando documento…»: ir a Revisión con páginas «Procesando…».
- [x] B9 Autocaptura por tiempo estable (no por número de cuadros) → igual en gama baja y alta.
- [x] B10 Recuperar capturas si Android mata la app justo después de disparar.
- [x] B14 Visor de páginas con Girar y Eliminar (con Deshacer).
- [x] B15 Compartir PDF en un toque desde el documento.
- [x] B20 Deshacer/Rehacer general en el editor; B21 «Borrar todo» de trazos con Deshacer.
- [x] B25 DNI: posible cierre por bitmap reciclado; B26 «Editar DNI» en horizontal.
- [x] B29 Editor de álbum en horizontal/tablet; B30 menos acciones visibles (4 + «Más»); B31 caché de recortes limitada por memoria.
- [x] B35 La exportación sigue aunque se salga de la pantalla (trabajo en segundo plano con notificación y Cancelar).
- [x] B40 Procesado cancelable a mitad (slider más fluido en gama baja).
P2
- [x] B4 Textos unificados («Girar»), errores en español; B11 objetivos táctiles en cámara; B12 aviso al emparejar DNI desde galería.
- [x] B16 Miniaturas con estado de carga/error; B17 tareas masivas no se cortan a medias; B18 OCR del visor bajo demanda en gama baja.
- [x] B22 Doble toque en «Listo» del editor; B23 borrador del editor si muere el proceso; B24 «Ver original» accesible.
- [x] B27 Galería del DNI protegida; B32 etiquetas/iconos del álbum; B33 copiar sin recomprimir; B34 fondo sin parpadeo.
- [x] B36 Estimación de tamaño de exportación más fiable; B37 recordar formato de exportación; B38 tarjeta de éxito obsoleta.
- [x] B39 Comprimir PDF: pantalla encendida, copia del PDF recibido.
- [x] B41 Prioridad de hilos según interacción; B42 política de rendimiento según memoria y temperatura; B43 corrección de lente también en fotos de >20 MP; B44 la detección registra errores de memoria y reintenta. *(B41 NO hecho: requiere señales de interacción desde la UI compartida; ver PROGRESO.)*

## C. Foto GPS (`libre-mejora-geo`)
P0
- [x] C1 Cámara negra sin aviso: vigilar el estado de la cámara y que llegue imagen; plan B sin extensión/sin análisis; «Abriendo cámara…», «Reintentar», «Usar la cámara del teléfono».
- [x] C2 Modo noche automático que se activa solo y nunca se quita.
- [x] C3 Orientación en tablets/plegables (Android 16 ignora el bloqueo en vertical).
- [x] C4 La foto se registra al instante (sin esperar 5 s al GPS); «Siguiente» no se bloquea sin señal.
- [x] C15 Fotos sin sello tras morir el proceso: re-encolar al arrancar y recuperar disparos huérfanos.
- [x] C16 Exportar espera a las fotos en proceso (no se pierden fotos del ZIP).
- [x] C24 Visor: los textos editados se pierden si se cambia de foto antes de 700 ms.
P1
- [x] C5 Mostrar a qué obra va la foto en la cámara (chip pequeño) desde «Tomar foto» de Inicio. (hecho: aviso «Obra: X · cambiar» 3,5 s al abrir; sin barra fija, que se quitó en 1.12.1)
- [x] C6 Brújula/GPS recomponen toda la cámara 16 veces por segundo.
- [x] C7 Disparos seguidos sin esperar a que se escriba el JPEG.
- [x] C8 Re-estampado sin conexión en segundo plano sin bloquear las fotos nuevas.
- [x] C11 Mejor elección de posición GPS (ventana de 15 s, descarte de saltos, promedio quieto, detección de ubicación simulada).
- [x] C12 Posición antigua marcada como tal; precisión baja marcada.
- [x] C13 GPS solo cuando hace falta (no en toda la galería); aviso de privacidad correcto.
- [ ] C17 db.json: escrituras agrupadas, carga fuera del hilo principal. (NO hecho: agrupar escrituras arriesga perder la última foto si el proceso muere; la carga sigue síncrona)
- [x] C19 Columnas de la galería según el ancho; C20 selección con Eliminar, Seleccionar todo / por mes, arrastrar; C21 miniaturas sin consultas a disco en la composición. (hecho C19/C21 y C20 salvo seleccionar arrastrando)
- [x] C25 Visor con panel lateral en horizontal/tablet; C26 Eliminar con Deshacer.
- [x] C29 El teclado no tapa campos ni botones (imePadding); C30 lote compacto en horizontal y ancho máximo.
- [x] C33 Exportar cancelable y en segundo plano con notificación. (hecho: botón «Cancelar exportación» que corta y borra el ZIP; sin servicio en segundo plano ni notificación: exige servicio en primer plano/WorkManager y manifiesto, fuera de mis archivos)
- [x] C35 Mapa: teselas en paralelo con tope de tiempo; sin red no bloquea la cola.
- [x] C37 Permisos de cámara y ubicación pedidos en orden (no a la vez).
- [ ] C38 Evitar obras duplicadas si la carga pasa a segundo plano. (NO aplica: la carga sigue síncrona; ver C17)
P2
- [x] C9 Tocar el punto GPS muestra detalles; C10 color naranja del disparador explicado o quitado.
- [x] C14 Proveedor de red a menor frecuencia; C18 limpieza de exportaciones viejas.
- [x] C22 Miniaturas nítidas en pantallas grandes, clave por id; C23 contador de selección duplicado.
- [x] C27 Minimapa sin conexión con hueco fijo; C28 «Ver sin sello» respeta el recorte.
- [x] C31 Texto «Problema marcado en la cámara»; C32 Siguiente con pulsación larga = guardar con lo recordado. (hecho C31; C32 NO: «Siguiente» ya abre el lote con lo recordado y un toque guarda)
- [x] C34 ZIP con JPEG sin recomprimir (STORED); C36 precarga de teselas de la obra. (hecho C34; C36 NO: precargar teselas gasta datos sin pedirlo)
- [x] C39 Portada de la carpeta con la miniatura cacheada.
- [x] C40 Código muerto y textos: «Obra» en vez de «Proyecto», «Exportar…», plurales reales, KDoc desactualizado. (hecho: plurales reales, KDoc; se mantiene «proyecto» en textos: es el término mayoritario y renombrar rompe tests/capturas)

## D. Revisión visual (capturas)

Revisión con capturas Robolectric (`RevisionCompletaScreenshotTest`, 75 pantallas: móvil vertical y horizontal,
tablet, claro/oscuro, paleta Azul y otras). Imágenes sintéticas solamente.

- [x] Foto GPS · galería en horizontal: el título grande y el botón de 64 dp no dejaban ver ninguna foto
      (título compacto y botón de 50 dp con altura compacta).
- [x] Foto GPS · fila del lote cortada («3 fotos ·»): número de fotos y fecha en dos líneas.
- [x] `GeoListScreen`: `fillMaxSize().widthIn(max)` no limitaba el ancho (formularios a todo el ancho en tablet);
      orden corregido y la galería usa `GridMaxWidth`.
- [x] Foto GPS · barra de selección en dos filas en horizontal: una sola fila con altura compacta.
- [x] `PrimaryCapsuleButton` desactivado parecía activo («Crear Bóveda»): ahora usa fondo `fill` y texto secundario.
- [x] Bóveda · «La he guardado en un lugar seguro» no parecía pulsable: ahora es un interruptor (`ToggleRow`).
- [x] `FloatingBar` ocupaba todo el ancho de la tablet: máximo 680 dp.
- [x] Tablet · títulos de documentos y de la Bóveda muy cortados (7 columnas estrechas): celda mínima de 164 dp
      en ancho expandido y títulos de la cuadrícula en 2 líneas.
- [x] Cámara · el panel lateral de la tablet mostraba «List» en vez de «Listo»: panel de 360 dp.
- [x] Editar DNI · el control segmentado mostraba «Color mej…»: ahora «Mejorado».
- [x] Inicio y Revisión en horizontal: la cabecera ocupa casi toda la altura (se puede desplazar).
      Inicio: título, búsqueda y ••• en una fila y la Bóveda como píldora junto a las carpetas. `LargeTitleHeader`
      tiene modo `compact` (por defecto con `isCompactHeight`): «‹ Atrás · título/subtítulo · acciones» en una fila
      (Revisión, Foto GPS, Ajustes, Bóveda, Comprimir…). Revisión oculta la línea de ayuda con poca altura.
- [x] Visor de página en horizontal: el degradado superior y la píldora del paginador tapan la página.
      Sin degradado con poca altura y paginador abajo a la derecha (`ViewerPagerOverlay`), al lado de la página.
- [x] Hoja Exportar en horizontal: se ve muy poco antes de los botones (se puede desplazar).
      Documento: hoja ancha en dos columnas (resumen, formato y botones | opciones). Foto GPS: hoja de 900 dp con
      «Qué exportar» + botón a la izquierda y Sello/Calidad/Más opciones a la derecha, asa pequeña.
- [x] Editor de álbum en horizontal: la barra de acciones derecha se corta; título cortado en vertical.
      Rail de 160 dp con las acciones en dos columnas y barra superior más baja; en vertical, título en 2 líneas.
- [x] Cámara de Foto GPS: usa emojis (✕ ☾ ⚡A 📱) en vez de los iconos vectoriales `AppIcons`.
      `RoundIcon` recibe un `ImageVector`: Close, Moon, Phone y los iconos de flash de la cámara del escáner (`flashIcon`).
- [x] Ajustes en tablet: el panel de detalle queda descentrado y con mucho espacio vacío.
      Detalle de hasta 760 dp con márgenes de 32 dp y el título a la altura de «Ajustes».
- [x] Ajustes: «Tamaño del DNI en la hoja» ocupa 4 líneas. Ahora «Tamaño del DNI» · «Ambas caras en A4» (2 líneas).
- [x] Foto GPS · Exportar: la estimación «~4,0 MB → ~4,8 MB» confunde (el tamaño sube).
      Si queda igual o mayor, solo «~4,8 MB»; si baja, «~8,4 MB · ahorra ~26 MB (−75 %)».
- [x] Editar DNI: la fila de herramientas se corta («18…»), solo se ve todo desplazando.
      Botones en filas que se reparten (`FlowRow` centrado), también los de la pestaña Hoja.
- [x] Editor en tablet: el panel lateral está casi vacío.
      Con alto de sobra: pestañas arriba y el panel de la herramienta en una tarjeta debajo, con miniaturas de
      filtro más grandes (`LocalEditorRoomy`).
- [x] Foto GPS · galería en horizontal: aun compacta, la tarjeta «Fotos sin datos» llena la pantalla; se podría
      plegar en altura compacta. Ahora una línea «N fotos sin descripción · Completar» (abre el primer lote).
- [x] Prueba `geo_menu_vertical` inestable («performMeasureAndLayout called during measure layout»): la captura dibujaba
      también ventanas huérfanas de pruebas anteriores (WindowManagerGlobal es estático); ahora solo las de la actividad
      actual.
