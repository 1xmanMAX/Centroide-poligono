import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// Revisión del documento: páginas grandes (con Live Text), tira de miniaturas reordenable y acciones rápidas.
struct DocumentDetailView: View {
    let docId: UUID
    @Binding var ruta: [RutaEscaner]
    @ObservedObject private var store = DocumentStore.shared
    @Environment(\.horizontalSizeClass) private var hSize
    @Environment(\.verticalSizeClass) private var vSize
    @State private var actual: UUID?
    @State private var exportar = Demo.es("docs.exportar")
    @State private var verTexto = false
    @State private var organizar = false
    @State private var firmar = false
    @State private var anotar = false
    @State private var escanear = false
    @State private var verFotos = false
    @State private var fotos: [PhotosPickerItem] = []
    @State private var verArchivos = false
    @State private var renombrar = false
    @State private var nuevoNombre = ""
    @State private var borrarPagina = false
    @State private var ocupado: String?
    @State private var aviso: String?
    @State private var toque = 0

    private var doc: Documento? { store.documento(docId) }
    private var pagina: Pagina? { doc.flatMap { d in d.paginas.first { $0.id == actual } ?? d.paginas.first } }
    private var indiceActual: Int { doc?.paginas.firstIndex { $0.id == pagina?.id } ?? 0 }
    private var lateral: Bool { hSize == .regular || vSize == .compact }

    var body: some View {
        Group {
            if let doc, !doc.paginas.isEmpty {
                contenido(doc)
            } else {
                ContentUnavailableView("Documento no disponible", systemImage: "doc.questionmark")
            }
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(doc?.nombre ?? "")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { barra }
        .sheet(isPresented: $exportar) { ExportView(docId: docId, alMoverABoveda: { ruta.removeAll() }) }
        .sheet(isPresented: $verTexto) {
            if let p = pagina { TextoOCRView(docId: docId, paginaId: p.id) }
        }
        .sheet(isPresented: $organizar) { OrganizarPaginasView(docId: docId) }
        .fullScreenCover(isPresented: $firmar) {
            if let p = pagina { FirmaFlujoView(docId: docId, pagina: p) }
        }
        .fullScreenCover(isPresented: $anotar) {
            if let p = pagina { AnotarView(docId: docId, pagina: p) }
        }
        .fullScreenCover(isPresented: $escanear) {
            DocumentCameraView(onFinish: { imgs in
                escanear = false
                Task { await anadir(imagenes: imgs, detectar: false) }
            }, onCancel: { escanear = false })
            .ignoresSafeArea()
        }
        .photosPicker(isPresented: $verFotos, selection: $fotos, maxSelectionCount: 30, matching: .images)
        .onChange(of: fotos) { _, items in
            guard !items.isEmpty else { return }
            fotos = []
            Task {
                ocupado = "Importando fotos…"
                var imgs: [UIImage] = []
                for it in items {
                    if let d = try? await it.loadTransferable(type: Data.self), let i = UIImage(data: d) { imgs.append(i) }
                }
                await anadir(imagenes: imgs, detectar: true)
            }
        }
        .fileImporter(isPresented: $verArchivos, allowedContentTypes: [.pdf, .image], allowsMultipleSelection: true) { r in
            guard case .success(let urls) = r else { return }
            Task { await anadirArchivos(urls) }
        }
        .alert("Renombrar", isPresented: $renombrar) {
            TextField("Nombre", text: $nuevoNombre)
            Button("Guardar") { store.renombrar(docId, a: nuevoNombre) }
            Button("Cancelar", role: .cancel) {}
        }
        .confirmationDialog("¿Borrar esta página?", isPresented: $borrarPagina, titleVisibility: .visible) {
            Button("Borrar página", role: .destructive) {
                if let p = pagina {
                    let ps = doc?.paginas ?? []
                    var siguiente: UUID?
                    if let i = ps.firstIndex(where: { $0.id == p.id }) {
                        if i + 1 < ps.count { siguiente = ps[i + 1].id } else if i > 0 { siguiente = ps[i - 1].id }
                    }
                    let unica = doc?.paginas.count == 1
                    store.eliminarPagina(p.id, de: docId)
                    actual = siguiente
                    if unica { ruta.removeAll() }
                }
            }
        } message: {
            Text(doc?.paginas.count == 1 ? "Es la única página: se borrará el documento." : "Se borra el original de esta página.")
        }
        .trabajando(ocupado)
        .avisoFlotante($aviso)
        .sensoryFeedback(.impact(weight: .light), trigger: toque)
        .onAppear { if actual == nil { actual = doc?.paginas.first?.id } }
    }

    // MARK: Contenido

    @ViewBuilder private func contenido(_ doc: Documento) -> some View {
        if lateral {
            HStack(spacing: 0) {
                tira(doc, vertical: true)
                    .frame(width: hSize == .regular ? 120 : 96)
                    .background(.bar)
                Divider()
                VStack(spacing: 0) {
                    visor(doc)
                    acciones
                }
            }
        } else {
            VStack(spacing: 0) {
                visor(doc)
                tira(doc, vertical: false)
                    .frame(height: 96)
                acciones
            }
        }
    }

    private func visor(_ doc: Documento) -> some View {
        TabView(selection: $actual) {
            ForEach(doc.paginas) { p in
                PaginaGrande(docId: docId, pagina: p)
                    .tag(Optional(p.id))
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .never))
        .overlay(alignment: .top) {
            HStack(spacing: 8) {
                Text("Página \(indiceActual + 1) de \(doc.paginas.count)")
                if store.procesando.contains(docId) {
                    Divider().frame(height: 12)
                    ProgressView().controlSize(.mini)
                    Text("Reconociendo texto…")
                }
            }
            .font(.caption.weight(.medium))
            .padding(.horizontal, 12).padding(.vertical, 6)
            .background(.regularMaterial, in: Capsule())
            .padding(.top, 8)
        }
        .overlay(alignment: .bottomLeading) {
            // A la izquierda: el botón de Live Text de iOS aparece abajo a la derecha.
            if let c = pagina?.codigos.first {
                Button { verTexto = true } label: {
                    Label(c.nombreTipo, systemImage: "qrcode")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 12).padding(.vertical, 7)
                        .background(.regularMaterial, in: Capsule())
                }
                .padding(12)
            }
        }
    }

