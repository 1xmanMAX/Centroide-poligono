# PROGRESO — ESCÁNER PRO MAX

Registro vivo del estado del proyecto para poder retomar tras cualquier fallo o reinicio.
Actualízalo en cada paso importante (y haz commit + push).

## Estado actual (2026-10-10)
- Rama de trabajo: `ccr-4d2f0b52-3ktfkq` (se sube siempre a `origin`).
- Último APK: **v12 LISTA (2026-10-12)** — halo + cuadrícula regular (abbc951, dd115a7, 491da42): borde de tinta limpio en Texto resaltado/B/N (PrintedPage: bilateral + croma antes del realce, realce acotado, cola del trazo a blanco; TextRegions: borde con el color del centro, alfa suavizado/re-afilado, tono sin cambio de matiz); cuadrícula reconstruida como RED REGULAR (RulingGrid.lattice: paso+fase por franja, zonas por fase, modelo suave, renumeración; sin medias rectas inventadas ni duplicados; completa) y restos de la rejilla original borrados a lo largo de la red; vista previa con las decisiones del render (PageProcessor: no cachea el modelo, reducción fija, opciones completas sin SR, try/finally ante cancelación); sombra profunda con escritura nunca se toma por fondo ajeno. APK: scratchpad/EscanerProMax-v12-arm64.apk. Banco hc_v12b (manifest_v2, 9 categorías --limit 25, sin OCR) vs int3_v11_v2: sin regresiones relevantes (B/N FM DIBCO +0.19, MAGIC FM DIBCO -0.4, pérdida MAGIC +0.03 pp, fondo más uniforme). Hojas: /tmp/claude-0/bench/halo_cuadricula_fotos/. Notas: /tmp/claude-0/bench/notes_halo_cuadricula.md.
- APK anterior: **v11 (2026-10-12)** — ronda v3 integrada en `ccr-4d2f0b52-3ktfkq`: a176448 desenfoque + fantasma (Deblur, Deghost, MultiFrameFusion.refineLocal; versión b2381df), 3c297fa sombras por zona (ShadowMap; versión 14981f8), ed52e38 espiral con aros fundidos (HwBinding.splitFused; la espiral de cuaderno4 reaparecía con la nitidez restaurada), 6a34683 sin sombras en páginas diminutas (TDD 200 px: el texto borroso se tomaba por sombra). APK: scratchpad/EscanerProMax-v11-arm64.apk. Verificación sin OCR (int3_v11_v2 = manifest_v2 --limit 25; int3_v11_v3, int3_v11_dref, int3_v11b_fotos) y hojas en /tmp/claude-0/bench/final_sheets_v3/. Notas: /tmp/claude-0/bench/notes_integracion_v3.md. Worktrees de la ronda v3 eliminados.
- **Siguiente ronda**: línea base con manifest_v3 (2275) y mejoras, empezando por los FALSOS DOCUMENTOS (87,5 % de negativos COCO v3 con cuadrilátero). Pendiente menor: bloques grises extra en fotos de medio tono de algunos escaneos (dival_p053, findImageBlocks con el fondo re-iluminado).
  Además: agente buscando más datasets (sombras, desenfoque, pantallas, libros, pizarras, español, negativos) → /tmp/claude-0/bench/manifest_v3.csv; notas en notes_datasets_v3.md. HECHO: manifest_v3.csv = 2275 imágenes (+662: sombras con referencia Jung/OSR/RDD/RealDAE, desenfoque Hradiš/SmartDoc-QA, muaré, DocReal, UDIR, español, pizarras, WildReceipt, BID, negativos COCO/Openverse, tinta de color). Hallazgo: falsos documentos en 87,5 % de negativos COCO v3. Siguiente ronda (tras integrar v3): línea base con manifest_v3 y mejoras (falsos documentos primero).
- Ronda v2 INTEGRADA en `ccr-4d2f0b52-3ktfkq` (detección, hojas dobladas, legibilidad, robustez + 3 correcciones de
  integración: EdgeClean respeta los cantos, renglón fino != raya, cuadrícula tramada en el PDF B/N).
  - Banco completo `integrado_v2` (1613 imágenes, con OCR): informe en `/tmp/claude-0/bench/REPORT_v2.md`,
    hojas en `/tmp/claude-0/bench/final_sheets_v2/`.
  - APK release compilado (app/build/outputs/apk/release/). Pendiente: enviarlo al usuario con el informe (v10).
  - Worktrees de los agentes eliminados.

## Peticiones del usuario pendientes
0. (HECHO en v12) Halo/aura alrededor de las letras y cuadrícula como red regular (separación constante, sin rayas inventadas a media distancia, sin restos oscuros de la original, líneas completas).
0b. (2026-10-12, PARCIAL en v12) Sombras que a veces NO se procesan aparte: mancha azul en la zona de sombra o, peor, zona de sombra BORRADA (hueco blanco con borde negro que se come el texto); franjas de madera/manchas naranjas en bordes. Capturas: fotos-usuario/v11_captura_sombra_vista1..3.jpg. (Añadido al agente de halo/cuadrícula.) v12: guarda en PrintedPage.outsideMask (mancha profunda casi neutra con escritura = hoja en sombra, nunca fondo ajeno). El hueco blanco NO se reprodujo con colores_sombra1–3 ni variantes recortadas (tiers bajo/medio): falta la foto original de esa página. Franjas de madera en bordes SIN resolver (la madera clara queda casi blanca tras normalizar; la sombra de la mano es más oscura que el teclado, así que ni color ni luminancia bastan): pendiente.
0c. (2026-10-12, en curso) Vista previa ≠ vista al abrir ≠ exportado; al abrir una hoja se reprocesa (5–10 s). Debe mostrarse directamente la imagen procesada final (la misma que se exporta) y reprocesar solo al editar. Agente aparte (UI/datos). Notas: /tmp/claude-0/bench/notes_vista_export.md. HECHO en rama local worktree-agent-a8f900963740d6253 (commit b2abce8, sin integrar): tocar hoja abre el visor con el procesado guardado; miniatura/visor/PDF del mismo archivo; editor muestra el procesado y calcula el render final real en segundo plano; exportación sin recorte. Cambios de PageProcessor pedidos al agente de algoritmos: HECHOS en v12 (dd115a7). INTEGRADO en v12 (cherry-pick sobre be08e6a; assembleRelease+tests OK).
1. (HECHO en v2) Pintar de blanco las manchas de los bordes que no son texto.
2. (HECHO en v2) Conservar la cuadrícula/renglones del cuaderno, con interruptor "Conservar cuadrícula / renglones" (por defecto activado).
3. Enviar el APK nuevo + informe del banco al terminar la ronda (v11 lista para enviar).

## Banco de pruebas (fuera del repo, sobrevive a reinicios)
- `/tmp/claude-0/bench/` — README.md, REPORT.md, manifest.csv (333), manifest_v2.csv (1613).
- Comando: `run_bench.sh <repo> <out> --manifest manifest_v2.csv --shards 2 --chunk 120 --metric-procs 3 [--no-ocr] [--baseline base_v3] [--only ...]`.
- Referencia del HEAD e92c03d: `base_v3/`. Notas por área: `notes_<área>.md`.
- Fotos reales del usuario: scratchpad `fotos-usuario/` (cuaderno1–4, tabla1, captura_trazos_tenues).

## Historial de versiones entregadas
- v1–v2: app base, fluidez gama baja, algoritmos, PDF con texto.
- v3: arreglo del cierre al capturar, detección con fotos reales, 3 filtros.
- v4: recuadros de escritura + fondo blanco, resolución completa.
- v5: cámara (extensiones, enfoque, zoom, resolución visible, cámara del teléfono), impresos/tablas.
- v6: enderezado por malla de líneas (tablas, cuadrícula).
- v7: trazos manuscritos uniformes, sin pérdida en bordes.
- v8: banco de 333 imágenes y 4 mejoras (detección 44%→22,6% de fallo, DIBCO FM 43→73,6).
- v9: enderezado con renglones y márgenes del texto.
- v10 (2026-10-10, commit df776c4): ronda v2 con banco de 1613 imágenes — detección (fallo 45,6→40,8 %), hojas dobladas por trozos, legibilidad/tipo de página, bordes a blanco, cuadrícula conservada con interruptor, tinta de color en B/N, 0 errores de tubería.
- v12 (2026-10-12, commit 491da42): halo eliminado (borde de tinta limpio en Texto resaltado y B/N), cuadrícula reconstruida como red regular sin rayas inventadas ni restos oscuros, vista previa = render.
- v11 (2026-10-12, commit 6a34683): ronda v3 — sombras de mano/móvil tratadas por zona (RDD MAGIC FM 76,7→79,4; sombra_ref 78,0→79,1), zonas alejadas borrosas y fantasma por movimiento restaurados (pérdida de trazo MAGIC 2,41→2,32 %), fusión de ráfaga sin fantasmas, espiral robusta a aros fundidos.


## v12 (2026-10-12)
Halo + red regular de cuadrícula + vista previa = render (agente algoritmos, abbc951..be08e6a) + vista = exportado sin reprocesar (cherry-pick de b2abce8). APK scratchpad/EscanerProMax-v12-arm64.apk. Pendiente: franjas de madera/manchas de color en bordes (3 reglas probadas y revertidas), hueco blanco en sombra no reproducido (falta foto original), mancha azul no reproducida; probar v12 en emulador.

## Petición nueva (2026-10-13): modelo de lenguaje pequeño en el dispositivo
Usuario pide un LLM open source muy pequeño y moderno para mejorar OCR, reescribir PDF, etc. Investigado y propuesto: Qwen3.5-0.8B (Apache 2.0, feb 2026, multimodal, OCRBench 79,1, 201 idiomas) vía llama.cpp GGUF Q4 como descarga opcional. Alternativas: LFM2.5-350M (solo texto, gama muy baja, licencia LFM con límites comerciales), Gemma 4 E2B (más capaz pero ~2,3B efectivos). PENDIENTE: confirmación del usuario antes de implementar.
- Seguimiento: variantes de la comunidad investigadas. Candidatos: unsloth/Qwen3.5-0.8B-GGUF Q4_K_M (533 MB + mmproj F16 205 MB) para tareas generales; PaddleOCR-VL-1.5 GGUF (0.9B, Apache 2.0, OmniDocBench v1.5 94,5 vs 61,0 de Qwen3.5-0.8B; en llama.cpp) si la prioridad es OCR. Descartados: loay OCR 0.8B (CC-BY-NC, solo inglés), Granite-Docling 258M (falla con imágenes degradadas), GLM-OCR (MIT pero sin GGUF confirmado). Pendiente: elección del usuario y medir velocidad en móvil.

## EN CURSO (2026-10-13): IA en el dispositivo como motor PRINCIPAL (petición del usuario)
Usuario pide: usar PaddleOCR-VL-1.5 y Qwen3.5-0.8B como motores principales (no secundarios) para: reconocimiento de texto, tablas, gráficos/fórmulas; encuadre y desdoblado guiado (rejilla etiquetada sobre la imagen → el modelo da puntos de esquinas/pliegues); reconstrucción de PDF idéntico (misma disposición, texto real); mejora del documento. El usuario elige en ajustes qué modelo descargar (uno, otro o ambos, ahora o luego) con explicación de para qué sirve cada uno. Acepta alucinaciones ocasionales (el OCR actual falla mucho).
Plan por fases (agentes):
- F1 (agente "motor"): llama.cpp (submódulo, NDK 27.3 + CMake 3.31.6 instalados en /opt/android-sdk) por JNI con mtmd (visión), gestor de descargas de modelos (reanudable, verificación), pantalla "Modelos IA". Notas: /tmp/claude-0/bench/notes_ia_motor.md
- F2 (agente "banco IA", en paralelo): compilar llama.cpp en escritorio, bajar modelos a /tmp/claude-0/bench/models, diseñar prompts y formatos (Spotting, OCR, tablas, gráficos, puntos de encuadre con rejilla, maquetación con bbox), medir CER vs Tesseract en SROIE/FUNSD/CORD y fotos del usuario, elegir cuantización y URLs. Notas: /tmp/claude-0/bench/notes_ia_banco.md
- F3: integrar en la tubería (OCR principal, tablas, encuadre/desdoblado guiado, PDF reconstruido, mejora consciente de la maquetación). F4: revisión + APK v13.

- F1 HECHA e integrada (f5df375): llama.cpp b11580 (submódulo third_party/llama.cpp, 4413a19), JNI + LlmEngine/ModelManager/ModelCatalog/descargas WorkManager, pantalla Ajustes → Modelos IA con selector de motor (por defecto BASIC) y "Probar modelo". assembleRelease + 224 tests OK. APK arm64 +6,9 MB. NO probado en móvil/emulador. Pendiente: catálogo con modelos ya cuantizados (Paddle Q8_0/Q4 + mmproj Q8_0) según el banco; maxImageSide/maxImageTokens. Notas: /tmp/claude-0/bench/notes_ia_motor.md. Disco justo: compilar nativo 3 ABIs ~30 min.
- F2 HECHA (banco, notas /tmp/claude-0/bench/notes_ia_banco.md, spec desde línea 142 y ia_eval/spec_fase3.md; parsers de referencia tools/ia_parse.py + 28 tests). Resultados: Paddle Q8_0 = mejor OCR (CER total 28,8 vs Tesseract 53,8; manuscrito inglés 72 % palabras vs 13 %); Q4 no compensa. Qwen: clasificación 70 % (recibos/pizarra/pantalla/libro/formulario muy bien), esquinas/pliegues/maquetación MALOS → solo rescate de encuadre (bbox del documento como ROI cuando el clásico falla: error 33 %→4,5–10 %). Maquetación: agrupar líneas de Spotting de Paddle. Tiempos estimados móvil: Paddle 1 MP ~1,5 min gama media, 3–4 min gama baja. Archivos: JamePeng2023/PaddleOCR-VL-1.5-GGUF (Q8_0 LLM, F16 mmproj, Apache-2.0); mmproj Q8_0 propio (597 MB) no publicable desde aquí.
- F3 EN CURSO: 3A pipeline IA (OCR principal Paddle, Spotting→capa de texto, tablas/gráficos/fórmulas sobre recortes, clasificación y rescate de encuadre con Qwen, detección de bucles) y 3B reconstrucción PDF (misma disposición) en paralelo. Notas: notes_ia_fase3a.md / notes_ia_fase3b.md.
- F3B (agente, rama worktree-agent-afc870c02530c6790, sin integrar): PDF reconstruido desde DocLayout (pdf/ReconstructionLayout, ReconstructionRenderer, PdfReconstructor, DocLayoutFiles), modo de exportación "PDF reconstruido", "Ver reconstruido" en el visor, fuentes OFL en assets/fonts (+~44 KB APK), 20 tests JVM. Notas: /tmp/claude-0/bench/notes_ia_fase3b.md; comparativas: /tmp/claude-0/bench/reconstruccion_fotos/.
- F3B HECHA e integrada (dfc7dbf + merge): PDF reconstruido (pdf/ReconstructionLayout, ReconstructionRenderer, PdfReconstructor, DocLayoutFiles lee <procesado>.layout.json), modo de exportación RECONSTRUIDO, "Ver reconstruido" en el visor, fuentes OFL (+44 KB). Comparativas: /tmp/claude-0/bench/reconstruccion_fotos/. Pendiente: tablas sin cajas de celda (3A debe meter líneas de Spotting en bloques TABLE); rayas/recuadros de formularios se pierden.
- F3A HECHA e integrada (b74ef89): ai/AiRecognizer (Paddle Spotting→OcrResult+DocLayout, tablas con/sin reglado + bandas, gráficos por ejes, figuras, fórmulas; Qwen: clasificación→filtro AUTO con aiHint, rescate de encuadre bbox→ROI), cola en segundo plano (AiRecognitionQueue/Worker, filesDir/ai/queue.json, notificación cancelable), parsers + LoopGuard, catálogo Paddle = JamePeng2023 Q8_0 + mmproj F16. 294 tests OK. Notas: notes_ia_fase3a.md. v13 COMPILADA (assembleRelease + tests OK; APK arm64 27,2 MB en scratchpad/EscanerProMax-v13-arm64.apk) y enviada. Nada probado en dispositivo real.
- Siguiente: esperar prueba del usuario en móvil real (tiempos con «Probar modelo», RAM, cola/notificación). Emulador no arranca por falta de disco (1,8 GB libres).

