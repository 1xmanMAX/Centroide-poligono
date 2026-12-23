import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// Inicio del Escáner: rejilla de documentos, búsqueda (también en el texto OCR), favoritos, selección múltiple
/// e importación (cámara de VisionKit, Fotos con detección de documento, Archivos PDF/imagen).
struct ScannerHomeView: View {
    @ObservedObject private var store = DocumentStore.shared
    @EnvironmentObject private var boveda: VaultStore
    @State private var ruta: [RutaEscaner] = ScannerDemo.rutaInicial()
    @State private var busqueda = ""
    @AppStorage("pref.docs.orden") private var orden = OrdenDocs.fecha.rawValue
    @State private var soloFavoritos = false
    @State private var etiqueta: String?
    @State private var seleccionando = false
    @State private var seleccion: Set<UUID> = []
    @State private var escanear = false
    @State private var verFotos = false
    @State private var fotos: [PhotosPickerItem] = []
    @State private var verArchivos = false
    @State private var renombrando: Documento?
    @State private var nuevoNombre = ""
    @State private var compartir: URLsCompartidas?
    @State private var confirmarBorrado = false
    @State private var confirmarBoveda = false
    @State private var ocupado: String?
    @State private var aviso: String?
    @State private var exito = 0

    private let columnas = [GridItem(.adaptive(minimum: 150, maximum: 230), spacing: 16, alignment: .top)]

    private var lista: [Documento] {
        var l = store.documentos.filter { $0.coincide(busqueda) }
        if soloFavoritos { l = l.filter(\.favorito) }
        if let etiqueta { l = l.filter { $0.etiquetas.contains(etiqueta) } }
        switch OrdenDocs(rawValue: orden) ?? .fecha {
        case .fecha: l.sort { $0.fecha > $1.fecha }
        case .nombre: l.sort { $0.nombre.localizedStandardCompare($1.nombre) == .orderedAscending }
        case .paginas: l.sort { $0.paginas.count > $1.paginas.count }
        }
        return l
    }

    private var etiquetas: [String] { Array(Set(store.documentos.flatMap(\.etiquetas))).sorted() }

    var body: some View {
        NavigationStack(path: $ruta) {
            contenido
                .navigationTitle("Documentos")
                .searchable(text: $busqueda, prompt: "Buscar en nombres y texto")
                .toolbar { barra }
                .safeAreaInset(edge: .bottom) { barraInferior }
                .navigationDestination(for: RutaEscaner.self) { r in
                    switch r {
                    case .documento(let id): DocumentDetailView(docId: id, ruta: $ruta)
                    case .editor(let d, let p, let h): PageEditorView(docId: d, paginaId: p, herramienta: h)
                    case .dni: IDCardView(ruta: $ruta)
                    }
                }
        }
        .fullScreenCover(isPresented: $escanear) {
            DocumentCameraView(onFinish: { imgs in
                escanear = false
                Task { await crear(imagenes: imgs, detectar: false) }
            }, onCancel: { escanear = false })
            .ignoresSafeArea()
        }
        .photosPicker(isPresented: $verFotos, selection: $fotos, maxSelectionCount: 30, matching: .images)
        .onChange(of: fotos) { _, items in
            guard !items.isEmpty else { return }
            fotos = []
            Task { await importarFotos(items) }
        }
        .fileImporter(isPresented: $verArchivos, allowedContentTypes: [.pdf, .image], allowsMultipleSelection: true) { r in
            if case .success(let urls) = r { Task { await importarArchivos(urls) } }
        }
        .sheet(item: $compartir) { c in ShareSheet(items: c.urls).presentationDetents([.medium, .large]) }
        .alert("Renombrar", isPresented: Binding(get: { renombrando != nil }, set: { if !$0 { renombrando = nil } })) {
            TextField("Nombre", text: $nuevoNombre)
            Button("Guardar") { if let d = renombrando { store.renombrar(d.id, a: nuevoNombre) }; renombrando = nil }
            Button("Cancelar", role: .cancel) { renombrando = nil }
        }
        .confirmationDialog("¿Borrar \(seleccion.count == 1 ? "1 documento" : "\(seleccion.count) documentos")?",
                            isPresented: $confirmarBorrado, titleVisibility: .visible) {
            Button("Borrar", role: .destructive) {
                store.eliminar(seleccion)
                seleccion = []
                seleccionando = false
            }
        } message: { Text("Se borran también los originales. No se puede deshacer.") }
        .confirmationDialog("Mover a la Bóveda", isPresented: $confirmarBoveda, titleVisibility: .visible) {
            Button("Mover \(seleccion.count) a la Bóveda") { Task { await moverABoveda() } }
        } message: { Text("Se guardan como PDF cifrado por iOS y protegido con Face ID, y se quitan de Documentos.") }
        .trabajando(ocupado)
        .avisoFlotante($aviso)
        .sensoryFeedback(.success, trigger: exito)
    }