    private func tira(_ doc: Documento, vertical: Bool) -> some View {
        ScrollViewReader { proxy in
            ScrollView(vertical ? .vertical : .horizontal, showsIndicators: false) {
                let items = ForEach(Array(doc.paginas.enumerated()), id: \.element.id) { i, p in
                    MiniaturaPagina(docId: docId, pagina: p, ancho: vertical ? (hSize == .regular ? 76 : 60) : 50,
                                    seleccionada: p.id == pagina?.id, numero: i + 1)
                        .id(p.id)
                        .onTapGesture { withAnimation { actual = p.id } }
                        .draggable(p.id.uuidString) {
                            MiniaturaPagina(docId: docId, pagina: p, ancho: 60, numero: i + 1)
                        }
                        .dropDestination(for: String.self) { ids, _ in
                            guard let s = ids.first, let origen = UUID(uuidString: s), origen != p.id else { return false }
                            withAnimation { store.mover(pagina: origen, antesDe: p.id, en: docId) }
                            toque += 1
                            return true
                        }
                        .accessibilityAction(named: "Mover antes") {
                            if i > 0 { store.moverPaginas(en: docId, desde: [i], hasta: i - 1) }
                        }
                        .accessibilityAction(named: "Mover después") {
                            if i < doc.paginas.count - 1 { store.moverPaginas(en: docId, desde: [i], hasta: i + 2) }
                        }
                }
                Group {
                    if vertical {
                        VStack(spacing: 12) { items; botonAnadir(ancho: hSize == .regular ? 76 : 60) }
                            .padding(.vertical, 12)
                            .frame(maxWidth: .infinity)
                    } else {
                        HStack(spacing: 10) { items; botonAnadir(ancho: 50) }
                            .padding(.horizontal, 14)
                            .frame(maxHeight: .infinity)
                    }
                }
            }
            .onChange(of: actual) { _, id in
                if let id { withAnimation { proxy.scrollTo(id, anchor: .center) } }
            }
        }
    }

    private func botonAnadir(ancho: CGFloat) -> some View {
        Menu {
            if DocumentCameraView.disponible {
                Button { escanear = true } label: { Label("Escanear", systemImage: "doc.viewfinder") }
            }
            Button { verFotos = true } label: { Label("Desde Fotos", systemImage: "photo.on.rectangle") }
            Button { verArchivos = true } label: { Label("Desde Archivos", systemImage: "folder") }
        } label: {
            RoundedRectangle(cornerRadius: 6, style: .continuous)
                .strokeBorder(style: StrokeStyle(lineWidth: 1.5, dash: [4, 3]))
                .foregroundStyle(.tint)
                .frame(width: ancho, height: ancho * 1.36)
                .overlay(Image(systemName: "plus").font(.headline).foregroundStyle(.tint))
        }
        .accessibilityLabel("Añadir páginas")
    }