## EN CURSO (2026-10-14): la reconstrucción del documento con IA "no funciona ni de cerca bien" (usuario, probando v13)
Pide: buscar mejores modelos/software (DeepSeek-OCR y posteriores), construir el documento POR PARTES (secciones: texto, gráfico, tabla…) dando herramientas a la IA, evaluar modelos por API y probar Qwen 2B.
- Investigado: líderes OmniDocBench v1.6 ≈ PaddleOCR-VL-1.6 (96,3), MinerU2.5-Pro, GLM-OCR, TeleOCR, OvisOCR2 (DeepSeek-OCR ~90). Clave que faltaba: detector de maquetación real (PP-DocLayoutV3, RT-DETR, con orden de lectura, ONNX disponible) → cada región a su herramienta (pipeline oficial de PaddleOCR-VL). API: Mistral OCR ~$4/1000 págs; Gemini Flash-Lite y Claude Haiku 5.5 ($0,10/$0,50 por MTok) ≈ $0,001/página; Claude Opus 5.5 ≈ $0,03–0,04/página.
- Disco: borradas imágenes del emulador (system-images android-29 + AVD; reinstalar con sdkmanager "system-images;android-29;default;x86_64" si hace falta) y BF16/Q4 de Paddle → 7,9 GB libres.
- Agente banco "reconstrucción v2" (notas /tmp/claude-0/bench/notes_ia_recon2.md).
- Usuario pregunta por DeepSeek por API: V4 Flash Vision Exp (visión experimental, 08-2026, ~$0,22/$0,65 por MTok según agregadores, sin verificar) → NO es más barato que Claude Haiku 5.5 ($0,10/$0,50); servidores en China; DeepSeek-OCR solo pesos abiertos (sin API oficial). Añadido a la evaluación del agente recon2.
- PRECIOS API VERIFICADOS (páginas oficiales, 2026-10-15), por MTok entrada/salida: Claude Haiku 5.5 $0,10/$0,50 · Sonnet 5.5 $2/$10 · Opus 5.5 $4/$20 (batch −50 %); Gemini 2.5 Flash-Lite $0,10/$0,40 · 3.1 Flash-Lite $0,25/$1,50 · 3.5 Flash-Lite $0,30/$2,50 · 3.6/3.8 Flash $0,75/$3,75 (×2 desde 1-1-2027); DeepSeek deepseek-flash (V4.1, único con visión) $0,15/$0,60 fuera de punta, $0,30/$1,20 en punta; Mistral OCR 4.1 $4/1000 págs ($2 batch). Estimación por página (≈2,3k tokens imagen Claude / ≈1k Gemini, ≈1,5k salida): Gemini 2.5 Flash-Lite ≈$0,0007 · Haiku 5.5 ≈$0,0010 · DeepSeek flash ≈$0,0012–0,0023 · Gemini 3.1 FL ≈$0,0026 · Mistral OCR $0,004 · Sonnet 5.5 ≈$0,02 · Opus 5.5 ≈$0,04.
- 2026-10-15: usuario elige MODO NUBE con DeepSeek (deepseek-flash, visión: chat/completions OpenAI-compatible, image_url data:base64, ≤1024 tokens/imagen) y Claude Haiku 5.5 (SDK oficial com.anthropic Java). Agente "nube" en worktree. Notas: /tmp/claude-0/bench/notes_ia_nube.md.
- 2026-10-15 PRUEBA HAIKU con subagentes (recon2/haiku/RESULTADOS.md): texto impreso, manuscrito y tablas mucho mejores que Paddle local; posiciones aproximadas (bloques 0,40 vs 0,72 con PP-DocLayoutV3) → modo nube HÍBRIDO: maquetación/posiciones locales + texto/celdas de la nube.
- MODO NUBE HECHO e integrado (merge ia-nube, ac579c9): ai/cloud/ (DeepSeekProvider HTTP OkHttp; ClaudeHaikuProvider con SDK oficial com.anthropic:anthropic-java-client-okhttp 2.72.0, structured outputs, effort low + thinking disabled), CloudAlign híbrido (texto nube → líneas ML Kit; punto de extensión LocalRegion para PP-DocLayoutV3), clave cifrada Keystore excluida de backups, "Probar clave", consentimiento, solo Wi-Fi, contador de coste (CloudPricing.kt), cola espera red. DocLayout + BlockStyle opcional (la reconstrucción aún no lo usa). 329 tests OK, +1,18 MB APK. Sin probar con claves reales ni en móvil. Notas: notes_ia_nube.md.
- PENDIENTE: informe del agente recon2 (maquetación local por partes PP-DocLayoutV3 + renderer v2 + columna Haiku + prototipo híbrido) → implementar en la app, conectar LocalRegion, BlockStyle en el renderer → v14.
- RECON2 HECHO (banco; notes_ia_recon2.md; comparativas4/ 5 columnas): maquetación por partes PP-DocLayoutV3 (ONNX 134 MB / int8 37 MB; NO carga en OpenCV 4.10 → onnxruntime-android u OpenCV 5) recall 0,72 vs 0,34; orientación PP-LCNet doc_ori (6,8 MB, OpenCV DNN OK, 94/96); GLM-OCR Q8 (MIT) mejor OCR local (CER 25,2 vs 31,7 Paddle; 0 bucles; sin posiciones); Paddle 1.6 y Qwen 2B descartados; híbrido local+Haiku (tools/recon2_fuse.py) = mejor resultado visual. Spec en el informe (renderer_v2.patch, campos DocLayout rotation/rules/fills/role/align/sizePx/bold/color/ruled).
- EN CURSO: agente "recon2 en la app" (worktree). Notas: notes_ia_recon2_app.md.
- RECON2 EN LA APP integrado (merge recon2-app, 4485c21): ai/parts/ (PartsPipeline, PageInk, PpLayout+ORT 1.31, DocOrientation, HybridFuse, TextSim, LayoutEngine), renderer v2, DocLayout ampliado, orientación en la cola IA, tabla1 → tabla real 29x47, híbrido nube con LocalRegion. Catálogo: "Maquetación de páginas" (PP-DocLayoutV3 fp32 130,5 MB + doc_ori 6,8 MB, descarga opcional). APK arm64 +13 MB (ORT). 351 tests. Comparativas /tmp/claude-0/bench/recon2_app/comparativas/. GLM-OCR pendiente. Nada probado en móvil.
- v14 COMPILADA (assembleRelease + tests OK; APK arm64 41,4 MB: scratchpad/EscanerProMax-v14-arm64.apk) y enviada. Pendiente: prueba del usuario en móvil (modo nube con clave, maquetación descargada), híbrido en tabla ancha (texto mal colocado), GLM-OCR opcional.
- ORT fuera del APK (merge ort-descarga): libonnxruntime.so se descarga por rango desde el AAR de Maven Central junto con la Maquetación (System.load antes de OrtEnvironment). APK arm64 v14 = 27,2 MiB, enviado. 364 tests. Sin probar en móvil.