    // MARK: Contenido

    @ViewBuilder private var contenido: some View {
        if store.documentos.isEmpty {
            vacio
        } else if lista.isEmpty {
            ContentUnavailableView.search(text: busqueda)
        } else {
            ScrollView {
                if !etiquetas.isEmpty || store.documentos.contains(where: \.favorito) { chips }
                LazyVGrid(columns: columnas, spacing: 20) {
                    ForEach(lista) { d in celda(d) }
                }
                .padding(.horizontal)
                .padding(.bottom, 12)
            }
            .background(Color(.systemGroupedBackground))
        }
    }

    private var vacio: some View {
        ScrollView {
            VStack(spacing: 18) {
                ZStack {
                    Circle().fill(.tint.opacity(0.12)).frame(width: 150, height: 150)
                    Image(systemName: "doc.viewfinder")
                        .font(.system(size: 64, weight: .light))
                        .foregroundStyle(.tint)
                }
                .padding(.top, 40)
                Text("Escanea tu primer documento").font(.title2.bold()).multilineTextAlignment(.center)
                Text("Recorte automático, 12 filtros, texto buscable (OCR), firma y PDF con contraseña. Todo se procesa en tu dispositivo.")
                    .font(.callout).foregroundStyle(.secondary).multilineTextAlignment(.center).frame(maxWidth: 440)
                VStack(alignment: .leading, spacing: 12) {
                    ventaja("crop", "Recorte y perspectiva automáticos, también desde Fotos")
                    ventaja("text.viewfinder", "Busca por el texto de dentro de tus documentos")
                    ventaja("person.text.rectangle", "Copia de DNI a tamaño real con marca de agua")
                }
                .padding(18)
                .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .frame(maxWidth: 440)
            }
            .padding()
            .frame(maxWidth: .infinity)
        }
        .background(Color(.systemGroupedBackground))
    }

    private func ventaja(_ icono: String, _ t: String) -> some View {
        Label { Text(t).font(.subheadline) } icon: { Image(systemName: icono).foregroundStyle(.tint) }
    }