    private var acciones: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 4) {
                accion("Filtros", "camera.filters") { abrirEditor(.filtros) }
                accion("Recortar", "crop") { abrirEditor(.recortar) }
                accion("Rotar", "rotate.right") {
                    if let p = pagina {
                        withAnimation { store.rotar(pagina: p.id, en: docId) }
                        toque += 1
                        if store.ocrAutomatico { store.reconocer(docId, paginas: [p.id]) }
                    }
                }
                accion("Firmar", "signature") { firmar = true }
                accion("Anotar", "highlighter") { anotar = true }
                accion("Texto", "text.viewfinder") { verTexto = true }
                accion("Exportar", "square.and.arrow.up") { exportar = true }
            }
            .padding(.horizontal, 8)
            .frame(minWidth: 0)
        }
        .padding(.vertical, 6)
        .background(.bar)
    }

    private func accion(_ t: String, _ icono: String, _ hacer: @escaping () -> Void) -> some View {
        Button(action: hacer) {
            VStack(spacing: 4) {
                Image(systemName: icono).font(.title3).frame(height: 24)
                Text(t).font(.caption2.weight(.medium)).lineLimit(1)
            }
            .frame(minWidth: 62)
            .padding(.vertical, 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .foregroundStyle(.tint)
    }

    private func abrirEditor(_ h: HerramientaEditor) {
        guard let p = pagina else { return }
        ruta.append(.editor(docId, p.id, h))
    }

    @ToolbarContentBuilder private var barra: some ToolbarContent {
        ToolbarItemGroup(placement: .topBarTrailing) {
            Menu {
                Button { nuevoNombre = doc?.nombre ?? ""; renombrar = true } label: { Label("Renombrar", systemImage: "pencil") }
                Button { store.alternarFavorito(docId) } label: {
                    Label(doc?.favorito == true ? "Quitar de favoritos" : "Favorito", systemImage: doc?.favorito == true ? "star.slash" : "star")
                }
                Button { organizar = true } label: { Label("Organizar páginas", systemImage: "square.grid.2x2") }
                Button { store.reconocer(docId, forzar: true) } label: { Label("Volver a reconocer texto", systemImage: "text.viewfinder") }
                Divider()
                Button(role: .destructive) { borrarPagina = true } label: { Label("Borrar página", systemImage: "trash") }
            } label: {
                Label("Más", systemImage: "ellipsis.circle")
            }
            Button { exportar = true } label: { Label("Exportar", systemImage: "square.and.arrow.up") }
        }
    }

    // MARK: Añadir páginas

    private func anadir(imagenes: [UIImage], detectar: Bool) async {
        guard !imagenes.isEmpty else { ocupado = nil; return }
        ocupado = detectar ? "Detectando documento…" : "Guardando…"
        let ps = await Importador.paginas(de: imagenes, carpeta: store.carpeta(docId), detectar: detectar,
                                          filtro: DocumentStore.filtroPorDefecto)
        terminar(ps)
    }

    private func anadirArchivos(_ urls: [URL]) async {
        ocupado = "Importando…"
        var ps: [Pagina] = []
        let dir = store.carpeta(docId)
        for u in urls {
            let acceso = u.startAccessingSecurityScopedResource()
            defer { if acceso { u.stopAccessingSecurityScopedResource() } }
            if UTType(filenameExtension: u.pathExtension)?.conforms(to: .pdf) == true {
                ps += await Importador.paginas(dePDF: u, carpeta: dir, filtro: .original)
            } else if let d = try? Data(contentsOf: u), let i = UIImage(data: d) {
                ps += await Importador.paginas(de: [i], carpeta: dir, detectar: true, filtro: DocumentStore.filtroPorDefecto)
            }
        }
        terminar(ps)
    }

    private func terminar(_ ps: [Pagina]) {
        ocupado = nil
        guard !ps.isEmpty else { return }
        store.anadir(paginas: ps, a: docId)
        actual = ps.first?.id
        aviso = ps.count == 1 ? "Página añadida" : "\(ps.count) páginas añadidas"
        toque += 1
        if store.ocrAutomatico { store.reconocer(docId) }
    }
}

/// Página a tamaño grande con Live Text.
struct PaginaGrande: View {
    let docId: UUID
    let pagina: Pagina
    @Environment(\.verticalSizeClass) private var vSize
    @State private var imagen: UIImage?

    var body: some View {
        ZStack {
            if let imagen {
                LiveTextImagen(imagen: imagen)
                    .aspectRatio(imagen.size, contentMode: .fit)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 4))
                    .shadow(color: .black.opacity(0.18), radius: 10, y: 4)
                    .padding(.horizontal, vSize == .compact ? 12 : 20)
                    .padding(.top, vSize == .compact ? 36 : 44)
                    .padding(.bottom, vSize == .compact ? 8 : 20)
                    .accessibilityLabel("Página. Mantén pulsado para seleccionar texto")
            } else {
                ProgressView()
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .task(id: ScanRender.clave(pagina)) {
            // Primero la miniatura (normalmente ya en caché) y luego la versión grande.
            let dir = DocumentStore.shared.carpeta(docId)
            if let g = ScanRender.enCache(pagina: pagina, carpeta: dir, maxLado: ScanRender.ladoGrande) { imagen = g; return }
            if imagen == nil { imagen = await ScanRender.imagenAsync(pagina: pagina, carpeta: dir, maxLado: ScanRender.ladoMiniatura) }
            if let g = await ScanRender.imagenAsync(pagina: pagina, carpeta: dir, maxLado: ScanRender.ladoGrande), !Task.isCancelled { imagen = g }
        }
    }
}

/// Texto reconocido y códigos detectados de una página.
struct TextoOCRView: View {
    let docId: UUID
    let paginaId: UUID
    @ObservedObject private var store = DocumentStore.shared
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @State private var aviso: String?
    @State private var todo = false

    private var doc: Documento? { store.documento(docId) }
    private var pagina: Pagina? { doc?.paginas.first { $0.id == paginaId } }
    private var texto: String { (todo ? doc?.textoCompleto : pagina?.textoOCR) ?? "" }

    var body: some View {
        NavigationStack {
            List {
                if let cods = pagina?.codigos, !cods.isEmpty {
                    Section("Códigos detectados") {
                        ForEach(cods) { c in
                            VStack(alignment: .leading, spacing: 8) {
                                Label(c.nombreTipo, systemImage: "qrcode").font(.subheadline.weight(.semibold))
                                Text(c.valor).font(.callout).textSelection(.enabled).lineLimit(4)
                                HStack {
                                    if let u = c.url {
                                        Button { openURL(u) } label: { Label(u.scheme == "tel" ? "Llamar" : "Abrir", systemImage: "arrow.up.right.square") }
                                            .buttonStyle(.borderedProminent)
                                    }
                                    Button { UIPasteboard.general.string = c.valor; aviso = "Copiado" } label: {
                                        Label("Copiar", systemImage: "doc.on.doc")
                                    }
                                    .buttonStyle(.bordered)
                                }
                                .controlSize(.small)
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }
                Section {
                    Picker("Alcance", selection: $todo) {
                        Text("Esta página").tag(false)
                        Text("Todo el documento").tag(true)
                    }
                    .pickerStyle(.segmented)
                    .listRowBackground(Color.clear)
                    if store.procesando.contains(docId) {
                        Label("Reconociendo texto…", systemImage: "hourglass")
                    } else if texto.isEmpty {
                        ContentUnavailableView {
                            Label("Sin texto reconocido", systemImage: "text.viewfinder")
                        } description: {
                            Text("Pulsa «Reconocer» para extraer el texto (español e inglés).")
                        } actions: {
                            Button("Reconocer") { store.reconocer(docId, paginas: todo ? nil : [paginaId], forzar: true) }
                                .buttonStyle(.borderedProminent)
                        }
                    } else {
                        Text(texto)
                            .font(.body)
                            .textSelection(.enabled)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                } header: {
                    Text("Texto")
                } footer: {
                    if let t = NombreAutomatico.tipo(de: doc?.textoCompleto ?? "") {
                        Text("Tipo detectado: \(t)")
                    }
                }
            }
            .navigationTitle("Texto (OCR)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Listo") { dismiss() } }
                ToolbarItem(placement: .topBarLeading) {
                    Button {
                        UIPasteboard.general.string = texto
                        aviso = "Texto copiado"
                    } label: { Label("Copiar todo", systemImage: "doc.on.doc") }
                    .disabled(texto.isEmpty)
                }
            }
            .avisoFlotante($aviso)
        }
        .presentationDetents([.medium, .large])
    }
}

/// Reordenar y borrar páginas con la lista estándar (también accesible con VoiceOver).
struct OrganizarPaginasView: View {
    let docId: UUID
    @ObservedObject private var store = DocumentStore.shared
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                if let doc = store.documento(docId) {
                    ForEach(Array(doc.paginas.enumerated()), id: \.element.id) { i, p in
                        HStack(spacing: 14) {
                            MiniaturaPagina(docId: docId, pagina: p, ancho: 44)
                            VStack(alignment: .leading) {
                                Text("Página \(i + 1)").font(.headline)
                                Text(p.filtro.nombre).font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                    .onMove { store.moverPaginas(en: docId, desde: $0, hasta: $1) }
                    .onDelete { idx in
                        for i in idx { store.eliminarPagina(doc.paginas[i].id, de: docId) }
                    }
                }
            }
            .environment(\.editMode, .constant(.active))
            .navigationTitle("Organizar páginas")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Listo") { dismiss() } } }
        }
    }
}
