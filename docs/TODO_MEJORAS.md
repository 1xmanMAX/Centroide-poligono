# To-do de mejora continua (revisión completa, 2026-12-13)

Revisión de toda la app (rama `libre`, 1.15.0): funciones, organización, qué pasa al tocar cada cosa, giro del
teléfono, pantallas grandes, accesibilidad, rendimiento y algoritmos. P0 = fallo/rotura, P1 = mejora clara,
P2 = pulido. Cada área la implementa un agente en su rama `libre-mejora-<área>`; se marca [x] al integrar.

Contexto: MainActivity declara `configChanges` completos, así que girar NO recrea la actividad; los riesgos son
layouts solo verticales, falta de insets laterales (`safeDrawing`/`displayCutout`), ausencia de layouts
adaptativos y pérdida de trabajo si Android mata el proceso.

## A. Inicio, navegación, Ajustes, Bóveda y componentes (`libre-mejora-inicio`)
P0
- [ ] A1 Bóveda: el bloqueo por inactividad/segundo plano corta operaciones largas (cifrar, sacar, PDF) → contador de operaciones en curso; `touch()` en el progreso.
- [ ] A2 Bóveda: el visor no deja pasar de página (gestos) ni limita el arrastre → ceder el gesto al pager sin zoom, límites, doble toque.
- [ ] A3 Bóveda: páginas decodificadas a tamaño completo, más grandes que la caché → inSampleSize correcto + cachés separadas.
- [ ] A4 Alertas sin scroll: en horizontal/letra grande/teclado los botones quedan fuera → contenido desplazable, botones fijos, imePadding.
- [ ] A5 Bóveda: la barra «Abierta con la clave de recuperación» tapa la cabecera y tiene poco contraste.
P1
- [ ] A6 Inicio: cuadrícula fija de 2 columnas → adaptativa + ancho máximo centrado.
- [ ] A7 Insets laterales (muesca/barra de navegación en horizontal) en Inicio y Bóveda.
- [ ] A8 Inicio en horizontal: cabecera compacta, degradado menor.
- [ ] A9 Eliminar documento con «Deshacer» (snackbar) en vez de borrado inmediato.
- [ ] A10 Selección múltiple en Inicio: Compartir, Mover a la Bóveda, Eliminar, Seleccionar todo.
- [ ] A11 Menú ••• sin duplicados (Importar, Bóveda, Foto GPS); icono propio para Álbum; Ordenar.
- [ ] A12 Recordar vista cuadrícula/lista entre arranques.
- [ ] A13 Errores en español (nada de `t.message` en bruto); Renombrar y Nueva obra avisan si fallan.
- [ ] A14 «Mover a la Bóveda» sin Bóveda: tras crearla, completar el traslado.
- [ ] A15 Tarjetas legibles con TalkBack (título, páginas, fecha).
- [ ] A16 Recordar el último modo de escaneo al abrir la cámara desde Inicio.
- [ ] A19 La capa de progreso intercepta el botón atrás.
- [ ] A20 Escanear dentro de la Bóveda no debe pedir la huella dos veces.
- [ ] A21 Textos: «PinDesk» (no PixPin), sin jerga «extra REVIEW», marca unificada.
- [ ] A23 Ajustes sin parpadeo inicial de interruptores.
- [ ] A24 Ajustes › Escaneo: explicaciones como subtítulo de cada fila, no un párrafo.
- [ ] A25 Ajustes y Bóveda con ancho máximo en tablets.
- [ ] A30 Visor de la Bóveda con Compartir y ••• y estado «sin páginas».
- [ ] A31 Bóveda: cuadrícula adaptativa, accesibilidad, botón ••• de 48 dp.
- [ ] A36 Componentes con altura fija (buscador, filas de menú) que cortan texto con letra grande.
P2
- [ ] A16b Objetivos táctiles ≥ 48 dp (más, chips, borrar búsqueda, atrás, botones de texto).
- [ ] A17 Fecha relativa que se actualiza; A18 «Recientes» → «Todos», importación en cola o aviso.
- [ ] A22 Lista y detalle en pantalla expandida (Ajustes, Bóveda).
- [ ] A26 Ajustes recuerda el scroll al volver; A27 valores reales en filas (no fijos); A28 sin datos duplicados, licencia legible.
- [ ] A29 Apariencia: vista previa fiel, accesible; «Negro puro» solo en oscuro.
- [ ] A32 Bóveda: sin acciones duplicadas; A33 crear Bóveda con botones grandes y clave fuera del estado guardado; A34 Restablecer con autenticación, «Copiar» visible; A35 cajas de texto se reinician.
- [ ] A38 Doble toque en botones de alerta ejecuta la acción dos veces.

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
- [ ] C1 Cámara negra sin aviso: vigilar el estado de la cámara y que llegue imagen; plan B sin extensión/sin análisis; «Abriendo cámara…», «Reintentar», «Usar la cámara del teléfono».
- [ ] C2 Modo noche automático que se activa solo y nunca se quita.
- [ ] C3 Orientación en tablets/plegables (Android 16 ignora el bloqueo en vertical).
- [ ] C4 La foto se registra al instante (sin esperar 5 s al GPS); «Siguiente» no se bloquea sin señal.
- [ ] C15 Fotos sin sello tras morir el proceso: re-encolar al arrancar y recuperar disparos huérfanos.
- [ ] C16 Exportar espera a las fotos en proceso (no se pierden fotos del ZIP).
- [ ] C24 Visor: los textos editados se pierden si se cambia de foto antes de 700 ms.
P1
- [ ] C5 Mostrar a qué obra va la foto en la cámara (chip pequeño) desde «Tomar foto» de Inicio.
- [ ] C6 Brújula/GPS recomponen toda la cámara 16 veces por segundo.
- [ ] C7 Disparos seguidos sin esperar a que se escriba el JPEG.
- [ ] C8 Re-estampado sin conexión en segundo plano sin bloquear las fotos nuevas.
- [ ] C11 Mejor elección de posición GPS (ventana de 15 s, descarte de saltos, promedio quieto, detección de ubicación simulada).
- [ ] C12 Posición antigua marcada como tal; precisión baja marcada.
- [ ] C13 GPS solo cuando hace falta (no en toda la galería); aviso de privacidad correcto.
- [ ] C17 db.json: escrituras agrupadas, carga fuera del hilo principal.
- [ ] C19 Columnas de la galería según el ancho; C20 selección con Eliminar, Seleccionar todo / por mes, arrastrar; C21 miniaturas sin consultas a disco en la composición.
- [ ] C25 Visor con panel lateral en horizontal/tablet; C26 Eliminar con Deshacer.
- [ ] C29 El teclado no tapa campos ni botones (imePadding); C30 lote compacto en horizontal y ancho máximo.
- [ ] C33 Exportar cancelable y en segundo plano con notificación.
- [ ] C35 Mapa: teselas en paralelo con tope de tiempo; sin red no bloquea la cola.
- [ ] C37 Permisos de cámara y ubicación pedidos en orden (no a la vez).
- [ ] C38 Evitar obras duplicadas si la carga pasa a segundo plano.
P2
- [ ] C9 Tocar el punto GPS muestra detalles; C10 color naranja del disparador explicado o quitado.
- [ ] C14 Proveedor de red a menor frecuencia; C18 limpieza de exportaciones viejas.
- [ ] C22 Miniaturas nítidas en pantallas grandes, clave por id; C23 contador de selección duplicado.
- [ ] C27 Minimapa sin conexión con hueco fijo; C28 «Ver sin sello» respeta el recorte.
- [ ] C31 Texto «Problema marcado en la cámara»; C32 Siguiente con pulsación larga = guardar con lo recordado.
- [ ] C34 ZIP con JPEG sin recomprimir (STORED); C36 precarga de teselas de la obra.
- [ ] C39 Portada de la carpeta con la miniatura cacheada.
- [ ] C40 Código muerto y textos: «Obra» en vez de «Proyecto», «Exportar…», plurales reales, KDoc desactualizado.