    private var chips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                chip("Todos", icono: nil, activo: !soloFavoritos && etiqueta == nil) { soloFavoritos = false; etiqueta = nil }
                chip("Favoritos", icono: "star.fill", activo: soloFavoritos) { soloFavoritos.toggle() }
                ForEach(etiquetas, id: \.self) { e in
                    chip(e, icono: "tag", activo: etiqueta == e) { etiqueta = etiqueta == e ? nil : e }
                }
            }
            .padding(.horizontal)
            .padding(.vertical, 6)
        }
    }

    private func chip(_ t: String, icono: String?, activo: Bool, accion: @escaping () -> Void) -> some View {
        Button(action: { withAnimation(.snappy) { accion() } }) {
            HStack(spacing: 5) {
                if let icono { Image(systemName: icono).imageScale(.small) }
                Text(t)
            }
            .font(.subheadline.weight(.medium))
            .padding(.horizontal, 14).padding(.vertical, 7)
            .foregroundStyle(activo ? AnyShapeStyle(Color.white) : AnyShapeStyle(.primary))
            .background(activo ? AnyShapeStyle(.tint) : AnyShapeStyle(Color(.secondarySystemGroupedBackground)), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(activo ? .isSelected : [])
    }

    private func celda(_ d: Documento) -> some View {
        let sel = seleccion.contains(d.id)
        return Button {
            if seleccionando {
                if sel { seleccion.remove(d.id) } else { seleccion.insert(d.id) }
            } else {
                ruta.append(.documento(d.id))
            }
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                ZStack {
                    Color(.secondarySystemGroupedBackground)
                    if let p = d.paginas.first {
                        PaginaRender(docId: d.id, pagina: p, maxLado: ScanRender.ladoMiniatura, modo: .fill)
                    }
                }
                .aspectRatio(0.75, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay {
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(sel ? AnyShapeStyle(.tint) : AnyShapeStyle(Color.primary.opacity(0.08)), lineWidth: sel ? 3 : 1)
                }
                .shadow(color: .black.opacity(0.08), radius: 6, y: 3)
                .overlay(alignment: .topTrailing) {
                    if seleccionando {
                        Image(systemName: sel ? "checkmark.circle.fill" : "circle")
                            .font(.title2)
                            .foregroundStyle(sel ? AnyShapeStyle(.tint) : AnyShapeStyle(Color.white))
                            .background(Circle().fill(sel ? Color.white : Color.black.opacity(0.25)))
                            .padding(8)
                    } else if d.favorito {
                        Image(systemName: "star.fill")
                            .font(.caption.bold())
                            .foregroundStyle(.yellow)
                            .padding(6)
                            .background(.ultraThinMaterial, in: Circle())
                            .padding(8)
                    }
                }
                .overlay(alignment: .bottomLeading) {
                    HStack(spacing: 4) {
                        Image(systemName: "doc.on.doc")
                        Text("\(d.paginas.count)")
                        if d.paginas.contains(where: { !($0.textoOCR ?? "").isEmpty }) {
                            Image(systemName: "text.viewfinder").padding(.leading, 2)
                        }
                        if store.procesando.contains(d.id) { ProgressView().controlSize(.mini) }
                    }
                    .font(.caption2.weight(.semibold))
                    .padding(.horizontal, 7).padding(.vertical, 4)
                    .background(.ultraThinMaterial, in: Capsule())
                    .padding(8)
                }
                VStack(alignment: .leading, spacing: 2) {
                    Text(d.nombre).font(.subheadline.weight(.semibold)).lineLimit(2).multilineTextAlignment(.leading)
                    Text(FechaCorta.texto(d.fecha)).font(.caption).foregroundStyle(.secondary)
                }
                .padding(.horizontal, 2)
            }
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(d.nombre), \(d.paginas.count == 1 ? "1 página" : "\(d.paginas.count) páginas"), \(FechaCorta.texto(d.fecha))\(d.favorito ? ", favorito" : "")")
        .accessibilityAddTraits(sel ? .isSelected : [])
        .contextMenu { menuDocumento(d) }
    }

    @ViewBuilder private func menuDocumento(_ d: Documento) -> some View {
        Button { nuevoNombre = d.nombre; renombrando = d } label: { Label("Renombrar", systemImage: "pencil") }
        Button { store.alternarFavorito(d.id) } label: {
            Label(d.favorito ? "Quitar de favoritos" : "Favorito", systemImage: d.favorito ? "star.slash" : "star")
        }
        Button { Task { await compartirPDF([d.id]) } } label: { Label("Compartir PDF", systemImage: "square.and.arrow.up") }
        Button { seleccion = [d.id]; confirmarBoveda = true } label: { Label("Mover a la Bóveda", systemImage: "lock.shield") }
        Divider()
        Button(role: .destructive) { seleccion = [d.id]; confirmarBorrado = true } label: { Label("Borrar", systemImage: "trash") }
    }

    // MARK: Barras

    @ToolbarContentBuilder private var barra: some ToolbarContent {
        ToolbarItem(placement: .topBarLeading) {
            if !store.documentos.isEmpty {
                Button(seleccionando ? "Listo" : "Seleccionar") {
                    withAnimation { seleccionando.toggle(); seleccion = [] }
                }
            }
        }
        ToolbarItem(placement: .topBarTrailing) {
            Menu {
                Picker("Ordenar por", selection: $orden) {
                    ForEach(OrdenDocs.allCases) { Text($0.nombre).tag($0.rawValue) }
                }
                Toggle(isOn: $soloFavoritos) { Label("Solo favoritos", systemImage: "star") }
            } label: {
                Label("Ordenar", systemImage: "arrow.up.arrow.down.circle")
            }
        }
    }

    @ViewBuilder private var barraInferior: some View {
        if seleccionando {
            HStack(spacing: 0) {
                accionSel("Compartir", "square.and.arrow.up") { Task { await compartirPDF(Array(seleccion)) } }
                accionSel("Unir", "doc.on.doc") { unir() }.disabled(seleccion.count < 2)
                accionSel("Bóveda", "lock.shield") { confirmarBoveda = true }
                accionSel("Borrar", "trash", rol: .destructive) { confirmarBorrado = true }
            }
            .disabled(seleccion.isEmpty)
            .padding(.vertical, 8)
            .background(.bar)
        } else {
            HStack(spacing: 12) {
                Button {
                    if DocumentCameraView.disponible { escanear = true } else { verFotos = true }
                } label: {
                    Label("Escanear", systemImage: "doc.viewfinder")
                        .font(.headline)
                        .frame(maxWidth: 380)
                        .padding(.vertical, 8)
                }
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
                .controlSize(.large)
                .shadow(color: .black.opacity(0.18), radius: 10, y: 4)
                .accessibilityHint(DocumentCameraView.disponible ? "Abre la cámara" : "Abre Fotos")
                Menu {
                    Button { verFotos = true } label: { Label("Importar de Fotos", systemImage: "photo.on.rectangle") }
                    Button { verArchivos = true } label: { Label("Importar de Archivos", systemImage: "folder") }
                    Button { ruta.append(.dni) } label: { Label("Copia de DNI / tarjeta", systemImage: "person.text.rectangle") }
                } label: {
                    Image(systemName: "plus")
                        .font(.title3.weight(.semibold))
                        .frame(width: 50, height: 50)
                        .background(.regularMaterial, in: Circle())
                        .overlay(Circle().strokeBorder(Color.primary.opacity(0.08)))
                        .shadow(color: .black.opacity(0.12), radius: 8, y: 3)
                }
                .accessibilityLabel("Más formas de añadir")
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 8)
            .padding(.top, 4)
        }
    }

    private func accionSel(_ t: String, _ icono: String, rol: ButtonRole? = nil, _ accion: @escaping () -> Void) -> some View {
        Button(role: rol, action: accion) {
            VStack(spacing: 3) {
                Image(systemName: icono).font(.title3)
                Text(t).font(.caption2)
            }
            .frame(maxWidth: .infinity)
        }
    }

    // MARK: Acciones

    private func crear(imagenes: [UIImage], detectar: Bool) async {
        guard !imagenes.isEmpty else { return }
        ocupado = detectar ? "Detectando documento…" : "Guardando…"
        let id = UUID()
        let dir = store.carpeta(id)
        let paginas = await Importador.paginas(de: imagenes, carpeta: dir, detectar: detectar, filtro: DocumentStore.filtroPorDefecto)
        terminarCreacion(id: id, paginas: paginas)
    }

    private func terminarCreacion(id: UUID, paginas: [Pagina]) {
        ocupado = nil
        guard !paginas.isEmpty else { aviso = "No se pudo importar"; return }
        var doc = Documento(id: id, nombre: NombreAutomatico.sugerir(texto: paginas.compactMap(\.textoOCR).joined(separator: "\n"), fechaEscaneo: .now))
        doc.paginas = paginas
        store.insertar(doc)
        exito += 1
        ruta.append(.documento(id))
        if store.ocrAutomatico { store.reconocer(id) }
    }

    private func importarFotos(_ items: [PhotosPickerItem]) async {
        ocupado = "Importando fotos…"
        var imgs: [UIImage] = []
        for it in items {
            if let data = try? await it.loadTransferable(type: Data.self), let img = UIImage(data: data) { imgs.append(img) }
        }
        await crear(imagenes: imgs, detectar: true)
    }

    private func importarArchivos(_ urls: [URL]) async {
        ocupado = "Importando…"
        let id = UUID()
        let dir = store.carpeta(id)
        var paginas: [Pagina] = []
        for u in urls {
            let acceso = u.startAccessingSecurityScopedResource()
            defer { if acceso { u.stopAccessingSecurityScopedResource() } }
            if UTType(filenameExtension: u.pathExtension)?.conforms(to: .pdf) == true {
                paginas += await Importador.paginas(dePDF: u, carpeta: dir, filtro: .original)
            } else if let data = try? Data(contentsOf: u), let img = UIImage(data: data) {
                paginas += await Importador.paginas(de: [img], carpeta: dir, detectar: true, filtro: DocumentStore.filtroPorDefecto)
            }
        }
        terminarCreacion(id: id, paginas: paginas)
    }

    private func compartirPDF(_ ids: [UUID]) async {
        ocupado = "Preparando PDF…"
        var urls: [URL] = []
        for id in ids {
            guard let d = store.documento(id) else { continue }
            var o = OpcionesPDF()
            o.calidad = .porDefecto
            if let u = try? await ScanExport.pdf(d, carpeta: store.carpeta(id), opciones: o) { urls.append(u) }
        }
        ocupado = nil
        if !urls.isEmpty { compartir = URLsCompartidas(urls: urls) }
    }

    private func unir() {
        let orden = lista.map(\.id).filter(seleccion.contains)
        if let nuevo = store.unir(orden, nombre: "Unido \(NombreAutomatico.formato(.now))") {
            seleccion = []
            seleccionando = false
            exito += 1
            aviso = "Documentos unidos"
            ruta.append(.documento(nuevo.id))
        }
    }

    private func moverABoveda() async {
        ocupado = "Moviendo a la Bóveda…"
        var movidos: Set<UUID> = []
        for id in seleccion {
            guard let d = store.documento(id) else { continue }
            var o = OpcionesPDF()
            o.calidad = .porDefecto
            guard let u = try? await ScanExport.pdf(d, carpeta: store.carpeta(id), opciones: o) else { continue }
            if boveda.importar(url: u, nombre: d.nombre, categoria: ScannerDemo.categoriaBoveda(d), mover: true) != nil {
                movidos.insert(id)
            }
        }
        store.eliminar(movidos)
        ocupado = nil
        seleccion = []
        seleccionando = false
        if !movidos.isEmpty { exito += 1; aviso = "Guardado en la Bóveda" }
    }
}

// MARK: - Demo

enum ScannerDemo {
    /// Documento de 3 páginas que abren las capturas de detalle, editor y exportar.
    static var idContrato: UUID?

    static func sembrar() {
        MainActor.assumeIsolated {
            let s = DocumentStore.shared
            s.reiniciar()
            let dia: TimeInterval = 86_400
            let crema = UIColor(red: 1, green: 0.98, blue: 0.93, alpha: 1)
            let azul = UIColor(red: 0.92, green: 0.95, blue: 1, alpha: 1)

            var cert = s.crear(nombre: "Certificado de empadronamiento", imagenes: [Demo.imagenDocumento(titulo: "CERTIFICADO", lineas: 10, color: azul)],
                               filtro: .documento, textos: ["CERTIFICADO DE EMPADRONAMIENTO\nEl Ayuntamiento certifica que… (texto de ejemplo)"])
            cert.fecha = Date(timeIntervalSinceNow: -20 * dia)
            cert.etiquetas = ["Certificado"]
            s.actualizar(cert)

            var apuntes = s.crear(nombre: "Apuntes de clase", imagenes: [Demo.imagenDocumento(titulo: "TEMA 4 · ÓPTICA", lineas: 16, color: UIColor(red: 1, green: 0.97, blue: 0.8, alpha: 1))],
                                  filtro: .pizarra, textos: ["TEMA 4 · ÓPTICA\nRefracción, ley de Snell (ejemplo)"])
            apuntes.fecha = Date(timeIntervalSinceNow: -9 * dia)
            apuntes.etiquetas = ["Estudios"]
            s.actualizar(apuntes)

            var ticket = s.crear(nombre: "Recibo 02-12-2026", imagenes: [Demo.imagenDocumento(titulo: "TICKET", lineas: 18, color: UIColor(white: 0.93, alpha: 1), tamano: CGSize(width: 760, height: 1800))],
                                 filtro: .recibo, textos: ["TICKET\nSUPERMERCADO EJEMPLO\nTOTAL 23,45 €\nIVA incluido\n02/12/2026"])
            ticket.fecha = Date(timeIntervalSinceNow: -6 * dia)
            ticket.etiquetas = ["Recibo"]
            s.actualizar(ticket)

            let (foto, cuad) = fotoSobreMesa(Demo.imagenDocumento(titulo: "CONTRATO", lineas: 16, color: crema))
            let contrato = s.crear(nombre: "Contrato de alquiler",
                                   imagenes: [foto,
                                              Demo.imagenDocumento(titulo: "CLÁUSULAS", lineas: 18, color: crema),
                                              Demo.imagenDocumento(titulo: "ANEXO I", lineas: 9, color: crema)],
                                   filtro: .documento, recortes: [cuad],
                                   textos: ["CONTRATO DE ARRENDAMIENTO DE VIVIENDA\nEn Madrid, a 1 de diciembre de 2026 (ejemplo)",
                                            "CLÁUSULAS\nPrimera. Objeto del contrato…", "ANEXO I\nInventario"])
            var c2 = contrato
            c2.fecha = Date(timeIntervalSinceNow: -2 * dia)
            c2.etiquetas = ["Contrato", "Hogar"]
            c2.favorito = true
            if c2.paginas.count == 3, let firma = FirmasGuardadas.sembrarDemo() {
                let nombre = "firma-demo.png"
                try? FileStore.fm.copyItem(at: firma, to: s.carpeta(c2.id).appending(path: nombre))
                c2.paginas[2].firmas = [FirmaColocada(archivo: nombre, centroX: 0.7, centroY: 0.8, ancho: 0.34)]
            }
            if !c2.paginas.isEmpty {
                c2.paginas[0].codigos = [CodigoDetectado(tipo: "VNBarcodeSymbologyQR", valor: "https://example.com/contrato-ejemplo")]
            }
            s.actualizar(c2)
            idContrato = contrato.id

            let dniImg = IDCardLayout.componer(anverso: tarjeta("DOCUMENTO DE IDENTIDAD", ejemplo: "ANVERSO · EJEMPLO"),
                                               reverso: tarjeta("REVERSO", ejemplo: "DATOS FICTICIOS"),
                                               marca: IDCardLayout.textoMarca(finalidad: "alquiler de vivienda"), dpi: 150)
            var dni = s.crear(nombre: "DNI (copia) \(NombreAutomatico.formato(.now))", imagenes: [dniImg], filtro: .original)
            dni.fecha = Date(timeIntervalSinceNow: -1 * dia)
            dni.etiquetas = ["DNI"]
            s.actualizar(dni)

            var factura = s.crear(nombre: "Factura 12-12-2026", imagenes: [Demo.imagenDocumento(titulo: "FACTURA", lineas: 14)],
                                  filtro: .auto, textos: ["FACTURA Nº 2026-118 (ejemplo)\nFecha: 12/12/2026\nTotal: 84,30 €"])
            factura.favorito = true
            factura.etiquetas = ["Factura", "Hogar"]
            s.actualizar(factura)

            // Pre-render de lo que se ve en las capturas (el simulador del CI renderiza Core Image por CPU, lento).
            for d in s.documentos {
                let dir = s.carpeta(d.id)
                for p in (d.id == contrato.id ? d.paginas : Array(d.paginas.prefix(1))) {
                    _ = ScanRender.imagen(pagina: p, carpeta: dir, maxLado: ScanRender.ladoMiniatura)
                }
            }
            if Demo.pantalla == "docs.detalle", let p = s.documento(contrato.id)?.paginas.first {
                _ = ScanRender.imagen(pagina: p, carpeta: s.carpeta(contrato.id), maxLado: ScanRender.ladoGrande)
            }
        }
    }

    /// Simula la foto de un documento sobre una mesa (girado), y devuelve sus esquinas como propuesta de recorte.
    static func fotoSobreMesa(_ doc: UIImage) -> (UIImage, Cuadrilatero) {
        let tam = CGSize(width: 1500, height: 2000)
        let ang: CGFloat = -0.06
        let w: CGFloat = 1180
        let h = w * doc.size.height / max(doc.size.width, 1)
        let c = CGPoint(x: tam.width / 2, y: tam.height / 2)
        let f = UIGraphicsImageRendererFormat()
        f.scale = 1
        let img = UIGraphicsImageRenderer(size: tam, format: f).image { ctx in
            UIColor(red: 0.36, green: 0.27, blue: 0.2, alpha: 1).setFill()
            ctx.fill(CGRect(origin: .zero, size: tam))
            UIColor(red: 0.3, green: 0.22, blue: 0.16, alpha: 1).setFill()
            for i in 0..<12 { ctx.fill(CGRect(x: 0, y: CGFloat(i) * 170 + 40, width: tam.width, height: 18)) }
            let g = ctx.cgContext
            g.translateBy(x: c.x, y: c.y)
            g.rotate(by: ang)
            g.setShadow(offset: CGSize(width: 0, height: 12), blur: 40, color: UIColor.black.withAlphaComponent(0.5).cgColor)
            UIColor.white.setFill()
            g.fill(CGRect(x: -w / 2, y: -h / 2, width: w, height: h))
            g.setShadow(offset: .zero, blur: 0, color: nil)
            doc.draw(in: CGRect(x: -w / 2, y: -h / 2, width: w, height: h))
        }
        func esquina(_ x: CGFloat, _ y: CGFloat) -> PuntoN {
            let px = c.x + x * cos(ang) - y * sin(ang)
            let py = c.y + x * sin(ang) + y * cos(ang)
            return PuntoN(x: Double(px / tam.width), y: Double(py / tam.height))
        }
        let q = Cuadrilatero(supIzq: esquina(-w / 2, -h / 2), supDer: esquina(w / 2, -h / 2),
                             infDer: esquina(w / 2, h / 2), infIzq: esquina(-w / 2, h / 2))
        return (img, q)
    }

    /// Tarjeta sintética (nunca datos reales).
    static func tarjeta(_ titulo: String, ejemplo: String) -> UIImage {
        let tam = CGSize(width: 1012, height: 638)
        return UIGraphicsImageRenderer(size: tam).image { ctx in
            UIColor(red: 0.82, green: 0.9, blue: 1, alpha: 1).setFill()
            ctx.fill(CGRect(origin: .zero, size: tam))
            UIColor(red: 0.6, green: 0.75, blue: 0.95, alpha: 1).setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: tam.width, height: 110))
            let a: [NSAttributedString.Key: Any] = [.font: UIFont.boldSystemFont(ofSize: 46), .foregroundColor: UIColor.black]
            (titulo as NSString).draw(at: CGPoint(x: 40, y: 30), withAttributes: a)
            UIColor(white: 0.55, alpha: 1).setFill()
            ctx.cgContext.fillEllipse(in: CGRect(x: 60, y: 170, width: 260, height: 320))
            UIColor(white: 0.25, alpha: 1).setFill()
            for i in 0..<5 { ctx.fill(CGRect(x: 380, y: 190 + CGFloat(i) * 62, width: [480, 380, 520, 300, 420][i], height: 22)) }
            let b: [NSAttributedString.Key: Any] = [.font: UIFont.boldSystemFont(ofSize: 34), .foregroundColor: UIColor.red.withAlphaComponent(0.7)]
            (ejemplo as NSString).draw(at: CGPoint(x: 380, y: 540), withAttributes: b)
        }
    }

    /// Ruta inicial según la pantalla pedida en modo demo.
    static func rutaInicial() -> [RutaEscaner] {
        guard Demo.activo, let id = idContrato else { return [] }
        let p = MainActor.assumeIsolated { DocumentStore.shared.documento(id)?.paginas.first?.id }
        switch Demo.pantalla {
        case "docs.detalle", "docs.exportar": return [.documento(id)]
        case "docs.editor": return p.map { [.documento(id), .editor(id, $0, .recortar)] } ?? []
        case "docs.filtros": return p.map { [.documento(id), .editor(id, $0, .filtros)] } ?? []
        case "docs.dni": return [.dni]
        default: return []
        }
    }

    /// Categoría de la Bóveda según el tipo detectado.
    static func categoriaBoveda(_ d: Documento) -> VaultCategoria {
        let t = NombreAutomatico.tipo(de: d.nombre + "\n" + d.etiquetas.joined(separator: " ") + "\n" + d.textoCompleto)
        switch t {
        case "DNI": return .identidad
        case "Pasaporte": return .viaje
        case "Contrato", "Factura", "Recibo": return .hogar
        case "Receta": return .salud
        case "Nómina", "Certificado": return .estudios
        default: return .otros
        }
    }
}