## 2026-10-21: REDISEÑO estilo Apple (petición: menos elementos, misma funcionalidad, solo apariencia)
Maqueta en lienzo de diseño: https://claude.ai/artifact/1axPwJgQ3TRA16puB75DTG (7 pantallas: Inicio, menú •••, Cámara, Documento, Editar, Exportar, Ajustes). Fuentes en scratchpad/design/project/. Decisiones: fondo #F2F2F7 + tarjetas blancas agrupadas, un acento índigo #4F46E5, títulos grandes, barras flotantes translúcidas; Inicio = búsqueda + recientes + cápsula flotante (Galería | Escanear) y menú ••• (Seleccionar, Ver como lista, Ordenar, Importar fotos, Comprimir PDF, Ajustes); 6 modos → selector en la cámara (estilo iPhone); cámara: Auto/Manual, flash y ••• (poca luz, cámara del teléfono, resolución); Documento: barra flotante Añadir/Texto/Filtro + Exportar; Editor oscuro estilo Fotos con 4 herramientas abajo; Exportar como hoja con segmento PDF/Imágenes/Texto/Word, filas agrupadas y "Más opciones"; Ajustes estilo iOS con iconos de color. APROBADO "Implementar todo" (2026-10-21). Fase 1 HECHA en rama local `rediseno-fase1` (worktree agent-a35824e317b598e67, sin integrar): tokens Apple (MaterialTheme.ui) + brand compatible sin degradados, Inter subconjunto (134 KB), componentes iOS (LargeTitleHeader, FloatingBar, PrimaryCapsuleButton, IconCircleButton, MoreMenu, InsetGroup+filas, SegmentedControl, SearchField, SheetHeader/IosSheet/OptionsSheet, AppIcons), Inicio y Ajustes nuevos; capturas Robolectric (15 PNG) en /tmp/claude-0/bench/rediseno/ con -Pscreenshots (excluidas de testDebugUnitTest); compileDebugKotlin + testDebugUnitTest OK (365). API y pendientes: /tmp/claude-0/bench/notes_rediseno.md. Fase 2: Cámara, Documento, Editor, Exportar, OCR, Comprimir, pantallas IA. Fase 2 HECHA en rama local `rediseno-fase2` (worktree agent-a6f13ddf79233685b, sin integrar ni push): cámara estilo iPhone (selector de modo de texto, Auto/Manual, flash, •••), Documento (cuadrícula + barra flotante + hojas), editor oscuro estilo Fotos, Exportar como hoja, OCR, Comprimir, Modelos IA y Nube; diálogos iOS (IosAlert/ProgressHud); fuera AppTopBar/Buttons/Surfaces/EmptyState/ModeChip/SectionHeader/LoadingOverlay y MaterialTheme.brand; 22 capturas f2_*.png; compileDebugKotlin + testDebugUnitTest OK (365). Notas: notes_rediseno.md (fase 2).
- 2026-10-21: REDISEÑO fase 2 integrada (0f40b4e: Cámara, Documento, Editor, Exportar, OCR, Comprimir, Modelos IA, Nube; componentes viejos eliminados). v15 COMPILADA (assembleRelease + tests OK) → scratchpad/EscanerProMax-v15-arm64.apk, enviada. Riesgos a probar en móvil: centrado del selector de modos de la cámara, reordenar páginas, barra de estado en cámara/editor.
- 2026-10-22 petición: quitar botón "Texto" del Documento → texto seleccionable en el visor con pulsación larga (Texto en vivo); pulsación larga en páginas → modo selección para exportar solo esas. Agente en worktree; notas notes_texto_seleccion.md. Observado en la captura del usuario: páginas 2–4 mal recortadas (madera/teclado, hoja girada) → revisar detección en hojas giradas 90° sobre fondo de madera.
- 2026-10-22: usuario envía 15 fotos originales de exámenes (scratchpad/fotos-usuario/v15_examenes/) → agente "recorte exámenes" en worktree (oclusión por teclado/cartel, madera, hojas apiladas, fondos rojo/oscuro, orientación 90° en tubería normal solo si fiable). Notas notes_recorte_examenes.md.
- Texto en vivo + selección de páginas INTEGRADO (d90f1d2): ocr/LiveText.kt, ui/review/LiveTextLayer.kt, PageSelection.kt, export/ExportSelection.kt, ruta export/{docId}?pages=…; botón Texto quitado (Texto reconocido en ••• de página y "T" del visor). 391 tests. Capturas f3_* en /tmp/claude-0/bench/rediseno/. Gestos sin probar en móvil.
- Recorte de exámenes INTEGRADO (b9bf4ea + merge): DetPaper (detección por material de papel), DocumentDetector.paperArbitrate con salvaguardas, TextOrientation (giro por renglones en páginas nuevas). Fotos IoU 0,835→0,947; banco fallo 40,8→38,3 (todas las categorías mejoran; negativos igual). 401 tests. Comparativa /tmp/claude-0/bench/recorte_examenes/resumen.jpg. v16 COMPILADA (assembleRelease + tests OK) → scratchpad/EscanerProMax-v16-arm64.apk, enviada.
- 2026-10-23 usuario (v16): barra inferior del Documento mal repartida tras quitar Texto; quitar pantalla "Texto reconocido" (botón T y menús) porque el texto ya se selecciona; quitar ••• de cada miniatura (funciones repetidas); visor con nº de página duplicado. Agente "limpiar UI" en worktree. Nota: páginas viejas mal recortadas → Editar › Recortar › Auto-detectar para aplicar el detector nuevo.
- Limpieza UI INTEGRADA (4d1c83b): OcrScreen eliminado (se pierde la corrección manual de texto), sin ••• por miniatura, barras repartidas, visor sin nº duplicado, "Volver a leer con IA" en ••• del documento/selección + fila de progreso. 405 tests. Capturas f4_*. v17 COMPILADA y enviada (scratchpad/EscanerProMax-v17-arm64.apk).
- 2026-10-23 petición: integración con otras apps (abrir el escáner desde "Adjuntar"/"Cámara" de otra app y devolver el documento automáticamente): IMAGE_CAPTURE, GET_CONTENT (image/*, pdf), acción propia com.scannerpromax.action.SCAN, Activity dedicada + FileProvider. Agente en worktree; notas notes_integracion_apps.md.
- Integración con otras apps INTEGRADA (5a9dabe): ScanForResultActivity, integration/ (ScanContract, ScanRequest, ScanResult, AttachExporter), ui/attach/AttachFlow, GET_CONTENT image/*|pdf|*/*, IMAGE_CAPTURE, acción com.scannerpromax.action.SCAN (README), Ajustes › Integración. 446 tests. Riesgos: IMAGE_CAPTURE en Android 11+ solo con selector; selectores del sistema (OPEN_DOCUMENT/Photo Picker) no nos listan (haría falta DocumentsProvider). v18 COMPILADA y enviada (scratchpad/EscanerProMax-v18-arm64.apk).
- 2026-10-23: integración DIRECTA con PixPin (repo 1xmanMAX/PIXPIN_PRO_ANDROID clonado en /home/user/pixpin_pro_android, rama local ccr-4d2f0b52-3ktfkq). Agentes: (a) escáner modo directo (SCAN sin revisión, extra REVIEW/CALLER_LABEL, ajuste "Revisar antes de adjuntar" off) en worktree; (b) PixPin: opción "Escanear" en Adjuntar del chat → SCAN → adjunta automático. Notas notes_pixpin_escaner.md.
- Escáner MODO DIRECTO integrado (757788d): SCAN sin revisión por defecto (extra REVIEW, CALLER_LABEL), "Adjuntar (N)" en la cámara, ruta attach/deliver, ajuste "Revisar antes de adjuntar" (off). 452 tests. v19 COMPILADA y enviada. PixPin: botón "Escanear" en el clip del chat (MensajesActivity, guardados/EscanerProMax.kt), PDF directo; empujado a rama ccr-4d2f0b52-3ktfkq de 1xmanMAX/PIXPIN_PRO_ANDROID (4b4c597), sin PR.
- 2026-10-23 petición: escaneos desde el clip de PixPin ETIQUETADOS como escaneados y «Editar» que lleva al escáner, a ese documento. Escáner: SCAN devuelve `com.scannerpromax.extra.DOCUMENT_ID` (el escaneo de SCAN se guarda siempre en la biblioteca); nueva acción `com.scannerpromax.action.EDIT` (+DOCUMENT_ID y extras de formato) → pantalla Documento del escáner (ReviewScreen con callerMode: «‹ Cancelar» / «Guardar en <app>»), devuelve el mismo resultado que SCAN; id inexistente → RESULT_CANCELED + `EXTRA_ERROR=document_not_found` y aviso. PixPin: `Mensaje.escaneado {app, documento}`, chapa «Escaneado» en la burbuja y «Editar en el escáner» (chapa y menú) que reemplaza el archivo del mensaje. Notas: /tmp/claude-0/bench/notes_escaner_editar.md.
- HECHO (b0c2f6a escáner; PixPin 72798b9 en 1xmanMAX/PIXPIN_PRO_ANDROID rama ccr-4d2f0b52-3ktfkq, sin PR): compileDebugKotlin + testDebugUnitTest OK (escáner 463 tests, PixPin 3151). SDK instalado en /opt/android-sdk (platforms 35/36, build-tools 35/36; sin NDK); Maven Central daba 429 → init script ~/.gradle/init.d/mirror.gradle (espejo de Google) y Robolectric con -Drobolectric.dependency.repo.url. Sin APK nuevo ni prueba en móvil.
- v20 COMPILADA (incluye b0c2f6a de otra sesión: DOCUMENT_ID + acción EDIT) → scratchpad/EscanerProMax-v20-arm64.apk, enviada. PixPin rama ccr-4d2f0b52-3ktfkq en 72798b9 (Editar en el escáner).
- 2026-10-25 petición: sustituir el OCR por Indra (github.com/datalab-to/indra; ONNX CPU 7,3M params, ~76 MB, cajas de línea + maquetación; pesos OpenRAIL-M: gratis uso personal/startups <20M$). Agente: evaluación en banco (54 imágenes, fotos usuario) + decisión + port a Kotlin/ORT si compensa. Notas notes_indra.md.
- 2026-10-25: usuario aprueba la combinación propuesta: Indra = lector rápido local por defecto (en curso), modo nube (Haiku/DeepSeek-flash) para máxima calidad, maquetación por partes + reconstrucción. DeepSeek-OCR-2 descartado para móvil (~2,5 GB Q4, CUDA; sin API).
- Indra INTEGRADO (4a9f631): ocr/indra/ (port Kotlin+ORT, paridad CER 1,3 % vs Python), "Lector rápido Indra" (24,7 MB + ORT) = OCR básico por defecto con fallback ML Kit. Banco 54 imgs: CER 29,1 / %pal 76,2 (Paddle 28,8/80,3; Tesseract 53,8/46,5), ~0,3 s/pág PC; manuscrito peor que Paddle/nube. Licencia pesos OpenRAIL-M (uso personal OK; comercial requiere licencia Datalab). 475 tests. v21 COMPILADA y enviada (scratchpad/EscanerProMax-v21-arm64.apk).
- 2026-10-25 petición: Indra ÚNICO OCR (quitar ML Kit, PaddleOCR-VL, Qwen, llama.cpp y nube como motor de reconocimiento; Indra se descarga solo) + RECONSTRUCCIÓN CON IA a Word/PDF con herramientas (ai/docgen: modelo intermedio, DOCX/PDF, tools set_page/add_heading/add_paragraph/add_table/add_image/finish_document/read_page_text…; modo Rápido Haiku/DeepSeek, Alta calidad Sonnet 5.5). Dos agentes en paralelo (worktrees).
- PENDIENTE (aprobado 2026-10-25, lanzar cuando termine el agente "Indra único OCR"): afinar Indra sin nube: (1) preproceso de imagen óptimo para Indra, (2) umbrales: no descartar líneas/campos manuscritos de baja confianza → conservarlos marcados como dudosos, (3) corrección con diccionario español + vocabulario propio del usuario. Evaluar con fotos del usuario (v15_examenes, cuadernos) y banco ia_eval.
- 2026-10-25 petición: buscar en GitHub/HF proyectos abiertos para mejorar encuadre (esquinas), dewarp, orientación, sombras, OCR… y aplicar los buenos. Agente de investigación + medición en /tmp/claude-0/bench/github_alt (notes_github_alt.md); implementación después con su plan.
- 2026-10-25 Indra ÚNICO OCR HECHO en rama local `indra-unico` (worktree agent-aa020bf55c068c7fb, sin push ni integrar): fuera ML Kit (dependencia, meta-data, OcrTiling/OcrPreprocess), llama.cpp completo (submódulo, .gitmodules, app/src/main/cpp, externalNativeBuild/NDK, LlmEngine/LlmNative, proguard), PaddleOCR-VL/Qwen (catálogo, AiRecognizer→solo tipos, ai/parse→solo DOC_CLASSES, IaParse/LoopGuard/PageRegions, clasificación AUTO y rescate de encuadre, AiHook sin rescate), RecognitionEngine y ajustes recognitionEngine/aiQuantizeOnDevice/aiAutoEnhance/aiFrameRescue, NUBE_* como motor (cola sin rama nube; ai/cloud sin tocar; CloudAiScreen mínimo: "Activar" = consentimiento). OcrEngine = Indra (OcrUnavailableException → página PENDIENTE, no fallida); IndraProvisioner descarga Indra+ORT en el primer arranque / cuando falte (solo Wi-Fi si activo) y al terminar requeueMissingOcr + cola. PartsPipeline sin lector: líneas de Indra + regiones PP-DocLayoutV3 (tablas por rejilla geométrica, fórmulas/gráficos como región con texto de Indra). Cola = "Volver a reconocer" + maquetación por partes si está descargada. Ajustes › Reconocimiento nuevo (Indra: estado/reinstalar/eliminar; Maquetación opcional; Wi-Fi). README con tabla de licencias. compileDebugKotlin + testDebugUnitTest OK (417 tests). APK arm64 estimado ~16 MB (v21 28,6: −6,6 llama.cpp −5,7 ML Kit −dex). Notas: /tmp/claude-0/bench/notes_indra_unico.md. Riesgo de conflicto con la rama docgen-ia en CloudAiScreen/SettingsRepository/README.
- Indra ÚNICO OCR INTEGRADO (merge 13c00c5): sin ML Kit, sin llama.cpp/Paddle/Qwen, sin nube como motor; IndraProvisioner descarga Indra+ORT en el primer arranque; cola = "Volver a reconocer" + maquetación por partes con líneas de Indra. 417 tests. APK estimado ~16 MB.
- RECONSTRUCCIÓN CON IA INTEGRADA (ef1a194): ai/docgen (DocModel, DocTools con 11 herramientas strict, DocPrompts, DocGenEngine bucle agéntico, ClaudeDocClient SDK oficial Haiku 5.5/Sonnet 5.5 con fallbacks default, DeepSeekDocClient tools, DocxRenderer, PdfDocRenderer, DocGenCost, DocGenRunner/Jobs WorkManager), UI "Reconstruir con IA" (Exportar, ••• documento/selección), Ajustes modelos. 443 tests. Sin probar con claves reales. v22 COMPILADA y enviada (scratchpad/EscanerProMax-v22-arm64.apk).
- INVESTIGACIÓN GITHUB HECHA (notes_github_alt.md): DocAligner lcnet100 (Apache-2.0, 4,8 MB ONNX) como árbitro del encuadre → banco fallo 38,3 → 16,6 % (roboflow limpio 41,2 → 21,1 %), exámenes sin cambio (0,947). UVDoc dewarp no mejora en conjunto (descartado por defecto). DocCornerNet sin licencia; MakeACopy ideas UX (One-Euro, contorno verde/ámbar). EN CURSO: agente integrando DocAligner (modelo en assets).
- DocAligner INTEGRADO (13b6b44): imaging/NeuralCorners.kt + arbitrate() en DocumentDetector, LiveNeural (vista en vivo One-Euro, contorno verde/ámbar, autocaptura solo si coinciden), modelo en assets (4,4 MB comprimido), ajuste "Encuadre IA". Banco fallo 38,3→16,3 %; exámenes 0,947 sin cambio. 454 tests.
- INDRA AFINADO HECHO en rama local `indra-afinado` (worktree agent-a243e33823416179e, sin push ni integrar; merge de ccr-4d2f0b52-3ktfkq hecho, 468 tests OK): (1) Indra lee la página SOLO con geometría (DocumentRepository.indraSource; Color original y páginas con trazos de borrado leen la procesada) + IndraPrep (fondo normalizado + enfoque suave); cajas reescaladas a la procesada. (2) Líneas dudosas 0,3–0,5 conservadas (IndraDoubt filtra basura) en OcrResult.doubtful (fuera de blocks/text): Texto en vivo con subrayado punteado naranja, capa del PDF buscable; confianza por palabra (media por carácter). (3) Léxico hunspell es_ES (RLA-ES, MPL/LGPL/GPL, 236 KB en assets/lexicon) + "Mi vocabulario" (Ajustes › Reconocimiento › Corrección del texto): IndraCorrector (tildes; ediciones solo con ventaja del LM; vocabulario por distancia acotada; nunca números/códigos) + sesgo de palabras en la búsqueda en haz del LM. Banco 54 (CER/WER/%pal/precisión) Texto resaltado 29,6/43,6/75,3/61,0 → 27,2/40,8/76,6/63,5 (MERIT 88,8→93,0; AK137 21,0→23,2). Notas notes_indra_afinado.md, hojas /tmp/claude-0/bench/indra_afinado/sheets/. Pendiente: nota "14,0" en casillas sigue sin leerse; párrafo curvo de examen01 (enderezado global de Indra funde renglones).
- Indra AFINADO INTEGRADO (e853cd9): IndraPrep (geometría sin filtro + fondo normalizado + enfoque), dudosas OcrResult.doubtful (subrayado naranja en Texto en vivo, capa PDF), hunspell es_ES (RLA-ES, MPL) + IndraCorrector + "Mi vocabulario" con WordBias. Banco TODOS CER 29,6→27,2, %pal 75,3→76,6; MERIT 88,8→93,0. 468 tests. v23 COMPILADA (versión completa, 20,6 MB) y enviada (scratchpad/EscanerProMax-v23-arm64.apk).
- 2026-10-27 petición: filtro "Color natural" = B/N como máscara (suave) → recortar el color original de la tinta sobre papel blanco puro → realce natural de colores; unir trazos para que el texto no se vea fragmentado. Agente en worktree; notas notes_color_natural.md; hojas en /tmp/claude-0/bench/color_natural/.
- Color natural HECHO en rama local `worktree-agent-a97050e6a348b889a` (worktree agent-a97050e6a348b889a, sin push ni integrar): imaging/NaturalColor.kt + FilterType.NATURAL ("Color natural", 4.º filtro visible; UI de miniaturas 80 dp desplazable; ScanRequest "natural"). El B/N es la máscara suave del color normalizado (sombras tratadas): balance de blancos con el papel, cierre/histéresis guiados por la foto (texto continuo), tinta tenue/de color que el B/N pierde (componentes validadas), figuras enteras, color del núcleo del trazo + densidad Beer-Lambert, papel 255 exacto; respeta keepRuling (rejilla redibujada con su tono), EdgeClean y ShadowMap. B/N sin cambios (la continuidad en B/N empeoraba DIBCO: desactivada). Banco cn_final (271): FM NAT 78.2 / MAGIC 78.1 / B/N 75.6; pérdida 1.47/1.71/2.34; espurio 6.6/7.4/4.7; ΔE tinta 19.1/21.5/38.7; error de tono 11.7°/19.8°; ~2x tiempo de B/N. 475 tests. Hojas /tmp/claude-0/bench/color_natural/. Notas notes_color_natural.md.
- Color natural INTEGRADO (b77f37e): imaging/NaturalColor.kt, FilterType.NATURAL (4.º filtro). Banco: FM 78,2 (≈ Texto resaltado 78,1), pérdida 1,47 %, error de tono 11,7° vs 19,8°; ~2× más lento. Continuidad en B/N probada y desactivada (empeora DIBCO). Recomendación: que sustituya a Texto resaltado (pendiente de decisión del usuario). v24 COMPILADA y enviada (scratchpad/EscanerProMax-v24-arm64.apk).
- 2026-10-27 usuario aprueba: Color natural SUSTITUYE a Texto resaltado (3 filtros: B/N, Color natural, Color original) + optimizar velocidad (objetivo ≤1,3× B/N) sin perder detalle + autoevaluación del detalle. Agente en worktree; hojas en /tmp/claude-0/bench/color_natural_f2/.
- 2026-10-27 ampliación (mismo agente Color natural): procesado por zonas en el dispositivo: tinta casi neutra (gris) → negro; tinta de color → realce moderado natural; zonas de imagen/foto (PP-DocLayoutV3 si está, si no detección clásica) → tratamiento de foto aparte; tablas/fondos de color conservados.
- Color natural FASE 2 HECHA en rama local `cn-fase2` (worktree agent-a35634e48a3b993ae, sin push ni integrar): Color natural SUSTITUYE a Texto resaltado (visibles B/N, Color natural, Color original; DEFAULT=NATURAL; MAGIC se migra al cargar con PageFiles.migrateFilter conservando ediciones/OCR/maquetación; ScanRequest enhanced->natural). Optimización (8 bits, media resolución, sumas fusionadas, realce compacto, teselas en paralelo): 1,95x -> 1,54x B/N en un hilo, 1,38x en paralelo (objetivo 1,3x no alcanzado en un hilo). Zonas: rellenos lisos (bandas/celdas) con su color, fondo ajeno (madera/cantos), tinta neutra->negro, tope de croma (croma/ref 1,29->1,21), fotos desde el original. Banco cn2_final vs cn_final: FM 78,2=78,2, pérdida 1,47->1,58, espurio 6,6->7,3, ΔE tinta color 22,9->22,5, ΔE tinta total 19,1->24,2 (por la tinta negra). 479 tests. Hojas /tmp/claude-0/bench/color_natural_f2/. Notas notes_color_natural.md (fase 2).
- Color natural FASE 2 INTEGRADA (ac8b76d): sustituye a Texto resaltado (migración MAGIC→NATURAL), 1,38× B/N con teselas paralelas, rellenos/bandas de tabla con su color, tinta neutra→negro, tinta de color realce acotado (croma 1,21), fotos de maquetación con tratamiento de foto, fondo ajeno/madera quitado. Pendiente: conectar PP-DocLayoutV3 al render (Inputs.images), cantos beige de hojas de debajo, sombra cálida, banda azul margen cuaderno4. v25 COMPILADA y enviada (scratchpad/EscanerProMax-v25-arm64.apk).

## Color natural fase 3 (HECHA en rama local `cn-fase3`, sin push ni integrar)
- (4) tinta neutra mucho más clara que la típica (L* > L*mediana+15..30: reverso, manchas) conserva su gris: DIBCO FM 78,7 -> 79,3, DRD 11,4 -> 10,9.
- (2) luz local de color (localLight): dominante de la luz por celdas en el papel ORIGINAL, k único de página, desplazamiento Lab restado de la tinta: tinta negra en sombra cálida ya no sale marrón (49_1).
- (1) canto de la hoja principal (sheetOutside, conservador: recta larga con escalón de signo constante, fondo de fuera con textura y más oscuro/de otro color, sin letras sobre papel fuera) -> fuera = fondo ajeno; la zona ajena blanda ya no devuelve la tinta encima; fotos nunca sobre el fondo ajeno. colores_sombra1 limpio; tabla1/colores_sombra2 parcial.
- (3) zona de escritura del cuaderno (Inputs.writing): fuera sólo tinta del B/N (cuaderno4: margen azul de color, banda TEMA, rayas inferiores fuera; quedan motas del B/N junto al margen).
- (5) PP-DocLayoutV3 conectado: DocLayout.photoBoxes -> DocumentRepository.renderAndSave (filtro NATURAL, maquetación de estas ediciones o de la actual con la misma geometría) -> PageProcessor.render(layoutImages) -> Options.layoutImages -> TextRegions/PrintedPage -> Inputs.images.
- Banco cn3_final vs cn2_final: FM 78,16 -> 77,98 (todo por realdae_ACCV2016_11: -39,6, artefacto de Otsu al quitar la madera), pérdida 1,58 -> 1,59, espurio 7,31 -> 7,02, tono 11,8 -> 11,7°, croma 1,21 -> 1,20, ΔE color 22,4 -> 22,3; tiempo NAT/BN 1,67 -> 1,84 en el banco (4 procesos), 1,46 -> 1,52 en escritorio. 486 tests. Láminas /tmp/claude-0/bench/color_natural_f3/. Notas notes_color_natural_f3.md.
- Petición: quitar bordes beige (hojas de debajo / funda), balance de blancos local en sombras cálidas (tinta no marrón), banda azul margen cuaderno4, reducir regresiones motas/DIBCO (gris→negro), conectar cajas imagen/figura/gráfico/sello de PP-DocLayoutV3 a `NaturalColor.Inputs.images`.
- Agente en worktree agent-aad41f00daf066d6a (rama cn-fase3) desde ccr-4d2f0b52-3ktfkq.
- 2026-10-27: Recorte manual respetado (PageEdits.manualQuad: DwBorder no amplía el recorte a cantos de hojas de debajo). Color natural FASE 3 integrada (cn-fase3 94554a4: cantos fuera de la hoja, luz cálida local, zona de escritura del cuaderno, gris claro conservado, cajas PP-DocLayoutV3 → Inputs.images; FM 78,16→77,98 por ACCV, DIBCO 79,3). Selector "Fotos: Auto / Recortar / Como el resto" (PageEdits.photoMode; Recortar = fotos enteras como rectángulos, photoRects + completar fragmentos). v26 compilada.
- En curso: agente "alinear margen izquierdo" (inicio de renglones recto y vertical; notas /tmp/claude-0/bench/notes_alinear.md, base ecc3add).
- Visor: botón "Reescanear" (Routes.camera(..., replace=pageId), CameraScreen singleShot + replaceWithNew: la nueva captura ocupa el lugar y se borra la antigua).
- En curso: agente "líneas de tablas" (redibujar líneas de tabla en su sitio; notas /tmp/claude-0/bench/notes_tablas.md, base 5e30d6a). Al terminar ambos agentes: merge, v27.

## 2026-10-27: márgenes del texto rectos (petición: margen izquierdo torcido en la captura del informe)
- HECHO en rama local `worktree-agent-ae6b394012a91203e` (sin push ni integrar): imaging/MarginAlign.kt (columna principal de inicios por barrido de pendiente + ventana, canto derecho sólo si justificado, comprobación de TODAS las columnas; cizalla o trapecio compuesto con el giro en la matriz única de PageProcessor; recorte manual: no amplía el lienzo), GridDewarp (columnas como guías verticales impuestas en la malla; cizalla LOCAL -> malla juzgando la inclinación de las guías respecto de los renglones, guías ×3; tras la malla, cizalla residual compuesta en el mapa del modelo, un solo remuestreo). 499 tests (12 nuevos en MarginAlignTest).
- Banco /tmp/claude-0/bench/alinear (225 reales + 40 sintéticos + captura): reales cambiadas 11, deriva del margen 13,6 -> 0,9 px/1000, ángulo local 0,90 -> 0,23°; sintéticos cizalla 20,3 -> 2,1 px/1000, trapecio 10,5 -> 3,9, local peor columna 2,40 -> 0,12°, rectas sin cambios; enderezado gt_plana (112) MS-SSIM 0,4275 -> 0,4277, LD 15,86 -> 15,83. Láminas /tmp/claude-0/bench/alinear/laminas/. Notas /tmp/claude-0/bench/notes_alinear.md.
- 2026-10-27: Líneas de tabla reconstruidas INTEGRADAS (45491d0: TableLines/TableLinesMath tras el render impreso, con keepRuling; cobertura sintética 78→94 %, 1 falsa/816). Alineación del margen (MarginAlign) INTEGRADA (a55b5a7). 510 tests. v27 COMPILADA: recorte manual, fotos, reescanear, margen, tablas.

## Jev (TypeSafe) — 2026-10-29 (rama del agente lista para integrar)
- Petición: usar Jev (TypeSafe, modelo de decisión: noul/choice/score/box, imágenes en preview, $0,042/M tokens de entrada) para: (1) localizar FOTOS y aplicarles filtro de foto, (2) localizar TABLAS/celdas para reconstruir líneas, (3) verificar OCR dudoso (Indra), (4) otras: encuadre, reconstrucción. Medir si mejora; clave temporal del usuario (NUNCA al repo; fichero /tmp/claude-0/bench/.jev_key).
- API: POST https://api.typesafe.ai/v1/systemone, Bearer, cabecera TypeSafe-Danger-Zone-Images: true, multipart o assets data_base64; imagen 280..1568 px/lado; box = 1 caja por pregunta (fracciones top/bottom/left/right) + noul para presencia.
- Agente en worktree; notas /tmp/claude-0/bench/notes_jev.md.
- Clave Jev recibida y verificada (fichero /tmp/claude-0/bench/.jev_key, fuera del repo). 2.º agente "ideas Jev" (solo prototipos Python en scratchpad/jev_ideas, sin tocar el repo): tipo de documento→filtro, orientación, calidad→reescanear, mejor filtro, encuadre, firmas/sellos, duplicados, carpetas. Notas /tmp/claude-0/bench/notes_jev_ideas.md. Al terminar: informe al usuario y se implementa lo que mejore.
- Ideas Jev EVALUADAS (notas /tmp/claude-0/bench/notes_jev_ideas.md, coste total 0,17 USD): IMPLEMENTAR tipo de documento→modo (26,6 %→93,5 %), carpetas sugeridas (25,5 %→84 %), rescate de detección con box + "¿hay documento?" (IoU med. .43→.89; AUC .998), duplicados híbrido ORB+Jev (AUC .975→1.0); AYUDA calidad→reescanear (reflejo/cortada/dedo), firmas/sellos; NO VALE orientación con Jev (pero decide()+doc_ori≥0,7 sin Jev: 67→91 %), mejor filtro, ¿recorte bueno?. Pendiente: implementar tras integrar el agente Jev principal.
- Agente en worktree (rama local `worktree-agent-aa5e80e31178702c8`, sin push); notas /tmp/claude-0/bench/notes_jev.md.
- HECHO en la rama (pendiente de integrar): ai/jev (JevClient OkHttp con reintentos 429/529/5xx, JevImages ajuste 280..1568 +
  JPEG ligero, JevPhotos con ajuste local, JevTables, JevOcr, JevPage = fotos+tablas en UNA petición, JevEnhancer), clave en
  CloudKeyStore ("JEV"), Ajustes › IA en la nube › "Jev (TypeSafe)" con "Mejorar con Jev" (fotos, tablas, texto dudoso; apagado
  sin clave; coste estimado), caché docDir/jev/<página>_<hash geometría>.json, PageProcessor.render(jev=…) -> layoutImages /
  tableHints, TableLines.Hint (2.ª pasada en la tabla, aceptación permisiva, rejilla completada por zonas quemadas por la luz).
- Medido (protocolo final: fotos+tablas en una petición, 1568 px, ~6 200-6 700 tokens ≈ 0,00027 $/pág, ~230 ms):
  fotos IoU medio 0,48 (clásico) -> 0,74 (Jev ajustado); PP-DocLayoutV3 0,87, PP+Jev 0,88. Tablas con deslumbramiento
  (sintético syn3) cobertura NAT 74,5 -> 89,0 % (continuas 44 -> 71 %; con cajas exactas 89,2; zonas propias sin Jev 83,2),
  sin deslumbramiento 94,3 -> 94,5 %; fotos reales 387 -> 392 líneas, categorías con referencia 0 píxeles cambiados.
  OCR: CER 27,3 -> 27,3 (sin efecto) -> "Texto dudoso" apagado por defecto. Todo apagado sin clave; 527 tests.
- Recomendación: "Mejorar con Jev" opcional (apagado por defecto); con clave, fotos y tablas sí; OCR no. Pendiente: probar
  en el móvil; encuadre con Jev no probado. Láminas /tmp/claude-0/bench/jev/laminas/.
- 2026-10-29: Jev INTEGRADO (merge b55a5d9): fotos (IoU 0,48→0,74 sin PP; F1 0,47→0,88), tablas deslumbradas (cobertura 74,5→89 %), OCR dudoso sin mejora (apagado). Orientación doc_ori (3b62269). Agente "ideas Jev" implementando: tipo→modo, carpetas, rescate encuadre/¿hay documento?, duplicados híbrido, calidad→reescanear, firmas/sellos (notas /tmp/claude-0/bench/notes_jev_impl.md). Luego UNA sola versión (v28) con todo.

## Jev: ideas buenas integradas (2026-10-29, worktree agent-a977e8d7f50a68a52, sin push)
Todo tras «Mejorar con Jev» (subopciones nuevas «Al escanear» y «Firmas y sellos»); sin clave/red/fallo = como antes.
- Captura/importación (DocumentRepository.addPageFromFile): UNA petición por foto (ai/jev/JevCapture, 1024 px, 9 preguntas, ~2 860 tokens):
  tipo (type_a/type_b) -> modo/filtro (AUTO+aiHint recibo/pizarra/pantalla/DNI, ORIGINAL foto) solo con filtro por defecto; carpeta sugerida
  (Document.suggestedCategory -> «¿Mover a Facturas?», Document.category, menú «Carpeta…», cápsulas en Inicio); rescate del encuadre
  (sin documento -> página completa; detector débil o en desacuerdo -> re-detectar en la caja +8 %, si no caja de Jev +1 %); avisos de
  calidad Page.issues (reflejo/dedo/cortada/sombra, umbrales altos) con marca en la miniatura y «Reescanear» en el visor.
- Duplicados (imaging/DuplicatePages ORB+RANSAC, sin red; zona gris 12–39 inliers -> JevDuplicates): Page.dupOf, aviso en la revisión.
- Firmas y sellos: preguntas en la petición de página; zona de tinta suave en Color natural (NaturalColor.Inputs.soft).
- QualityAnalyzer: desenfoque 60 -> 150.
- Banco: JevIdeasEvalTest (-PjevIdeas), notas /tmp/claude-0/bench/notes_jev_impl.md. 547 tests OK.
- 2026-10-29: ideas Jev INTEGRADAS (c5d950f): tipo→modo/filtro, carpetas (categoría + chips en Inicio), rescate de encuadre y "¿hay documento?", duplicados ORB+Jev, calidad→Reescanear, firmas/sellos. Umbral de desenfoque en vivo devuelto a 60 (150 sólo medido en fotos). 547 tests. v28 COMPILADA (una sola versión con todo).
- 2026-10-29: 13 fotos REALES del informe Juliaca en /tmp/claude-0/bench/datasets_usuario/juliaca2 (NO al repo). Agente "juliaca2": cadena completa (detección, orientación, geometría, filtros, tablas, fotos, Jev, duplicados j09/j12), lista de defectos, correcciones generales, láminas /tmp/claude-0/bench/juliaca2_laminas, notas notes_juliaca2.md. Luego una sola versión (v29).

## 2026-10-29: 13 fotos reales del informe (juliaca2) por la cadena completa — rama local del agente (sin push)
- Fotos del usuario en /tmp/claude-0/bench/datasets_usuario/juliaca2 (PERSONALES, nunca al repo). Arnés scratchpad/jl
  (JlRunner: DocAligner+DetPaper, Jev captura, doc_ori, geometría, Jev página, NATURAL/B/N, duplicados). Notas
  /tmp/claude-0/bench/notes_juliaca2.md. Láminas /tmp/claude-0/bench/juliaca2_laminas/.
- Corregido (general): orientación por renglones a varias escalas cuando los vecinos no deciden (paneles de fotos girados);
  fotos de tonos apagados por TEXTURA (PrintedPage.textureBlocks; antes troceadas/binarizadas); bandas rellenas con texto
  claro (cabeceras azules de tabla) como bloque entero (bandBlocks); rayas de tabla largas, finas y claras redibujadas
  (TableLinesMath "long"); DocAligner ya no corta una hoja que el contorno clásico encierra limpia; duplicados exigen
  parecido del CONTENIDO por celdas (las páginas de una misma plantilla ya no se avisan como duplicadas).
- Arnés del banco: harness/compile.sh y env.sh compilan ai/jev (imaging depende de él desde la integración Jev).
- FINAL (rama del agente, sin push): bancos sin regresiones relevantes — detección fallo 16,3 -> 16,2 %; orientación ok 511 ->
  527/1200 (0 incoherencias nuevas); tablas sintéticas NAT 94,3 -> 97,4 %, B/N 93,6 -> 97,2 %; DIBCO FM 79,33 =, DRD 10,87 -> 10,86;
  Color natural (11 cat.) B/N FM +0,04, MAGIC FM -0,03 (iluminación -0,12), B/N espurio +0,25 pp (fotos y bandas en gris);
  duplicados: 0 falsos (antes 11 en juliaca), seguros del banco 22 -> 13/30 (resto a la zona gris de Jev). 556 tests OK.
- Pendiente: celdas gris claro de tablas (ΔE < 7, no son relleno), fila de sección gris clara; pie de foto dentro del marco con
  fondo claro entra en la caja de la foto (texto algo gris); "sólo B/N" deja las fotos en gris (decisión de diseño).
- 2026-10-29: mejoras con fotos reales INTEGRADAS (4f5f6f4): orientación por tiras (stripAxis), fotos por textura, bandas rellenas (cabeceras), rayas finas largas, detección (red no sustituye contorno limpio), duplicados con parecido de contenido. 556 tests. Pendiente: celdas gris muy claro (ΔE<7), pie de foto dentro del marco algo gris. v29 COMPILADA.
- 2026-10-29: QUEJA v29: caja de foto demasiado grande en pág. 25 (pie, firma y blanco con tratamiento de foto, fondo gris). Agente "fotos_exactas": paso único PhotoBoxRefine (recuadro exacto por bordes/textura, partir, descartar; Jev solo pista), fuera de cajas idéntico al render normal. Notas notes_fotos_exactas.md, láminas /tmp/claude-0/bench/fotos_exactas.
- 2026-10-29: QUEJA v29: margen izquierdo curvado (antes se alineaba). Agente "margen_curvo" en paralelo: buscar regresión v27→v29 (detección/Jev/stripAxis) y corregir curvatura (guía vertical curva en GridDewarp). Notas notes_margen_curvo.md, láminas /tmp/claude-0/bench/margen_curvo.
- Margen curvo INTEGRADO (e6caef1): no era regresión de v29; MarginCurve (guías de texto ajustadas con polinomio ≤3, desplazamiento horizontal en la malla, un solo remuestreo). warpdoc 6,41→3,56 px/1000, dir300 4,23→3,40; rectas sin cambios. Pendiente menor: doccorner_smartdoc_000880 sale de lado desde stripAxis.

## 2026-10-29: fotos con su recuadro EXACTO + capa de fotos (queja v29 pág. 25 y firma en recuadro gris) — rama del agente (sin push)
- Causa raíz (13 fotos juliaca2, cajas dibujadas): ninguna fuente sola; las cajas de foto se usaban tal cual. Jev (JevPhotos pide
  "pictures" incluidos logos y sellos): caja de la cabecera a media página (j02 0,21-0,42 x 0,03-0,83, como la pág. 25), firmas y
  cabeceras como foto; PP-DocLayoutV3: la FIRMA como image/footer_image y los logos; textureBlocks: el pie de foto dentro de la caja;
  findImageBlocks: trozos que desbordan la foto; firmas/sellos de Jev (zona suave): toda la zona como trazo -> recuadro gris.
- imaging/PhotoBoxRefine (paso único): evidencia propia (grano/tono medio/color, zonas densas); cada caja candidata (bloques,
  textura, PP, Jev) sólo SELECCIONA zonas densas; perfiles por filas/columnas con puentes en franjas pálidas y sin rayas del marco
  ni pie de foto; división de cajas con varias fotos; borde exacto a resolución completa (escalón de gris + textura, fuera = papel);
  clasificación "¿fotografía de cámara?" (papel, grano, top2 colores planos -> logos/cabeceras/firmas/sellos fuera); Jev: pregunta
  de cámara por caja ordinal y por recorte EN LA MISMA petición (JevPage cam_i/camc_k), veto < 0,3, confirma dudosas >= 0,75; nunca amplía.
- imaging/PhotoLayer: DOS CAPAS. Base = render normal sin fotos (+ bordes + líneas de tabla); fotos = recorte del original
  rectificado con filtro natural (balance con el papel, hombro en luces, curva suave, saturación + vibrance, enfoque; B/N en gris),
  pegado con 1 px de fundido hacia dentro. Fuera de los recuadros: idéntico píxel a píxel (test).
- Firmas/sellos de Jev: la zona sólo protege la tinta (candidatos a trazo), papel blanco puro.
- Medido: juliaca 13 fotos (verdad a mano): IoU 0,973 -> 0,990 (mín 0,976), papel tratado como foto 13,8 % -> 0,19 %, 0 cajas en
  firmas/sellos/logos/cabeceras (con y sin Jev). Banco fotos Jev: syn photo IoU 0,84 (86 % aceptadas), gráficos 0 (a propósito),
  papel tratado 0,85 % -> 0,01 %. DIBCO FM 79,33 -> 79,30, DRD 10,86 -> 10,88; tablas syn2 = (97,4/97,2 %). 570 tests.
- Láminas /tmp/claude-0/bench/fotos_exactas/; notas /tmp/claude-0/bench/notes_fotos_exactas.md.
- Banco Color natural (271, v29 vs nuevo): NAT FM 79,0 (-0,01), pérdida 1,38 (-0,09), espurio 6,97 (-0,50), ΔE color +0,68, +177 ms;
  B/N FM 78,4 (+2,75: sin bloques de "foto" falsos en páginas con sombras), espurio +0,66. Pendiente/riesgo: fotos digitales muy lisas
  (sin grano de impresión) pueden quedar "dudosas" sin Jev (banco sintético: 86 % aceptadas); gráficos y dibujos ya no reciben trato de foto.
- Fotos exactas INTEGRADAS (f9232da): PhotoBoxRefine (paso único, clasificación foto de cámara, Jev solo pista/veto), PhotoLayer (dos capas: base normal + fotos del original con filtro natural; fuera idéntico). Papel tratado como foto 13,8 %→0,19 %; firmas/sellos/logos 0 falsos. v30 COMPILADA (fotos + margen curvo).

## 2026-10-30: preparación para Google Play (agente "play", rama local worktree-agent-aac78eabf00a9382b, sin push)
- targetSdk/compileSdk 36 (Play lo exige desde el 31-08-2026). Firma de subida desde keystore.properties/local.properties/env
  (UPLOAD_*); sin ella la release FALLA (nunca clave de debug). Keystore de subida RSA 4096/30 años/alias upload FUERA del repo
  (scratchpad/play/upload-keystore.jks + LEEME-CLAVE.txt). versionCode 1 / versionName 1.0.0.
- libonnxruntime.so DENTRO del AAB (política «descarga de código ejecutable»): eliminada la descarga de Maven (ZipEntryFetcher,
  NativeLibs, NativeAbi, OrtNative.System.load); se purgan <models>/<id>/lib heredados. Telemetría de ONNX Runtime quitada
  (TelemetryInitializer tools:node=remove + setTelemetry(false)). AAB sin lib/x86 parcial (abiFilters en bundle).
- Consentimiento de Jev al activar «Mejorar con Jev» (JevSettings.consent/on). MainActivity solo content:// ajenos. Log.i fuera en release.
- AAB: scratchpad/play/EscanerProMax-1.0.0.aab (descarga arm64 ≈ 33 MB, armv7 ≈ 31, x86_64 ≈ 49). 571 tests OK.
- Documentos en scratchpad/play/: politica-privacidad.html, seguridad-datos.md, ficha-play.md (incl. riesgo de marca «Pro Max»),
  nota-cifrado-exportacion.md. Notas: /tmp/claude-0/bench/notes_play.md.
- Pendiente del usuario: subir la política a un hosting, rellenar Play Console (ver notas), prueba cerrada 12 testers/14 días si la
  cuenta es personal y nueva, probar la release en un móvil real (R8 + SDK de Anthropic sin probar en dispositivo).
- 2026-11-03: integrar pdfsqueeze (repo privado 1xmanMAX/Thesis, MIT, Rust; clonado en /home/user/thesis, NO se modifica) como motor de PdfCompressor: .so arm64/armv7/x86_64 con cargo-ndk (NDK 27.3), hilos según DeviceTier, respaldo al compresor actual, tamaño objetivo. Agente en worktree; notas /tmp/claude-0/bench/notes_pdfsqueeze.md.
- 2026-11-06: el contenedor se REINICIÓ: se perdió todo lo no subido (integración pdfsqueeze, AAB 1.1.0, keystore de
  subida en scratchpad —el usuario ya la tiene—, SDK de Android). SDK reinstalado en /opt/android-sdk (NDK 27.3).
  Nuevas ramas `libre` (desarrollo, APK) y `playstore` (Google Play); ver CLAUDE.md. Rehaciendo pdfsqueeze en `libre`.
- 2026-11-06: APK libre 1.0.0-libre (arm64) firmado con clave propia de la rama libre (enviada al usuario; en scratchpad/libre). 571 tests OK. Sin pdfsqueeze aún (agente en curso, rama libre-pdfsqueeze). Maven Central da 429: espejo de Google vía ~/.gradle/init.d/mirror.gradle (fuera del repo).
- 2026-11-06: pdfsqueeze REHECHO en la rama `libre-pdfsqueeze` (desde `libre`; NO fusionada: la fusiona el usuario).
  Sin copiar el núcleo: submódulo `native/pdfsqueeze` (github 1xmanMAX/Thesis @ 2db0a83) + puente JNI propio
  `native/pdfsqueeze-ffi` (rutas+mmap, jobs con progreso/cancelación, pool propio nice 10, catch_unwind, LTO fat,
  16 KB) + `native/build-android.sh` (preBuild lo lanza si faltan las .so; las .so están en .gitignore). Kotlin:
  dev/pdfsqueeze/{PdfSqueeze,PdfSqueezeClient}, pdf/{PdfCompressor (motor + respaldo), LegacyPdfCompressor (el antiguo),
  SqueezePlan, SqueezeEngine}; «Optimizar tamaño» en Exportar (por defecto sí; contraseña después); informe en Comprimir
  PDF; nivel Extrema ya no pasa a B/N; licencia MIT en README, Ajustes › Acerca de y assets/licenses. Tests nuevos
  SqueezePlanTest + PdfCompressorFallbackTest. Banco y riesgos: /tmp/claude-0/bench/notes_pdfsqueeze.md.
  Clon nuevo con motor: inicializar el submódulo native/pdfsqueeze (repo privado) + Rust, cargo-ndk y NDK.
- 2026-11-06: pdfsqueeze FUSIONADO en libre (submódulo native/pdfsqueeze → 1xmanMAX/Thesis@2db0a83, puente propio native/pdfsqueeze-ffi). Libre 1.1.0 (versionCode 2): release firmada OK, libpdfsqueeze.so en el APK, R8 conserva dev.pdfsqueeze. Tests OK. Falta probar en móvil. playstore aún sin pdfsqueeze.
- 2026-11-10: EN CURSO mejora DNI (agente, rama libre-dni con push WIP): detección por color de la tarjeta (máscara del azul, rellenar huecos internos, ajuste de 4 rectas), confirmar/corregir recorte tras cada cara, guardar fotos originales + quads para editar el recorte desde Revisión y recomponer la hoja. Notas: /tmp/claude-0/bench/notes_dni.md.
- 2026-11-10: EN CURSO corrección de distorsión de lente (agente, rama libre-lente con push WIP): DISTORTION_CORRECTION_MODE/aberración cromática HQ en el ISP, respaldo por software con LENS_DISTORTION + intrínsecos, autocalibración por rectas para galería, enfoque radial en bordes, ajuste «Corregir distorsión de la lente». Notas: /tmp/claude-0/bench/notes_lente.md. Al terminar ambos: fusionar libre-dni y libre-lente en libre, APK.
- 2026-11-10: DNI (rama `libre-dni`, desde `libre`; subida, SIN fusionar). Queja: bordes del DNI mal reconocidos y sin poder
  corregir el recorte. Hecho: imaging/CardColorDetector (color de la tarjeta centro-vs-borde con prior azul/celeste y amarillo,
  máscara Lab + tono + sombra, relleno de huecos, 4 rectas Huber con esquinas redondeadas, lado perdido por la banda MRZ
  recuperado con la proporción ID-1, afinado sub-píxel, árbitro con el detector de documentos por apoyo de bordes,
  orientación por MRZ). Cámara (modo DNI): tras cada cara se muestra la foto con las 4 esquinas arrastrables
  (Repetir / Aceptar); la hoja se compone al aceptar el reverso (o «Solo anverso»). Las fotos ORIGINALES de las caras se
  guardan con la página (original/<id>_idfront|idback.jpg) y sus recortes normalizados en PageEdits.idCard (null en páginas
  antiguas: hash sin cambios). Editar › Recortar en una hoja de DNI abre «Recortar DNI» (Anverso/Reverso, Auto, Listo →
  recompone la hoja; los recortes manuales se respetan). Galería también editable. Reescanear un DNI abre la cámara en modo DNI.
  Bancos: sintético peruano 168 escenas éxito@0,95 68,5 → 91,7 %; MIDV-500 179 imágenes 62,0 → 70,4 %.
  Notas: /tmp/claude-0/bench/notes_dni.md. Pendiente: probar en móvil (tiempos a 8 MP, pantalla de confirmación).
- 2026-11-10: HECHA corrección de la LENTE (petición: "letras de los bordes distorsionadas por la cámara"), rama
  `libre-lente` (push; NO fusionada en libre). Capas: (1) ISP: DISTORTION_CORRECTION_MODE HQ en la foto y FAST/HQ en
  vista previa/análisis si la cámara lo anuncia (API 28+), resultado de cada foto recogido (ui/camera/CameraLens.kt);
  (2) software con LENS_DISTORTION/intrínseca/recorte de zoom si el ISP no corrige, verificado con las rectas de la foto
  (imaging/LensModel, LensCorrection, LensFix; remap por franjas con rejilla en caché); (3) autocalibrado plumb-line con
  el documento (LensSelfCal, modelo de división, aceptación conservadora; solo Documento/Recibo/Pizarra; galería
  incluida); (4) aberración cromática lateral por software + realce radial suave de bordes (solo filtros de texto, cuando
  Deblur no corre). La corrección queda grabada en el ORIGINAL con marca EXIF «ESCANER-LENTE v1» (reprocesar es
  coherente). Ajuste «Corregir distorsión de la lente» (Ajustes › Escaneo, por defecto sí). LensTest 12/12; banco en
  /tmp/claude-0/bench/notes_lente.md. Sin probar en dispositivo. No toca el flujo DNI (libre-dni).
- 2026-11-10: FUSIONADOS libre-dni (CardColorDetector, recorte DNI editable) y libre-lente (corrección de lente) en libre. Libre 1.2.0 (versionCode 3), release firmada, tests OK. Falta probar en móvil (logcat CameraLens/LensFix).
- 2026-11-10: EN CURSO (agentes, push WIP): libre-giro (girar sin reprocesar, orientación automática con Jev/doc_ori/OCR, DNI más grande en la hoja: Real/Grande 140 %/Muy grande) y libre-album (nueva función Álbum: hoja de fondo vacía/imagen/página PDF, recuadros redimensionables proporcionalmente y girables, escanear cada «sticker» y pegarlo, exportar PDF). Al terminar: fusionar ambos en libre, APK 1.3.0.
- 2026-11-10: GIRO + ORIENTACIÓN + TAMAÑO DNI (agente, rama `libre-giro` desde `libre`, subida; SIN fusionar). Quejas: "girar
  reprocesa todo", "Jev debía ver si la página está derecha", "los DNI se ven pequeños". Hecho:
  (1) Girar SIN reprocesar: `PageEdits.geoRotation` (null = como siempre, hash sin cambios) + imaging/PageRotation: la geometría y
  el filtro se calculan con el giro de entonces y el resto se aplica AL FINAL con Core.rotate (render(B) == girar(render(A))).
  updateEdits usa PageFiles.editPlan (REUSE/ROTATE/RENDER): un giro gira procesado + miniatura y TRANSFORMA el OCR (cajas,
  ángulo, dimensiones), sin volver a leer; la maquetación de la IA se rehace. Editor: vista y miniaturas de filtros giradas al
  instante + borrador del giro en segundo plano (rotateDraft). Caché de Jev por la geometría (no se invalida). Recortar,
  enderezar o curvatura vuelven a calcular la geometría con el giro actual. JVM 12 MP: giro de píxeles 25 ms; archivo
  JPEG completo 253 ms (antes ~2,7–3,6 s solo geometría+filtro en el escritorio; 5–10 s en móvil); PSNR 51 dB tras 4 giros JPEG.
  (2) Orientación: imaging/OrientationVote (doc_ori × Jev si p ≥ 0,45; renglones seguros mandan salvo modelos ≥ 0,7; nunca 180
  contra los renglones). doc_ori INCLUIDO en la app (assets/models/pp_lcnet_doc_ori.onnx, 6,8 MB, Apache-2.0): antes solo con
  la descarga de 134 MB, sin ella solo renglones (63,6 %). Jev: pregunta `orient` en la petición de captura (sin medir: no hay
  clave en el banco). Cola de la IA: ya no gira con doc_ori solo a p ≥ 0,4 y respeta el giro del usuario. Banco
  OrientationBenchTest (-PoriBench): 175 páginas ×4 (FUNSD, DocLayNet, CORD, fotos DocCorner revisadas): anterior 98,1 %
  aciertos / 1,3 % giros erróneos → nuevo 97,1 % / 0,6 %; por defecto (sin descarga) 63,6 % → 97,1 %. Notas notes_giro.md.
  (3) «Tamaño del DNI en la hoja» (Ajustes › Escaneo): Real 100 %, Grande 140 % (defecto), Muy grande 175 %; siempre cabe en A4
  (IdCardComposer.layout), cámara, galería y Recortar DNI. 632 tests OK, assembleDebug OK. Falta: probar en móvil.
- 2026-11-10: HECHO «Álbum / Diseño libre» (rama `libre-album`, desde `libre`; subida, SIN fusionar). Petición: hoja (en
  blanco, imagen, página de PDF o página escaneada) donde se dibujan recuadros y cada escaneo se «pega» en su recuadro
  como un cromo. Inicio › ••• › «Álbum / Diseño libre» → lista de álbumes → «Nuevo álbum». Editor: arrastrar = recuadro
  nuevo, tocar = seleccionar, arrastrar = mover, esquinas = tamaño proporcional (o «Libre»), dos dedos = zoom, imán con
  guías a bordes/centro de la hoja y a otros recuadros, Girar 90°/ángulo fino, Medidas en mm + medidas habituales (DNI
  ID-1, foto pasaporte/carnet, cromo, 10×15, 13×18, A6), Duplicar, Eliminar, deshacer/rehacer. Hojas: añadir, girar 90°
  (con sus recuadros), cambiar fondo, mover, borrar. Pegar: Escanear (cámara con guía de la proporción del recuadro y
  contorno en vivo) o Galería → detección (CardColorDetector + detector de documentos vía CaptureProcessor.detectCardSide)
  → esquinas arrastrables (CropTool) + mejora (Color mejorado/Original/Documento/B/N) → «Pegar»; Recortar de nuevo,
  Rellenar/Encajar, Girar foto, Quitar foto. Exportar: PDF (fondo PDF como Form XObject vectorial vía LayerUtility; JPEG
  sin recomprimir), JPG 300 ppp (compartir/galería) y «Crear documento en la app». Código: album/* (modelos, geometría,
  almacén filesDir/albums, importación, render, PDF, StickerMaker) y ui/album/*; tocados AppContainer, HomeScreen (menú),
  Routes/AppNavHost. 23 tests nuevos. Notas: /tmp/claude-0/bench/notes_album.md. Sin probar en móvil.
- 2026-11-10: FUSIONADOS libre-giro (giro sin reprocesar, OrientationVote + doc_ori incluido, tamaño DNI) y libre-album (Álbum / Diseño libre) en libre. Libre 1.3.0 (versionCode 4), release firmada, 655 tests OK. Falta probar en móvil. La clave Jev del banco se perdió en el reinicio (no medido Jev).
- 2026-11-10: EN CURSO libre-dni2 (agente, push WIP): edición individual de cada cara del DNI (recorte, giro, espejo, filtro, reemplazar cara, intercambiar) y arreglo del DNI que sale volteado (orientación por cara: MRZ, foto, texto, doc_ori; excluir la hoja de DNI del giro automático de página). Notas /tmp/claude-0/bench/notes_dni2.md.
- 2026-11-10: DNI POR CARA + DNI «VOLTEADO» (agente, rama `libre-dni2` desde `libre`, subida; SIN fusionar). Peticiones: "editar
  los recortes de las fotos del DNI de forma individual" y "a veces el DNI sale volteado".
  (1) «Editar DNI» (ui/editor/IdCardEdit.kt; ruta idcrop/{doc}/{page}?side=0|1|-1): pestañas Hoja / Anverso / Reverso; en la Hoja
  se toca una cara para abrirla; por cara: 4 esquinas, Auto, ↺90°/↻90°/180°, Espejo, mejora (Color mejorado / Original /
  Documento / B/N), vista de cómo quedará, Reemplazar SOLO esa cara (cámara propia con marco ID-1 o galería); en la Hoja:
  Intercambiar anverso y reverso, Quitar reverso / Añadir reverso. Accesos: visor de Revisión («Editar anverso», «Editar
  reverso»/«Añadir reverso»), editor de página (chips) y Recortar (abre la Hoja). La confirmación tras cada foto en la cámara
  tiene también giro/espejo/mejora y la vista del resultado. Persistencia: IdCardSide.rotation/mirror/filter (null = como
  antes, no se serializan: hash de páginas antiguas sin cambios). «Listo» recompone SOLO la hoja: cada cara renderizada se
  guarda en caché (original/<pid>_idr_<clave>.jpg; clave = ediciones de esa cara + huella CRC de su foto), así editar una cara
  no reprocesa la otra; fotos nuevas/intercambiadas se instalan tras renderizar (DocumentRepository.installIdSources).
  (2) Orientación por cara (imaging/CardOrientation): SIEMPRE apaisada; voto MRZ (3) + cara de la foto a la izquierda (2;
  piel YCrCb con forma de elipse, fondo de foto, sin dedos en el canto) + doc_ori sobre la cara (1 punto a 2:1, máx. 1,5) +
  renglones; gira 180° solo con ≥ 1 punto; vertical: 90/270 por el voto, la posición del móvil (OrientationEventListener) o
  270. Causas encontradas: esquina inicial por posición y SOLO la MRZ orientaba (caras sin MRZ del revés salían del revés);
  tarjeta vertical en la foto -> cara vertical en la hoja; la cola de la IA pasaba el voto de páginas por la hoja compuesta
  (doc_ori la giraba 270° con una cara vertical) -> PageRotation.autoOrientAllowed excluye las hojas de DNI; recorte en sentido
  antihorario -> espejo (CardOrientation.clockwise). EXIF revisado: correcto. Banco CardOrientationBenchTest
  (-PcardOriBench=salida.md, sintético peruano 4 paletas × 2 caras × 5 fondos × 4 giros): antes 62,3 % -> 100 % (ajuste);
  VALIDACIÓN (otras semillas, mano, desenfoque) 55,5 % -> 96,1 %, ninguna cara derecha girada. Notas: /tmp/claude-0/bench/notes_dni2.md.
  Falta: probar en móvil (cámara de una cara, tiempos de doc_ori por cara, DNI reales).
- 2026-11-10: FUSIONADO libre-dni2 (pantalla «Editar DNI» por cara, CardOrientation, hoja DNI excluida del giro automático). Libre 1.4.0 (versionCode 5), release firmada, 666 tests OK. Falta probar en móvil con DNI reales.
- 2026-11-11: EN CURSO (agentes, push WIP): libre-rendimiento (perfilado por etapas, hilos según núcleos grandes/medianos por SoC Kirin/Exynos/Snapdragon/Dimensity/Tensor/Unisoc, OpenCL/NNAPI/XNNPACK con autoprueba, prioridad alta, ajuste Rendimiento Máximo/Equilibrado/Ahorro) y libre-fotos (zonas oscuras ya no como foto; editor «Imágenes de la página»: quitar zona, «Aquí no hay imágenes», añadir subzona). Al terminar: fusionar ambos en libre, APK 1.5.0.
- 2026-11-11: IMÁGENES DE LA PÁGINA A MANO + ZONAS OSCURAS (agente, rama `libre-fotos` desde `libre`, subida; SIN fusionar).
  Queja: "una ZONA OSCURA de mi foto se reconoce como imagen y se recorta con otro color"; quiere auto + «aquí no hay
  imágenes» + «no es una imagen» + SUB-SELECCIÓN de la zona de imagen.
  (1) Detección: PhotoBoxRefine.Natural (rasgos de imagen natural por caja: medio tono local midT, estructura grande frente
  a un ajuste cuadrático lowStd, entropía de tono y croma del desenfocado, gradiente H/V, tinta, frecuencia media/fina mf,
  oscuridad) + PhotoMath.naturalVeto (trazos, rayas, huella/trama, «sombra o fondo oscuro: grano sin forma», «zona lisa
  de un solo tono») y naturalPhoto (foto lisa dudosa con formas -> foto). Banco PhotoDarkZoneBenchTest (-PfotosBench,
  escenas PhotoScenes: 13 tipos de zona oscura × 6 + 56 fotos naturales de skimage/Commons/picsum en
  /tmp/claude-0/bench/datasets/fotos/nat + 108 capturas reales datasets/ori/photos_rect con etiquetas
  fotos_oscuras/reales_fotos.tsv): zonas oscuras tratadas como foto 3/78 -> 0/78 (con pista de la IA 5/78 -> 0/78; la
  sombra muy oscura de esquina era 2/6), fotos acertadas 55,4 -> 58,9 % (pista 57,1 -> 60,7 %), cajas extra 1 -> 0;
  reales: cajas falsas 51 (33 páginas) -> 14 (13), fotos de verdad 13/13 -> 13/13; firmas/sellos/logos 0. Informe:
  /tmp/claude-0/bench/fotos_oscuras/{antes,despues}.md (+ _cajas.tsv, _detalle.txt, _reales/).
  (2) Control manual: PageEdits.photoZones (PhotoZones: manual [PhotoZone recuadro normalizado en el marco FINAL, lazo
  opcional `poly`, `normal`=«como el resto»], excluded, none; null = hash de siempre). PhotoZoneMath: resolución
  (auto - descartadas - «aquí no hay» + manuales; «como el resto» deja la capa base), giros (PageRotation.withRotation /
  geoEdits / rotationOnly giran las zonas), cambio de recorte (homografías de los dos cuadriláteros), recomponible.
  Editor › nueva herramienta «Imágenes» (PhotoZonesTool + PhotosPanel; también «Editar imágenes de la página…» bajo
  Fotos: Auto/Recortar/Como el resto): recuadros con etiqueta (Imagen / No es imagen / Zona de imagen / Como el resto),
  tocar = elegir, esquinas y lados = ajustar, dentro = mover, «No es una imagen», «Sí es una imagen», «Foto natural» /
  «Como el resto», «Quitar zona», «Añadir zona» (recuadro), «Lazo», «Aquí no hay», «Detectar de nuevo».
  (3) Sin reprocesar: PhotoReport (PageProcessor.render -> ImageEnhancer -> PrintedPage/TextRegions -> PhotoLayer.compose)
  guarda photo/<pid>_<hash sin zonas>.{json (cajas auto, blanco del papel), base.jpg|png (capa base), orig.jpg}; al abrir
  «Imágenes» un render con capas (photoState); cada cambio = PhotoLayer.recompose (recomposeDraft, EditPlan.RECOMPOSE en
  updateEdits; OCR y maquetación de la IA se conservan). Sólo sin ajustes finos / quitar rayas / borrado manual (si no,
  render completo). Test: recompuesta == render completo píxel a píxel.
  Tests nuevos: PhotoZonesEditsTest (10), PhotoZonesRenderTest (2), PhotoNaturalRulesTest (3). Notas: /tmp/claude-0/bench/notes_fotos.md.
  Falta: probar en móvil (gestos, tiempos de recomposición), fotos reales del usuario con la zona oscura.
- 2026-11-11: RENDIMIENTO (agente, rama `libre-rendimiento` desde `libre`, subida; SIN fusionar). Petición: "tarda mucho en
  procesar, sobre todo en móviles no tan potentes; usar mejor CPU/GPU de cada procesador (Kirin, Exynos, Snapdragon,
  Dimensity/Helio, Tensor, Unisoc)". Banco PipelineBenchTest (-PperfBench=DIR, escenas sintéticas 12 MP, doradas del código
  anterior): la cadena era casi toda en serie y el trabajo pesado de la cámara (HeavyWork: lente, ráfaga, libro, DNI) corría en
  prioridad BACKGROUND (núcleos pequeños). Hecho: Par (bucles paralelos deterministas: tablas —además solapadas con el render—,
  Deghost, Deblur, franjas de PrintedPage, remap de la hoja curvada, lente, bordes; clasificación en paralelo con la nitidez):
  salida IDÉNTICA (20/20 doradas, ParallelGoldenTest). SocProfile (Build.SOC_*, cpuinfo, cpufreq, cpu_capacity -> prime/grandes/
  medios/pequeños) + PerfPolicy + DevicePerf: hilos de OpenCV/Par/NaturalColor/ONNX Runtime/pdfsqueeze, prioridad alta mientras
  el usuario espera, PerformanceHint (Android 12+), modo sostenido en ráfagas de 3+ capturas, 2 páginas a la vez si sobra
  memoria. OrtAccel: CPU/XNNPACK/NNAPI por modelo con prueba de velocidad y de exactitud frente a la CPU (encuadre IA, Indra det),
  decisión guardada por equipo. «Vista rápida» (Máximo): la página aparece con una miniatura a 960 px antes del render completo.
  Ajustes › Rendimiento: Máximo (defecto) / Equilibrado / Ahorro de batería + diagnóstico (SoC, núcleos, hilos, GPU/NPU, tiempos
  de la última página). GPU: la OpenCV de Android no trae OpenCL (sin T-API); AGSL/Vulkan no compensan. Banco: combada NATURAL
  3760 -> 2512 ms (-33 %), con OpenCV en 1 hilo 4167 -> 2924 ms; primera miniatura a ~1.4 s. 702 tests OK, assembleDebug OK.
  Notas: /tmp/claude-0/bench/notes_rendimiento.md. Falta: probar en móvil (tiempos reales por SoC, NNAPI/XNNPACK elegidos).
- 2026-11-11: FUSIONADOS libre-fotos (zonas de imagen a mano, menos falsos positivos en zonas oscuras) y libre-rendimiento (Par, SocProfile, prioridad alta, vista rápida, OrtAccel NNAPI/XNNPACK, Ajustes › Rendimiento). Libre 1.5.0 (versionCode 6), release firmada, 718 tests OK. Falta probar en móvil (vista rápida, NNAPI, tiempos reales).
- 2026-11-11: PinDesk (repo 1xmanMAX/pixpin_pro_android, commit 1f4a4ec en main, 0.205.1) ahora abre también com.scannerpromax.libre (antes solo buscaba com.scannerpromax). Falta: juntar main en restringida/play-store (bloqueado por permisos) y compilar su APK (el usuario lo hará).
- 2026-12-01: EN CURSO libre-geofoto (agente, push WIP): «Foto GPS» georreferenciada: ubicación GPS, UTM WGS84 (zonas 17/18/19 S), mapa OSM abajo, sello con fecha/hora, logo de la institución, descripción corta; EXIF GPS + XMP; galería para añadir descripción detallada; exportar PDF/KML/GeoJSON/CSV. Notas /tmp/claude-0/bench/notes_geofoto.md.
- 2026-12-01: ALCANCE REVISADO geofoto (usuario): la app NO genera el panel; recolecta y etiqueta fotos por Proyecto/periodo; descripción OCULTA (solo metadatos), en la foto solo referencias (mapa, UTM, fecha/hora, logo, códigos); cámara NATIVA del teléfono (ACTION_IMAGE_CAPTURE); incidencias/retrasos con fotos de INICIO/SEGUIMIENTO/FIN; exportar ZIP por proyecto y periodo con/sin etiqueta + índice + resumen de incidencias + KMZ.
- 2026-12-01: AJUSTE geofoto: sello visible SOLO mapa + UTM + fecha/hora + ubicación (logo opcional, por defecto sí); sin N° de foto ni códigos. Todo lo demás en metadatos para que una IA externa redacte el panel. ZIP incluye manifiesto.json, índice, resumen de incidencias, KMZ, LEEME_PARA_IA.md con plantilla de instrucción y copias reducidas para_ia/.
- 2026-12-01: FOTO GPS para el PANEL FOTOGRÁFICO DE LA OBRA (agente, rama `libre-geofoto` desde `libre`, subida; SIN fusionar).
  La app NO genera el panel: recoge y etiqueta fotos por Proyecto/Obra (entidad, contratista, CUI, ubicación, logos,
  partidas con código, periodos/valorizaciones) para que una IA externa lo redacte. Sello VISIBLE solo: mapa OSM con el
  punto, «UTM 18L  E 279 123  N 8 664 321 WGS84», fecha y hora exactas (UTC−05:00), lugar (Geocoder o ubicación del
  proyecto) y logo (opcional). Todo lo demás (N°, partida, descripción corta y detallada, progresiva, etiquetas,
  incidencia + fase, rumbo, precisión…) SOLO en metadatos: XMP (dc:description + espacio geofoto:) y EXIF (GPS,
  DateTimeOriginal+OffsetTime+SubSec, ImageDescription, UserComment, Artist/Copyright) + BD (filesDir/geofoto/proyectos/<pid>/db.json).
  Cámara NATIVA del teléfono (ACTION_IMAGE_CAPTURE a FileProvider; HDR/noche/IA del fabricante), ráfaga, cámara
  integrada solo de respaldo; hora EXIF de la cámara si es coherente; mejor posición entre la de abrir/volver/EXIF.
  Original intacto (píxeles sin tocar) + copia con sello. Incidencias (lluvia, falta de material, paralización,
  interferencia, accidente, otro) con inicio/fin/días y fotos INICIO/SEGUIMIENTO/FIN. Galería por proyecto con filtros
  (periodo, partida, incidencia), edición de descripción/partida/refs y re-estampado. Exportar ZIP (periodo o rango;
  con etiqueta / sin etiqueta / ambas): carpetas Fotos/<partida>/ e Incidencias/<ID tipo (inicio a fin)>/,
  manifiesto.json (esquema escanerpromax.fotogps.manifiesto v1), LEEME_PARA_IA.md (estructura + instrucción para la
  IA), indice.xlsx + indice_fotos.csv (UTF-8 BOM), incidencias.csv, puntos.kmz, para_ia/ (1600 px, metadatos incluidos).
  UTM: Krüger 6.º orden; vs PROJ 9.8.1 error máx 0,049 mm (21 puntos: Perú zonas 17/18/19 y bordes, mundo, 32V/33X).
  Permiso de ubicación solo en el canal libre (src/libre/AndroidManifest.xml; PlayPolicyTest). Entradas: menú ••• de
  Inicio «Foto GPS (obras)» y «FOTO GPS» en el selector de modos de la cámara. Notas: /tmp/claude-0/bench/notes_geofoto.md.
  Falta: probar en móvil (apps de cámara de varias marcas, GPS con la cámara en primer plano, brújula, Geocoder sin GMS).
- 2026-12-01: FUSIONADO libre-geofoto (Foto GPS: proyectos, cámara nativa, sello mapa+UTM+fecha/hora+lugar+logo, metadatos XMP/EXIF, incidencias, ZIP para IA). Libre 1.6.0 (versionCode 7), release firmada, 737 tests OK. Falta probar en móvil.
- 2026-12-02: libre-geofoto2 (agente, rama `libre-geofoto2` desde `libre`, subida; SIN fusionar): FLUJO RÁPIDO de Foto GPS
  (petición del usuario: «tomar ya, datos después»). Inicio: botón «Tomar foto» junto a «Escanear» (solo canal libre) →
  elegir proyecto (último usado primero y preseleccionado; «Nuevo proyecto» solo con el nombre) → cámara PROPIA (CameraX
  con la extensión del fabricante AUTO/HDR y NOCHE con poca luz, calidad máxima, flash, zoom, toque para enfocar) con
  GPS en vivo, «Todo normal» / «Hay un problema» (incidencia nueva o una abierta), tira del lote (tocar = revisar o
  borrar), disparador y «Siguiente» → UN formulario para todo el lote (partida con buscador y última usada, descripción
  corta/detallada, progresiva, etiquetas; con problema: tipo, nueva/abierta, fase INICIO/SEGUIMIENTO/FIN —FIN cierra—,
  partidas afectadas, descripción) → «Guardar y seguir tomando» o «Guardar y terminar» (galería). Cada foto se registra
  al instante «Sin datos» y su sello/metadatos se preparan en segundo plano; si se sale sin rellenar, la galería y el
  selector avisan («N sin datos», «Completar» por lote). Ajuste «Usar la cámara del teléfono» (por defecto NO): cámara
  del sistema con pantalla intermedia con los mismos botones. Manifiesto/XMP: lote y sin_datos. MODO OSCURO: los `Text`
  sin color salían NEGROS (LocalContentColor de fábrica de Compose): EscanerTheme/ForcedDarkTheme dan onBackground a
  toda la app; test de contraste en píxeles ≥ 4,5:1 (GeoDarkThemeTest). Notas: /tmp/claude-0/bench/notes_geofoto.md.
  Falta: probar en móvil (extensiones por marca, NOCHE, GPS con la cámara propia, fluidez del disparo seguido).
- 2026-12-02: FUSIONADO libre-geofoto2 (botón «Tomar foto» en Inicio, selector de proyecto, cámara propia con extensiones + Normal/Problema + lote + «Siguiente», formulario único, «Sin datos», contraste en tema oscuro vía LocalContentColor). Libre 1.7.0 (versionCode 8), release firmada, 747 tests OK. Falta probar en móvil.
- 2026-12-02: EN CURSO libre-geofoto3 (agente): editar proyecto (logo con versiones, datos, partidas, periodos, sello por proyecto; re-estampar fotos antiguas opcional) y sello con TEXTO SOBRE LA FOTO (sin franja; mapa y logo como recuadros pequeños).
- 2026-12-02: libre-geofoto3 (agente, rama `libre-geofoto3` desde `libre`, subida; SIN fusionar). Petición: CONFIGURAR/EDITAR el
  proyecto (p. ej. cambió el logo) y las letras ENCIMA de la foto, no en una franja debajo.
  - «Configurar proyecto» (ui/geo/GeoProjectEditScreen.kt): desde el selector (✎ o mantener pulsado), el nombre del proyecto en la
    cámara (menú: Configurar / Cambiar) y la galería («Configurar» arriba). Edita nombre, entidad, contratista, supervisión, CUI,
    distrito/provincia/región; logos (cambiar, recortar con márgenes + «quitar márgenes vacíos», ordenar, quitar) VERSIONADOS
    (Proyecto.logoVersion; archivo nuevo por cambio; el viejo se conserva mientras lo use una foto); sello (qué se ve, tamaño del
    texto, esquina del texto/mapa, esquina del logo, tamaño y zoom del mapa, «fondo suave siempre») con vista previa sobre
    obra/claro/oscuro; partidas (añadir, pegar lista, editar = renombra en fotos/incidencias/metadatos, ↑↓, quitar con aviso si se
    usa); periodos (meses rápidos, con fechas, editar, quitar); descripciones frecuentes (chips en el formulario del lote);
    archivar; eliminar (opción de guardar antes las fotos con sello en la galería).
  - Cada foto guarda su sello (GeoPhotoMeta.stampLogos/stampCfg/logoVersion): cambiar logo/sello NO altera las ya tomadas (ni al
    re-estampar por el mapa). Al salir, si cambió: «¿Aplicar a las fotos ya tomadas?» → Solo a las nuevas / Volver a estampar todas
    / Elegir fotos o periodo (store.restampInBackground: desde el original, que no se toca; metadatos iguales salvo
    geofoto:StampLogoVersion; progreso en la galería y en Configurar).
  - Sello nuevo (StampRenderer): texto blanco con contorno y sombra oscuros ENCIMA de la foto (misma medida que el original),
    esquina configurable (abajo-izq. por defecto) con el mapa pequeño redondeado al lado y el logo en una tarjeta blanca pequeña en
    otra esquina. Contraste adaptativo: mide la luminancia (p80) y lo recargado bajo el texto; si hace falta, degradado translúcido
    suave solo detrás del texto (máx. 0,62) para ≥ 4,5:1. Vista previa en vivo en la cámara (GeoStampPreview, mismo renderizador
    sobre la imagen de la cámara, chip «Sello»).
  - Tests: geo/GeoStampOverlayTest (tamaño igual, nada fuera del sello, contraste blanco/negro/cielo/recargado, interruptores,
    esquinas), geo/GeoProjectEditTest (ida y vuelta, logo versionado, volver a estampar con original byte a byte igual, fotos
    antiguas, partidas renombrar/borrar, periodos, recorte); GeoDarkThemeTest (+chips frecuentes, aviso de re-estampado).
- 2026-12-02: FUSIONADO libre-geofoto3 (Configurar proyecto: datos, logo versionado y recorte, sello por proyecto, partidas, periodos, archivar/eliminar, re-estampar opcional; sello con texto SOBRE la foto, mapa y logo en recuadros, contraste adaptativo). Libre 1.8.0 (versionCode 9), 757 tests OK. Falta probar en móvil.


## En curso (2026-12-02): Foto GPS — carpetas en Home, flujo rápido, horizontal
- Petición: proyectos como carpetas en Home (nombre grande, Tomar foto directo), menos pasos al capturar, fotos horizontales (4:3 por defecto), recorte horizontal de fotos verticales, mejoras extra.
- Agente en worktree, rama `libre-geoflujo` (desde libre c2c0517), SUBIDA, SIN fusionar. Notas: /tmp/claude-0/bench/notes_geoflujo.md.
- Al fusionar: merge en libre, versionCode 10 / 1.9.0, APK libre firmado (gradle.properties/versionCode NO tocados en la rama).
- HECHO en la rama:
  - **Inicio**: sección «Obras · Foto GPS» con una CARPETA por obra (nombre grande, nº de fotos, «N sin datos», incidencias abiertas),
    ordenadas por uso (Proyecto.usadoMs), sin archivadas, filtradas por la búsqueda; «Nueva obra»; «Ver todas». Colores del tema
    (probado claro/oscuro en GeoDarkThemeTest). ui/geo/GeoHome.kt, ui/home/HomeScreen.kt.
  - **«Tomar foto» sin preguntar** (Routes.geoPick(auto=true)): último proyecto usado o el único → cámara directa; ninguno → crea
    «Obra N (mes)» y abre la cámara; solo si hay varios y el último ya no existe se elige una vez (takePhotoTarget).
  - **Carpeta de obra** (GeoProjectScreen): botón grande «Tomar foto» (abre la cámara de ESA obra), Exportar ZIP / Incidencias /
    Configurar, «Últimos lotes», todas las fotos; GPS calentándose al entrar (GeoTrackerHub compartido, 60 s de gracia).
  - **Menos toques**: aviso de ubicación solo la 1.ª vez; al salir sin rellenar ya no hay diálogo (aviso breve, quedan «Sin datos»);
    lote ligero: descripción opcional con chips (frecuentes + recientes), partida recordada con chips rápidos y buscador,
    «▸ Más datos» plegado, problema solo si se marca; botón principal «Guardar sin descripción y seguir» (1 toque).
  - **Horizontal**: pantalla de la cámara fija en vertical, OrientationEventListener con histéresis → targetRotation de CameraX
    (foto derecha con el teléfono de lado), sello derecho, controles que GIRAN (RotatingLayer). Formato por proyecto
    (Proyecto.formato): «Horizontal 4:3» (por defecto) / «Horizontal 16:9» / «Original»; chip en la cámara y en Configurar.
  - **Recorte de fotos verticales**: automático y centrado a la proporción del formato (CropMath); marco guía en la cámara +
    «↻ Gira el teléfono para usar toda la foto»; «Ajustar encuadre» (lote, revisión, ficha de la foto): recuadro de proporción fija
    que se mueve y redimensiona, «Centrar», cambiar formato. original.jpg NUNCA se toca; recorte.jpg = foto limpia recortada con
    metadatos; foto.jpg = recorte + sello (el sello va DESPUÉS). Re-estampar respeta el recorte. XMP geofoto:OutputFormat/Crop/
    CropMode. ZIP (con/sin etiqueta, para_ia/) usa la foto recortada; manifiesto con «formato» y «recorte» (x, y, ancho, alto,
    proporción, modo automatico_centrado/manual).
  - **Extras**: precisión GPS, hápticos al disparar, contador «Siguiente (n)», «↶ Deshacer» la última, disparo con las teclas de
    volumen/cámara (MainActivity.dispatchKeyEvent → HardwareShutter), renombrar la obra desde la cámara.
- Toques (Inicio → foto guardada, proyecto ya existente, permisos ya dados):
  - ANTES: Tomar foto (1) → tocar proyecto (2) → «Abrir la cámara» (3) → disparar (4) → Siguiente (5) → partida/descripción
    (≥2) → Guardar (8). Salir sin rellenar: diálogo «Fotos sin datos» (+1). Sin permiso: aviso previo SIEMPRE (+1).
  - AHORA: Tomar foto (1) → disparar (2) → Siguiente (3) → «Guardar sin descripción y seguir» (4), o chip de descripción + Guardar (5).
    Desde la carpeta: Tomar foto → cámara directa. ✕ sale sin diálogo. Aviso de ubicación solo la primera vez.
- Tests: 780 (10 omitidos), 0 fallos: geo/CropMathTest (centrado, clamp, mover, redimensionar, rotaciones vs píxeles, histéresis,
  targetRotation, compatibilidad JSON), geo/GeoCropStoreTest (Robolectric: orientación 0/90/180/270 + sello abajo-izq., recorte
  automático 900×1200→900×675, Ajustar encuadre 16:9 + re-estampar + Original, ZIP y manifiesto con recorte, obra rápida),
  ui/geo/GeoHomeLogicTest, GeoDarkThemeTest (+carpetas). Ejemplos: scratchpad/stamps/1_*, 2_*, 3_*.
- Riesgos / falta probar en móvil: rotación real de CameraX y EXIF con extensiones del fabricante; toques en la capa girada;
  teclas de volumen; bloqueo en vertical; batería del GPS compartido; pantalla negra breve del «auto»; proyectos existentes pasan a
  4:3 por defecto → sus NUEVAS fotos verticales se recortan (las antiguas no cambian).

- 2026-12-02: libre-geoflujo integrado en libre; Libre 1.9.0 (versionCode 10) compilado y entregado. 780 tests, 10 omitidos, 0 fallos. Pendiente: prueba en móvil real (rotación CameraX/EXIF con extensiones, teclas de volumen).


## En curso (2026-12-03): Foto GPS — compresión HD al exportar (como Telegram)
- Solo en la exportación ZIP; las fotos de la app no se tocan. Opciones HD (por defecto) / Estándar / Original.
- Agente en worktree, rama `libre-geocompresion` (desde libre 46eb366). Notas: /tmp/claude-0/bench/notes_geocompresion.md.
- Al terminar: merge en libre, versionCode 11 / 1.10.0, APK libre firmado.

### Hecho en `libre-geocompresion` (2026-12-03, pendiente de integrar en libre)
- **Compresión al salir del teléfono (como Telegram Android):** HD = lado largo 2560 px, JPEG 99; Estándar = 1280 px,
  JPEG 80 (AndroidUtilities.getPhotoSize + SendMessagesHelper.generatePhotoSizes); Original = sin recodificar.
  Diálogo «Exportar ZIP» › Compresión (HD por defecto, recuerda la última) y Ajustes › Foto GPS › «Fotos que salen del
  teléfono». Progreso «Comprimiendo fotos N de M» y ahorro al terminar («48 MB → 9 MB (−81 %)»).
- **Almacenamiento no destructivo a calidad máxima:** original.jpg (cámara, JPEG 100) = fuente de verdad, nunca se
  recodifica; recorte/formato/sello = parámetros (db.json + XMP); foto.jpg = vista previa con sello regenerable, ahora
  JPEG 100 (antes 92); recorte.jpg ya NO se guarda (antes q95; los antiguos se borran al cargar). Fotos antiguas sin
  formato → «Original» (nada cambia; su foto.jpg con franja se respeta al exportar).
- **Al salir (ZIP con/sin sello, Compartir foto):** original → recorte (manual o centrado; 4:3 por defecto) → reducción
  por mitades → sello dibujado a la resolución de salida (StampRenderer) → JPEG → EXIF/XMP actuales con ancho/alto, sin
  miniatura. para_ia/ igual (1600 px, JPEG 85). Manifiesto: bloque `compresion` + `fotos[].compresion`; LEEME lo explica.
- Cámara: chip de formato quitado (el formato va en Configurar del proyecto). CameraEngine ya capturaba en
  MAXIMIZE_QUALITY + JPEG 100 (sin cambios).
- Tests: geo/GeoCompresionTest (calidad 100 al guardar, dimensiones/calidad HD y Estándar, metadatos, manifiesto, 4:3 por
  defecto, originales intactos al exportar/compartir/editar encuadre, Original byte a byte, migración). Banco:
  `-PgeoCompBench=salida.md -PgeoCompSamples=DIR` (12/24/50 MP sintéticas: HD ≈1,4–1,7 MB, Estándar ≈55–110 KB).
- Riesgo: almacenamiento ≈ original + foto.jpg q100 (≈2× el original por foto); HD a q99 pesa ≈1,5–2,5 MB por foto real.
- Verificado: `testDebugUnitTest assembleDebug` → 788 tests, 11 omitidos (10 + banco), 0 fallos; APK debug compila.

- 2026-12-03: libre-geocompresion integrado; Libre 1.10.0 (versionCode 11) entregado. 788 tests, 11 omitidos, 0 fallos. Compresión HD como Telegram (2560 px q99) / Estándar (1280 px q80) / Original al exportar; almacenamiento no destructivo a calidad 100.



## En curso (2026-12-04): Foto GPS — editar fecha y hora
- Edición individual y en bloque (misma fecha / desplazar), con registro de la fecha real en XMP y manifiesto.
- Agente en worktree, rama `libre-geofecha` (desde libre 845203d). Notas: /tmp/claude-0/bench/notes_geofecha.md.
- Al terminar: merge en libre, versionCode 12 / 1.11.0, APK libre firmado.
## En curso (2026-12-04): Foto GPS — editar la fecha y hora (petición: «Dame la posibilidad de editar la fecha y hora»)
- Agente en worktree, rama `libre-geofecha` (desde libre 845203d), SUBIDA, SIN fusionar. Notas: /tmp/claude-0/bench/notes_geofecha.md.
- Al fusionar: merge en libre (versionCode/gradle.properties NO tocados en la rama).
- HECHO en la rama:
  - **Modelo** (geo/GeoModels.kt): `captureTimeMs`/`timeZoneId`/`tzOffsetMinutes` = fecha EFECTIVA (la elegida); campos nuevos
    `fechaRealMs`, `fechaRealZona`, `fechaRealOffsetMin`, `fechaEditadaEnMs` (null = sin editar; db.json antiguos cargan sin
    migración). `capturaRealMs`, `comoCapturada()`; `clockDiffMs` usa la hora real.
  - **Lógica pura** (geo/GeoFecha.kt): `AjusteFecha` (Fijar / MismaFecha / Desplazar ±d/h/min), `FechaEdit` (nueva hora en la
    zona del dispositivo, conserva s/ms al fijar; volver a la real = restaurar; vista previa «antes → después»; inicio/fin de
    incidencias que dependían de las fotos; añade el mes si el proyecto trabaja por meses y la fecha cae fuera).
  - **Almacén**: `editDates` / `restoreDates`: regenera foto.jpg desde original.jpg (restamp sin tocar el original), recalcula
    incidencias y periodos, reescribe metadatos de las demás fotos de la incidencia. Los metadatos del original se escriben siempre
    con `comoCapturada()` (su EXIF conserva la fecha real). En el ZIP «Original» sin sello, una foto editada sale con los mismos
    bytes de imagen y metadatos de la foto (fecha elegida + XMP con la real).
  - **Transparencia**: EXIF DateTimeOriginal y sello = fecha elegida (sello sin marca); XMP `geofoto:fecha_captura_real`,
    `geofoto:fecha_editada=true`, `geofoto:fecha_editada_en`; GPS timestamp = hora de los satélites (o la real). Manifiesto:
    `fotos[].fecha_editada/fecha_captura_real/fecha_editada_en` + `fotos_con_fecha_editada[]`; LEEME_PARA_IA.md lista las
    editadas; índice CSV/XLSX con columna «Fecha de captura real (si se editó)».
  - **Orden cronológico**: galería, ZIP, manifiesto e incidencias por fecha de la foto (a igual hora, N°). Los N° no cambian.
  - **UI**: ficha de la foto: «Editar fecha y hora» (DatePicker → TimePicker de Material3, vista previa), indicador «fecha
    editada» con la fecha real, «Restaurar fecha original». Galería de la obra: mantener pulsada = seleccionar varias →
    «Ajustar fecha y hora (n)». Datos del lote: «Ajustar fecha y hora». Diálogo en bloque: «Misma fecha» (conserva horas) o
    «Desplazar» (+ adelantar / − atrasar días/horas/min), vista previa de la primera, restaurar (ui/geo/GeoFechaDialogs.kt).
  - **Corrección**: el EXIF GPSTimeStamp NUNCA se escribía (ExifInterface solo acepta «HH:mm:ss»; la forma racional se descartaba).
  - Tests: geo/GeoFechaTest (Robolectric): individual, bloque desplazar y misma fecha, orden y periodo, incidencias, metadatos
    exportados (ZIP con/sin sello/para_ia, manifiesto, LEEME, CSV/XLSX, compartir), GPS timestamp, original intacto, restaurar,
    db.json antiguo, lógica pura. Verificado: testDebugUnitTest assembleDebug → 797 tests, 11 omitidos, 0 fallos; APK debug compila.

- 2026-12-04: libre-geofecha integrado; Libre 1.11.0 (versionCode 12) entregado. 797 tests, 11 omitidos, 0 fallos. Editar fecha y hora (individual/bloque) con fecha real en XMP/manifiesto; corregido GPS timestamp EXIF.


## En curso (2026-12-05): Foto GPS — menú ⋮, sin últimos lotes, filtros plegables, zoom galería
- Agente en worktree, rama `libre-geomenu` (desde libre 8dcd518). Notas: /tmp/claude-0/bench/notes_geomenu.md.
- Al terminar: merge en libre, versionCode 13 / 1.12.0, APK libre firmado.
## 2026-12-05: Foto GPS — galería tipo Telegram, etiquetas, visor tipo Samsung, cámara sencilla (rama `libre-geomenu`, agente)
- **Galería de la obra**: menú ⋮ (Exportar ZIP, Incidencias, Configurar proyecto, Filtrar, Etiquetas…) con iconos; «Últimos lotes»
  quitado (los datos del lote siguen en el visor › Datos del lote); filtros extra plegables (AnimatedVisibility, ocultos por defecto)
  con indicador de filtro activo; cuadrícula densa cuadrada (huecos 1–2 px), 3–9 columnas (defecto 4, pellizco, recordado), más
  reciente primero, cabeceras de mes fijas, botón ▲▼; miniaturas 256 px en caché (geo/GeoThumbs.kt).
- **Etiquetas de una palabra por proyecto** (geo/GeoEtiquetas.kt): normalizar/validar/sin duplicados (mayúsculas y tildes),
  db.json compatible, XMP/manifiesto (`etiquetas[]`)/CSV/XLSX/LEEME; pestañas «Todo» + una por etiqueta activa con contadores
  (recordada por proyecto); elegir en el lote (última preseleccionada, «+ Nueva»), en el visor y «Etiquetar (n)» en selección
  múltiple; pantalla «Etiquetas…» (renombrar/archivar/reordenar/eliminar, «Crear etiquetas desde partidas»).
- **Visor** (ui/geo/GeoVisor.kt): fondo negro, HorizontalPager en el mismo orden/filtro de la cuadrícula, zoom con subsampling
  (bloquea paginado y panel), toque = barras, deslizar arriba = panel de detalles con guardado inmediato (fecha + editar/restaurar,
  descripción, etiquetas, partida, periodo, Normal/Problema e incidencia, ubicación con minimapa y «Abrir en Mapas», datos EXIF,
  formato/encuadre, con/sin sello, Compartir/Eliminar/Volver a estampar). Las ediciones del panel no tocan original.jpg.
- **Cámara sencilla**: ✕, nombre, flash auto/on/off, punto GPS ±m, zoom, miniatura de la última (revisar/deshacer), disparador,
  «Siguiente (n)» solo si n>0, botón cámara del teléfono. Quitados chips Calidad/Noche/Sello, aviso de giro, Normal/Problema.
  Ajustes › Foto GPS › opciones avanzadas: forzar noche, ver sello en cámara (apagados). «Problema» se marca en el lote o el visor.
- **Cámara del teléfono** (ui/geo/GeoNativeCapture.kt + CaptureMerge.ingestaNativa): EXTRA_OUTPUT por FileProvider, original sin
  recomprimir, GPS del EXIF si es válido y reciente (≤10 min) o el mejor fix de la app; manifiesto `camara: nativa/app`,
  `origen_gps: camara/app/ninguno`; sobrevive a la muerte del proceso.
- Tests nuevos: GeoEtiquetasTest, GeoGaleriaTest, GeoEtiquetasStoreTest (Robolectric), GeoDarkThemeTest ampliado.
- Verificado: testDebugUnitTest assembleDebug → 825 tests, 11 omitidos, 0 fallos; APK debug compila. Sin cambios en gradle.properties ni versionCode.

- 2026-12-05: libre-geomenu integrado; Libre 1.12.0 (versionCode 13) entregado. 825 tests, 11 omitidos, 0 fallos. Menú ⋮, galería tipo Telegram con etiquetas, visor tipo Samsung, cámara minimalista + cámara del teléfono.

- 2026-12-05: Libre 1.12.1 (versionCode 14): quitado el nombre del proyecto de la barra de la cámara.
- En curso: rediseño del diálogo Exportar ZIP + exportar fotos seleccionadas (rama libre-geoexport).

## 2026-12-05: Foto GPS — hoja «Exportar» rediseñada + exportar/compartir las seleccionadas (rama `libre-geoexport`, agente, pendiente de integrar en libre)
Petición: «Mejora la UI de exportar y añade la opción de exportar las imágenes seleccionadas». Notas: /tmp/claude-0/bench/notes_geoexport.md.
- **Hoja «Exportar»** (ui/geo/GeoExportSheet.kt, ModalBottomSheet; sustituye al AlertDialog «Exportar ZIP»): Qué exportar
  (chips rellenos de acento con ✓ / contorno: «Seleccionadas (n)» —solo con selección y entonces preseleccionada—, Todo,
  Periodo → periodos + «Rango de fechas…» con DateRangePicker, Etiqueta → una o varias); resumen en vivo «35 fotos ·
  0 incidencias / ~48 MB → ~9 MB» (estimación sin comprimir: EstimacionTamano); Sello «Con sello | Sin sello | Ambas» y
  Calidad «HD | Estándar | Original» (SegmentosExport: segmentado M3 con la elegida rellena de acento, legible en
  claro/oscuro) con una línea de ayuda; «Más opciones ▸» (copias para IA, nombre del ZIP editable con valor por defecto
  proyecto + periodo/fecha); botón grande «Exportar N fotos» (deshabilitado si no hay fotos). Progreso y resultado (ahorro,
  Compartir / Guardar en Descargas / Listo) en la misma hoja. Recuerda sello, calidad, IA y el tipo de alcance (GeoSettings
  selloExport/paraIaExport/alcanceExport), nunca «Seleccionadas». Ajustes › Foto GPS › Compresión usa el mismo segmentado.
- **Selección múltiple de la galería**: barra con «n seleccionadas» ✕ y Compartir (n) / Exportar (n) / Etiquetar (n) / Fecha y
  hora. Compartir = fotos listas para el panel (sello, recorte, compresión de Ajustes) por ACTION_SEND_MULTIPLE, sin ZIP.
  Visor ⋮ › «Exportar esta foto».
- **GeoExport**: AlcanceExport (Todo, Periodo, PorEtiquetas, Seleccion = lista explícita de ids), photosOf/incidentsOf
  (con etiqueta/selección: solo incidencias con alguna foto exportada); store.export(pid, alcance, …) (la firma con
  ExportRange sigue). «Etiqueta» → «sello»: carpetas `con_sello/` y `sin_sello/` (antes «Con etiqueta/»), manifiesto v2
  (`copias`, `archivos`, `compresion` con claves con_sello/sin_sello; bloque `alcance` con tipo, etiquetas, fotos_ids,
  fotos_codigos, incidencias_incluidas; periodo = días de las fotos en selección/etiqueta), LEEME_PARA_IA actualizado.
- Tests: geo/GeoExportAlcanceTest (lista de ids, etiqueta, con_sello/sin_sello, LEEME, estimación, nombre del ZIP, opciones
  recordadas), GeoEtiquetasStoreTest (export de selección desde el almacén + fuentesEstimacion), GeoDarkThemeTest (hoja y
  barra de selección: contraste ≥ 4,5:1 y elegida rellena de acento ≥ 3:1 frente a las demás, claro y oscuro);
  GeoAndroidTest/GeoCompresionTest adaptados a con_sello/schema 2.
- Verificado: testDebugUnitTest assembleDebug → 837 tests, 11 omitidos, 0 fallos. Sin cambios en gradle.properties ni versionCode.

- 2026-12-05: libre-geoexport integrado; Libre 1.13.0 (versionCode 15) entregado. 837 tests, 11 omitidos, 0 fallos. Hoja Exportar nueva, exportar/compartir seleccionadas, carpetas con_sello/sin_sello (manifiesto v2).

## 2026-12-05: TEMAS — modo y color de acento elegibles (rama `libre-temas`, agente, pendiente de integrar en libre)
Petición: «Añade la función de temas: en vez de que todo sea morado, que pueda ser cambiado por el usuario en cualquier
momento y que luzca bien de día y de noche». Notas: /tmp/claude-0/bench/notes_temas.md.
- **Ajustes › Apariencia** (grupo nuevo arriba del todo, fila «Tema y color · Sistema · Azul»; ui/settings/AppearanceSection.kt):
  vista previa en vivo (barra, chips, tarjeta, interruptor, botón), **Modo** Sistema | Claro | Oscuro (segmentado),
  **Color de acento** con muestras circulares y ✓ (Dinámico —solo Android 12+—, Azul, Verde obra, Naranja seguridad, Rojo,
  Turquesa, Grafito, Morado) y **Negro puro (AMOLED)**. Se aplica al instante (MainActivity/ScanForResultActivity leen los
  ajustes de DataStore como estado; las barras del sistema cambian de iconos claros/oscuros con el modo).
- **Paletas** (ui/theme/Palettes.kt): esquemas claro y oscuro completos (primary, onPrimary, contenedores, secondary,
  tertiary, inversePrimary) GENERADOS con material-color-utilities (materialyoucolor 3.1, HCT) desde la semilla, tonos M3
  (claro primary T44 / oscuro T80, onPrimary T100 / T20). Script: /tmp/claude-0/bench/temas/gen2.py. Por defecto **Azul**.
  Neutros comunes (Color.kt): claro #F2F2F7/blanco; oscuro nuevo #131316/#1F1F23; AMOLED #000/#121214; pantallas de foto
  (ForcedDarkTheme: cámara, editor, visor) #000/#1C1C1E con el acento oscuro de la paleta (LocalDarkAccent).
- Prefs: `accent_palette` (nombre del enum) y `pure_black`; el antiguo `dynamic_color=true` migra a Dinámico.
- Colores fijos sustituidos: texto/iconos blancos sobre el acento → onAccent (Listo del editor, Editar del visor, ✓ de
  selección de Revisión, icono de permiso de cámara, IconTile con el acento); acción de las barras de aviso (antes #9D97FF
  morado) → inversePrimary; colorAccent de la ventana #0064D2; fondo de ventana oscuro #131316. Se mantienen fijos los
  colores con significado (rojo de error, verde/ámbar/rojo del GPS, amarillo de la cámara, sello, mapa, iconos de categoría
  de Ajustes) y el icono de la app.
- Tests: ui/theme/ThemePalettesTest (WCAG ≥ 4,5:1 por paleta × claro/oscuro/negro puro en onPrimary/primary,
  onSurface/surface, onSurfaceVariant/surface, onPrimaryContainer/primaryContainer y más; pantallas de foto),
  ThemePersistenceTest (DataStore + migración), ui/settings/AppearanceSettingsTest (tocar muestra/modo cambia el tema al
  instante), GeoDarkThemeTest ampliado (hoja Exportar, pestañas y botón Escanear rellenos con el acento de CADA paleta).
  Capturas: screenshots/ThemesScreenshotTest (-Pscreenshots=DIR).
- Verificado: testDebugUnitTest assembleDebug → 851 tests (837 + 14 nuevos), 11 omitidos, 0 fallos. Capturas (14, Apariencia
  e Inicio en azul/naranja/verde/grafito/morado, claro/oscuro/AMOLED): /tmp/claude-0/-home-user/fd1fa83a-ce0b-5e57-90bd-06b9887dce8c/scratchpad/temas/.
  Sin cambios en gradle.properties ni versionCode. Sin probar en dispositivo real (Material You real, barras del sistema).

- 2026-12-05: libre-temas integrado; Libre 1.14.0 (versionCode 16) entregado. 851 tests, 11 omitidos, 0 fallos. Ajustes › Apariencia: modo Sistema/Claro/Oscuro, 8 paletas (Azul por defecto), negro puro.


## En curso (2026-12-05): Bóveda segura con huella
- Documentos esenciales cifrados (AES-GCM, clave en Keystore con autenticación), BiometricPrompt, FLAG_SECURE, fuera de backups y de PinDesk.
- Agente en worktree, rama `libre-boveda` (desde libre a60da1d). Notas: /tmp/claude-0/bench/notes_boveda.md.
- Al terminar: merge en libre, versionCode 17 / 1.15.0, APK libre firmado.
## 2026-12-05: BÓVEDA — documentos esenciales cifrados con huella (rama `libre-boveda`, agente, pendiente de integrar en libre)
Petición: «Añádele una función que permita separar mis cosas esenciales, como mi DNI y otros documentos, asegurados, y
entrar con mi huella». Nombre en la UI: **Bóveda** (siempre). Notas: /tmp/claude-0/bench/notes_boveda.md.
- **Acceso**: fila «Bóveda» con candado en Inicio (encima de Obras/Recientes; oculta al buscar) y en el menú •••; Ajustes ›
  Privacidad › Bóveda. Al entrar pide BiometricPrompt (BIOMETRIC_STRONG, o + DEVICE_CREDENTIAL si «Permitir el PIN del
  teléfono»). Sin bloqueo seguro (o «solo huella» sin huellas) lo explica y ofrece «Abrir ajustes de seguridad»; nunca abre
  sin protección. Bloqueo: al pasar a segundo plano (MainActivity.onStop; no durante la huella ni el selector de «Exportar
  PDF»), por inactividad (Inmediato = al salir de la Bóveda o 30 s sin tocar; 1 min; 5 min; reloj en VaultManager) y con
  «Bloquear». Al bloquear: DEK a ceros, lista/miniaturas fuera de memoria, cacheDir/vault_tmp borrado.
- **Pantallas** (ui/vault/VaultScreen.kt, ruta `vault?settings=`): crear (explicación, «Permitir el PIN», clave de
  recuperación generada con «Copiar» marcado como sensible y «La he guardado», o «Crear sin clave» con aviso), bloqueada
  (Desbloquear, «Usar la clave de recuperación»), lista en cuadrícula con miniaturas descifradas EN MEMORIA, categorías
  DNI/Pasaporte/Licencia/Títulos/Contratos/Salud/Otros (sugerida por modo y nombre), menú por documento: Ver (visor con
  páginas y zoom), Renombrar, Categoría, Compartir PDF (aviso «sin cifrar»), Exportar PDF (aviso + selector del sistema),
  Sacar de la Bóveda, Eliminar. Barra: «Escanear DNI» y «Escanear». Ajustes › Bóveda: bloqueo automático, Permitir el PIN
  (re-envuelve la DEK con una clave nueva), clave de recuperación (crear nueva / quitar), Restablecer (doble confirmación,
  la segunda escribiendo BORRAR). FLAG_SECURE en toda la Bóveda y en cámara/revisión/editor/exportar de un escaneo que va
  a ella (sin capturas; Recientes en negro).
- **Mover a la Bóveda** (menú de cada documento en Inicio; no hay selección múltiple en la app): renderiza procesados y
  miniaturas, cifra TODA la carpeta (doc.json, originales, procesados, miniaturas, OCR, capas, Jev…) y solo después la borra
  sobrescribiendo (SecureDelete) + caché de Coil (memoria y disco) + PDF/imágenes compartidos antes con ese nombre.
  **Sacar** hace lo inverso (descifra a files/vault_restore, renombra a documents/ID y lo adopta; restos borrados al iniciar).
- **Escanear dentro**: crea un documento OCULTO (marca `.vault_pending`; DocumentRepository.listed / getForIntegration lo
  excluyen) y abre la cámara (modo DNI o Documento). Al volver de la revisión va a la Bóveda, que lo cifra y lo borra; si
  estaba bloqueada, se cifra al desbloquear (los vacíos se descartan). Pasa por el flujo normal (cámara, DNI, editor) porque
  el procesado necesita archivos: esos intermedios se borran al cifrar.
- **Privacidad**: Inicio, búsqueda y selector de fondos del álbum usan `listed`; ScanForResultActivity (Adjuntar, EDIT de
  PinDesk) usa `getForIntegration`; FileProvider no expone files/vault; backup_rules y data_extraction_rules excluyen
  `vault/` y `vault_restore/` (nube y transferencia). Sin widgets ni accesos directos en la app.
- Código: vault/VaultCrypto.kt, RecoveryKey.kt, KeyPolicy.kt, KeystoreMasterKey.kt, VaultStore.kt, VaultMover.kt,
  VaultManager.kt, VaultModels.kt, SecureDelete.kt; data/VaultVisibility.kt; ui/vault/VaultScreen.kt, VaultAuth.kt,
  VaultActions.kt. Dependencia nueva: androidx.biometric 1.1.0; MainActivity pasa a FragmentActivity.
- Tests (36 nuevos, vault/*Test): cifrado por bloques (tamaños límite), integridad GCM (bit alterado, truncado en límite de
  bloque, alargado, bloques reordenados, otro contexto/clave), PBKDF2 contra RFC 7914 y el JDK, envoltura de la DEK con la
  recuperación, crear/bloquear/desbloquear con clave en memoria (inyectada como Cipher), nombres/OCR no en claro en disco,
  temporal borrado al bloquear, inactividad 1/5 min/inmediato, recuperación + nueva clave (la vieja ya no abre), mover
  borra original y miniaturas, sacar devuelve los mismos bytes, pendientes cifrados/vacíos descartados, lista/búsqueda/
  integración sin la Bóveda, reglas de backup, política de claves por API.

### Diseño de seguridad de la Bóveda
- **Cripto**: DEK aleatoria AES-256 (solo en memoria mientras está abierta). Archivos: AES-256-GCM por bloques de 64 KiB
  (tipo STREAM: nonce = prefijo aleatorio de 64 bits ‖ contador; AAD = cabecera ‖ contexto «item:ID/blob:X» ‖ contador ‖
  último), así no se pueden alterar, truncar, reordenar ni intercambiar blobs. Índice (títulos, categorías, rutas) cifrado;
  blobs con nombres aleatorios.
- **Clave maestra**: AES-256-GCM del Android Keystore (StrongBox si existe), `setUserAuthenticationRequired(true)`; envuelve
  la DEK (keys.json = IV ‖ DEK cifrada, AAD fija). Política (KeyPolicy): por uso con CryptoObject siempre que se puede
  (solo huella en cualquier API; huella o PIN en Android 11+ con `setUserAuthenticationParameters(0, STRONG|CREDENTIAL)`);
  Android 7-10 con PIN: ventana de 15 s (el Keystore no admite PIN por uso) y la clave se usa en el acto.
  `setInvalidatedByBiometricEnrollment`: true en «solo huella» (quien sepa el PIN no puede añadir su huella y entrar), false
  con PIN permitido (el PIN ya abre: invalidar solo arriesgaría los datos).
- **Recuperación**: clave de 24 símbolos Crockford (120 bits) GENERADA por la app; PBKDF2-HMAC-SHA256 (120 000 iteraciones,
  sal de 16 B) → AES-256-GCM que envuelve la misma DEK. Si la clave del Keystore se invalida (KeyPermanentlyInvalidated:
  huella nueva en «solo huella», bloqueo quitado o cambiado en algunos equipos, restablecimiento) se muestra un aviso claro y
  se abre con la clave de recuperación; luego se crea otra clave del Keystore y se re-envuelve la DEK. Sin clave de
  recuperación (se avisa al crear y al quitarla) esos datos se pierden: solo queda «Restablecer».
- **Modelo de amenazas**: protege frente a quien coge el teléfono desbloqueado (pide huella/PIN), copias de seguridad
  (excluida), otras apps (almacenamiento privado + FileProvider sin la carpeta), capturas/Recientes (FLAG_SECURE), y robo
  del almacenamiento (cifrado con clave atada al hardware y a la autenticación).
- **Limitaciones**: root/malware con privilegios puede leer la memoria del proceso mientras está abierta o enganchar la
  app; un servicio de accesibilidad malicioso puede leer la pantalla (FLAG_SECURE no lo impide) o la clave de recuperación
  al mostrarse; quien conozca el PIN abre la Bóveda si se permite el PIN; la JVM no garantiza borrar copias de la DEK
  (SecretKeySpec, GC); en flash el borrado seguro es «mejor esfuerzo» (la FBE de Android protege los bloques huérfanos); lo
  compartido o exportado sale SIN cifrar (con aviso); el PDF temporal de «Compartir» se conserva 3 min tras salir para que la
  otra app lo lea (y se borra al iniciar); PdfBox puede usar cacheDir/pdfbox al generar el PDF (se vacía al iniciar);
  mientras se escanea dentro, las páginas pasan por el disco sin cifrar hasta guardarse (pantallas con FLAG_SECURE, ocultas).
- **Si se pierde la huella o el PIN**: con PIN permitido, el PIN del teléfono sigue abriendo (y viceversa). Si el usuario
  cambia el PIN, la clave sigue valiendo en la mayoría de equipos; si Android la invalida (o al quitar el bloqueo de
  pantalla), hace falta la clave de recuperación. Sin ella, no hay forma de recuperar los documentos (por diseño: nadie,
  ni la app, tiene otra copia de la DEK). Desinstalar la app o borrar sus datos borra la Bóveda (no va en las copias).
- Verificado: testDebugUnitTest assembleDebug → 887 tests (851 + 36), 11 omitidos, 0 fallos (PlayPolicyTest incluido). Sin cambios en gradle.properties ni versionCode.
- Pendiente: probar en móvil real (BiometricPrompt con CryptoObject en API 30+, ventana en API 24-29, StrongBox, onStop
  durante el PIN en API < 30, invalidación al añadir huella).

- 2026-12-05: libre-boveda integrado; Libre 1.15.0 (versionCode 17) entregado. 887 tests, 11 omitidos, 0 fallos. Bóveda cifrada con huella/PIN y clave de recuperación.


## En curso (2026-12-13): revisión completa y mejora continua
- Contenedor nuevo: SDK reinstalado. FALTA la llave de firma libre (libre-keystore.jks + keystore-libre.properties): pedida al usuario; sin ella no se firma el APK release.
- To-do priorizada en docs/TODO_MEJORAS.md (A: inicio/ajustes/bóveda, B: escáner/editor/álbum/PDF, C: Foto GPS).
- Agentes en worktrees: ramas libre-mejora-inicio, libre-mejora-escaner, libre-mejora-geo. Notas: /tmp/claude-0/bench/notes_mejora_<área>.md.

### Foto GPS — rama libre-mejora-geo (2026-12-13)
- Implementada la sección C de docs/TODO_MEJORAS.md (C1–C40 salvo C17/C38, y C32/C36 y la parte de notificación de C33).
- Cámara: vigilante de imagen (PreviewWatchdog en CameraEngine, API añadida: previewStreaming, diagnostico, retry, capture con onStarted) con plan B sin extensión / sin análisis, «Abriendo cámara…», «Reintentar», «Cámara del teléfono»; modo noche automático con salida (NocheAuto) y luna manual; rotación relativa para tabletas.
- Datos: registro al instante con GPS pendiente, recuperación tras muerte del proceso (recoverPending), exportar espera al procesado, textos del visor guardados al salir, borrar con deshacer.
- GPS: FiltroGps (ventana 15 s, saltos, promedio quieto, simulada), posición antigua/baja precisión marcadas.
- Galería/visor: columnas por ancho, miniaturas 512 px, panel lateral en horizontal/tableta, minimapa con hueco fijo, «sin sello» recortado, imePadding y ancho máximo 720 dp.
- Exportar: cancelable (borra el ZIP), JPEG STORED con CRC, limpieza de temporales > 24 h.
- Tests nuevos: PreviewWatchdogTest, FiltroGpsTest, GeoCamaraLogicaTest, BorradorTextosTest, GeoRecuperacionTest, GeoColumnasTest.
- Pendiente: probar en dispositivo real (vigilante, plan B, noche automática, tabletas).
- Verificado: testDebugUnitTest assembleDebug → 920 tests (887 + 33 nuevos), 11 omitidos, 0 fallos. Sin cambios en gradle.properties, versionCode ni app/build.gradle.kts.
### Mejora de Inicio, Ajustes y Bóveda (rama `libre-mejora-inicio`, 2026-12-13)
- Implementada la sección A de `docs/TODO_MEJORAS.md` (A1–A38, todos los P0/P1 y los P2 razonables).
- Novedades: helper adaptativo `ui/components/Adaptive.kt` (clases de ventana, ancho máximo, insets laterales);
  Inicio con cuadrícula adaptativa, selección múltiple, eliminar con «Deshacer», orden y vista persistentes
  (`home_prefs`), último modo de escaneo; Bóveda sin bloqueo durante operaciones largas, visor con paginador y zoom,
  cachés acotadas, sin doble huella al escanear dentro; alertas desplazables; Ajustes con valores reales,
  lista y detalle en tablets, PinDesk y licencia legible; errores en español (`userMessage`).
- No hecho: lista y detalle en la Bóveda (decisión de privacidad). A35 sin cambio (ya correcto).
- Notas: `/tmp/claude-0/bench/notes_mejora_inicio.md`. Pendiente: fusionar en `libre` y probar en dispositivo.
### Mejora del escáner (rama libre-mejora-escaner, 2026-12-13)
- Hecho (docs/TODO_MEJORAS.md §B): P0 B5, B13, B19, B28. P1: B1/B2/B3 en pantallas propias, B6, B8, B9, B10, B14, B15, B20, B21, B25, B26, B29, B30, B31, B35, B40. P2: B4, B11, B12, B16, B17, B18, B22, B23, B24, B27, B32, B33, B34, B36, B37, B38, B39, B42, B43, B44.
- No hecho: B7 (lo hace A16, Inicio). B41 (prioridad de hilos según la interacción): necesita señales de scroll/gestos desde la UI compartida (ui/components); con B40 y B42 ya se corta el trabajo obsoleto y se baja la carga en caliente.
- Para el agente A: degradado de FloatingBar en horizontal y `minimumInteractiveComponentSize` dentro de IconCircleButton (ui/components); llamar `CaptureJournal.recover(container)` también desde Inicio.
- Novedades técnicas: AutoCaptureGate (autocaptura por tiempo), EditHistory (deshacer general), CaptureJournal (capturas huérfanas), PendingCaptures, ExportJobs + ExportKeeperWorker (WorkManager, notificación con Cancelar), Par.Token (cancelación cooperativa), EditorDraftStore, UserError, LensStep 52 MP en gama alta, DevicePerf con onTrimMemory y estado térmico.
- Verificado: testDebugUnitTest assembleDebug → 922 tests (887 + 35), 11 omitidos, 0 fallos. Sin cambios en el manifiesto, gradle.properties, versionCode ni app/build.gradle.kts. Sin probar en un móvil real.

- 2026-12-13: las 3 áreas de mejora (A inicio, B escáner, C Foto GPS) integradas en libre (13fc470). Suite: 975 tests, 11 omitidos, 0 fallos; APK debug OK. Pendiente: firmar 1.16.0 (versionCode 18) cuando el usuario reenvíe libre-keystore.jks + keystore-libre.properties. Entorno: Robolectric necesita el mirror en ~/.gradle/init.d (tasks.withType(Test) systemProperty); pdfsqueeze necesita cargo-ndk + rustup targets android.

### Revisión visual con capturas (rama libre-capturas, 2026-12-13)
- Nuevo `screenshots/RevisionCompletaScreenshotTest.kt`: 75 pantallas (Inicio, Ajustes, Apariencia, Bóveda, Revisión, visor, Editor, Editar DNI, Álbum, Exportar, Comprimir PDF, cámara, Foto GPS completo y estados de su cámara) en móvil vertical y horizontal y en tablet, claro y oscuro, varias paletas. Solo imágenes sintéticas. `EditorFrame` se extrajo de EditorScreen para poder capturarlo sin OpenCV.
- 10 arreglos visuales pequeños (docs/TODO_MEJORAS.md §D, [x]); los problemas que quedan van como [ ] en §D.
- Capturas fuera del repo: /tmp/claude-0/-home-user/fd1fa83a-ce0b-5e57-90bd-06b9887dce8c/scratchpad/capturas (hojas hoja_*.png, pares antes_despues/).
- Verificado: testDebugUnitTest assembleDebug → 975 tests, 11 omitidos, 0 fallos; APK debug OK. Sin cambios en gradle.properties ni versionCode. Pendiente: fusionar en libre.

### Revisión visual, ronda 2 (rama libre-visual2, 2026-12-13)
- Hechos todos los pendientes de docs/TODO_MEJORAS.md §D: cabeceras compactas con poca altura (`LargeTitleHeader(compact)`, por defecto con `isCompactHeight`; Inicio con título + búsqueda + ••• en una fila y la Bóveda como píldora), visor sin degradado y con el paginador al lado en horizontal (`ViewerPagerOverlay`), Exportar (documento y Foto GPS) en dos columnas en horizontal, rail del álbum en dos columnas y título en 2 líneas en vertical, iconos vectoriales en la cámara de Foto GPS (`RoundIcon(ImageVector)`), detalle de Ajustes en tablet más ancho y alineado, «Tamaño del DNI» en 2 líneas, estimación de Foto GPS sin flecha que sube («~4,8 MB» o «~8,4 MB · ahorra ~26 MB (−75 %)»), herramientas de Editar DNI en `FlowRow` (y más compacto en horizontal), panel lateral del editor en tablet (pestañas arriba + tarjeta, miniaturas mayores), «Fotos sin datos» en una línea en horizontal.
- `geo_menu_vertical` estabilizado: la captura solo dibuja ventanas de la actividad actual (no las huérfanas de pruebas anteriores).
- Capturas fuera del repo: /tmp/claude-0/-home-user/fd1fa83a-ce0b-5e57-90bd-06b9887dce8c/scratchpad/capturas2 (hojas hoja_*.png, pares antes_despues/*_par.png, scripts hojas.py/par.py).
- Verificado: testDebugUnitTest assembleDebug → 975 tests, 11 omitidos, 0 fallos. Sin cambios en gradle.properties ni versionCode. Pendiente: fusionar en libre.

- 2026-12-13: revisión visual ronda 1 (1197f0e) y 2 (c83459b) integradas en libre: 75 capturas Robolectric, 22 arreglos de diseño. Capturas en scratchpad/capturas y capturas2 (fuera del repo). 975 tests OK. Sigue pendiente la llave de firma para el APK 1.16.0.

- 2026-12-13: Libre 1.16.0 (versionCode 18) firmado con LLAVE NUEVA (libre-keystore-2.jks, alias libre; la anterior se perdió en el cambio de contenedor y el usuario tampoco la tenía). Requiere desinstalar la versión anterior. Llave enviada al usuario; está en scratchpad/libre (efímero). 975 tests OK.

## iOS / iPadOS (desde 2026-12-23)
- Petición del usuario: versión iOS/iPadOS del escáner basada en el escáner nativo de iOS (VisionKit) pero con valor añadido (más filtros, OCR, firma, DNI, PDF con contraseña…) + Foto GPS (fotos georreferenciadas).
- Proyecto SwiftUI en `ios/` (XcodeGen `ios/project.yml`, iOS 17+, sin dependencias). Sin Mac aquí: compila GitHub Actions (`.github/workflows/ios.yml` → `ios/scripts/ci.sh todo`: pruebas, capturas en simulador iPhone/iPad con `CapturasUITests` en modo demo `-demo -pantalla <id>`, IPA sin firmar). Artefacto `ios-resultados`.
- Rama `ios-base`: base (pestañas Documentos/Foto GPS/Bóveda/Ajustes, temas, Bóveda con Face ID y protección completa, Ajustes). CI verde (run 51222592440).
- 2026-12-23: Escáner (ios-escaner 6940588, 38 pruebas) y Foto GPS (ios-geo f3d0bc1, 19 pruebas) terminados y fusionados en ios-base y en libre. CI integrado verde (run 51251267900): 57 pruebas, 76 capturas, IPA sin firmar 1,8 MB. iOS 1.0.0 enviado al usuario (usa Sideloadly con Apple ID gratuito). Notas: /tmp/claude-0/bench/notes_ios_escaner.md y notes_ios_geo.md.
- iOS 1.0.1 (2026-12-23): Foto GPS con referencia (sello) visible en galería, visor y exportación, igual que el StampRenderer de Android: fecha/hora, UTM (GeoUTM.swift, Krüger 6.º orden), coordenadas decimal+GMS, lugar, minimapa MKMapSnapshotter cacheado en <proyecto>/mapas, logos de obra y entidad opcionales por proyecto (<proyecto>/logos). Original intacto; derivado sellado en <proyecto>/sellado/<id>-<hash>.jpg. Visor: botón «Ver original sin sello». Cámara siempre limpia. Rama ios-geo 7720bca (CI 51434522962), mergeada en libre.
- Android Libre 1.17.0 (versionCode 19, 2026-12-25): sello igual que iOS: zona «UTM 18 Sur» (antes 18L), nueva línea de coordenadas decimal + GMS (W/E, LatLonFormat.stampCoords) con interruptor por proyecto (StampFields.coords). Firmado con libre-keystore-2.
- Pendiente iOS: probar en iPhone real (cámara VisionKit/AVFoundation, GPS, Live Text, OCR, PencilKit, guardar en Fotos); anotaciones no se reproyectan si se recorta después; arrastrar para seleccionar en Foto GPS; edición de fecha en lote; en horizontal el botón flotante Escanear / Crear documento (DNI) tapa algo de contenido. Las capturas horizontales del simulador salen giradas 90° (se enderezan al hacer las hojas).
- Instalar en iPhone: el IPA sale sin firmar; hay que firmarlo con un Apple ID (Sideloadly/AltStore, caduca a los 7 días con cuenta gratuita) o con cuenta de desarrollador (99 $/año, TestFlight/App Store).
