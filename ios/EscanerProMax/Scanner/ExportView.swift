import SwiftUI

/// Hoja de exportación: PDF (texto buscable, tamaño, calidad con tamaño estimado, contraseña), JPG/PNG por página o TXT.
/// Compartir, guardar en Archivos o mover a la Bóveda. En iPad u horizontal se muestra en dos columnas.
struct ExportView: View {
    let docId: UUID
    var alMoverABoveda: () -> Void = {}
    @ObservedObject private var store = DocumentStore.shared
    @ObservedObject private var boveda = VaultStore.shared
    @Environment(\.dismiss) private var dismiss
    @State private var formato: FormatoExport = .pdf
    @State private var tamano: TamanoPagina = .original
    @State private var calidad: CalidadPDF = .porDefecto
    @State private var textoBuscable = true
    @State private var conContrasena = Demo.es("docs.exportar")
    @State private var contrasena = Demo.es("docs.exportar") ? "ejemplo" : ""
    @State private var estimados: [CalidadPDF: Int64] = [:]
    @State private var compartir: URLsCompartidas?
    @State private var elegirCarpeta: URLsCompartidas?
    @State private var ocupado: String?
    @State private var aviso: String?
    @State private var confirmarBoveda = false
    @State private var categoria: VaultCategoria = .otros
    @State private var conservarCopia = false
    @State private var exito = 0

    private var doc: Documento? { store.documento(docId) }
    private var tieneTexto: Bool { doc?.paginas.contains { !$0.lineasOCR.isEmpty || !($0.textoOCR ?? "").isEmpty } ?? false }

    var body: some View {
        NavigationStack {
            GeometryReader { geo in
                let dos = geo.size.width > 640
                ScrollView {
                    if dos {
                        HStack(alignment: .top, spacing: 24) {
                            resumen.frame(width: min(360, geo.size.width * 0.4))
                            VStack(spacing: 20) { opciones; acciones }
                        }
                        .padding(20)
                    } else {
                        VStack(spacing: 20) { resumen; opciones; acciones }
                            .padding(16)
                    }
                }
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Exportar")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cerrar") { dismiss() } } }
            .sheet(item: $compartir) { c in ShareSheet(items: c.urls).presentationDetents([.medium, .large]) }
            .sheet(item: $elegirCarpeta) { c in
                ExportadorArchivos(urls: c.urls) { ok in if ok { aviso = "Guardado"; exito += 1 } }
            }
            .confirmationDialog("Mover a la Bóveda", isPresented: $confirmarBoveda, titleVisibility: .visible) {
                Button(conservarCopia ? "Copiar a la Bóveda" : "Mover a la Bóveda") { Task { await moverABoveda() } }
            } message: {
                Text("Se guarda como PDF protegido con Face ID en «\(categoria.nombre)».")
            }
            .trabajando(ocupado)
            .avisoFlotante($aviso)
            .sensoryFeedback(.success, trigger: exito)
        }
        .task {
            if let d = doc {
                categoria = ScannerDemo.categoriaBoveda(d)
                textoBuscable = tieneTexto
                for c in CalidadPDF.allCases {
                    estimados[c] = await ScanExport.estimarPDF(d, carpeta: store.carpeta(docId), calidad: c)
                }
            }
        }
    }

    // MARK: Resumen

    private var resumen: some View {
        VStack(spacing: 16) {
            if let d = doc, let p = d.paginas.first {
                ZStack {
                    if d.paginas.count > 1 {
                        RoundedRectangle(cornerRadius: 6).fill(Color(.systemBackground))
                            .shadow(color: .black.opacity(0.12), radius: 4)
                            .rotationEffect(.degrees(4))
                            .padding(6)
                    }
                    PaginaRender(docId: docId, pagina: p, maxLado: ScanRender.ladoMiniatura, modo: .fit)
                        .background(Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: 6))
                        .shadow(color: .black.opacity(0.18), radius: 8, y: 3)
                }
                .aspectRatio(0.72, contentMode: .fit)
                .frame(maxHeight: 280)
                .padding(.top, 8)
                VStack(spacing: 4) {
                    Text(d.nombre).font(.headline).multilineTextAlignment(.center)
                    Text(detalle(d)).font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.center)
                }
            }
            Picker("Formato", selection: $formato) {
                ForEach(FormatoExport.allCases) { f in Text(f.nombre).tag(f) }
            }
            .pickerStyle(.segmented)
        }
        .padding(16)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }

    private func detalle(_ d: Documento) -> String {
        let pags = d.paginas.count == 1 ? "1 página" : "\(d.paginas.count) páginas"
        switch formato {
        case .pdf:
            if let e = estimados[calidad] { return "\(pags) · ≈ \(FileStore.tamanoLegible(e))" }
            return pags
        case .jpg, .png: return d.paginas.count == 1 ? "1 imagen" : "\(d.paginas.count) imágenes"
        case .txt: return "\(d.textoCompleto.count) caracteres de texto"
        }
    }

    // MARK: Opciones

    @ViewBuilder private var opciones: some View {
        switch formato {
        case .pdf:
            SeccionTarjeta(titulo: "Tamaño de página") {
                Picker("Tamaño de página", selection: $tamano) {
                    ForEach(TamanoPagina.allCases) { Text($0.nombre).tag($0) }
                }
                .pickerStyle(.segmented)
            }
            seccionCalidad(conTamano: true)
            SeccionTarjeta(titulo: "Texto y seguridad",
                           pie: tieneTexto ? "El texto reconocido se añade invisible: el PDF se puede buscar y copiar." : "Este documento aún no tiene texto reconocido (OCR).") {
                Toggle(isOn: $textoBuscable) { Label("PDF con texto buscable", systemImage: "text.magnifyingglass") }
                    .disabled(!tieneTexto)
                Divider()
                Toggle(isOn: $conContrasena.animation()) { Label("Proteger con contraseña", systemImage: "lock") }
                if conContrasena {
                    SecureField("Contraseña", text: $contrasena)
                        .textContentType(.newPassword)
                        .padding(10)
                        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10))
                }
            }
        case .jpg, .png:
            seccionCalidad(conTamano: false)
        case .txt:
            SeccionTarjeta(titulo: "Texto", pie: "Incluye el texto reconocido de todas las páginas.") {
                Text(String((doc?.textoCompleto ?? "").prefix(400)).isEmpty ? "Sin texto reconocido todavía." : String((doc?.textoCompleto ?? "").prefix(400)))
                    .font(.callout)
                    .foregroundStyle(.secondary)
                    .lineLimit(8)
            }
        }
    }

    private func seccionCalidad(conTamano: Bool) -> some View {
        SeccionTarjeta(titulo: "Calidad") {
            ForEach(CalidadPDF.allCases) { c in
                Button { withAnimation(.snappy) { calidad = c } } label: {
                    HStack(spacing: 12) {
                        Image(systemName: calidad == c ? "checkmark.circle.fill" : "circle")
                            .font(.title3)
                            .foregroundStyle(calidad == c ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
                        VStack(alignment: .leading, spacing: 2) {
                            Text(c.nombre).font(.body.weight(.medium))
                            Text(c.detalle).font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        if conTamano {
                            if let e = estimados[c] {
                                Text("≈ \(FileStore.tamanoLegible(e))").font(.subheadline.monospacedDigit()).foregroundStyle(.secondary)
                            } else {
                                ProgressView().controlSize(.small)
                            }
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(calidad == c ? .isSelected : [])
                if c != CalidadPDF.allCases.last { Divider() }
            }
        }
    }

    // MARK: Acciones

    private var acciones: some View {
        VStack(spacing: 12) {
            Button { Task { if let u = await generar() { compartir = URLsCompartidas(urls: u) } } } label: {
                Label("Compartir", systemImage: "square.and.arrow.up")
                    .font(.headline)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            HStack(spacing: 12) {
                Button { Task { await guardarEnArchivos() } } label: {
                    Label("Guardar en Archivos", systemImage: "folder")
                        .frame(maxWidth: .infinity)
                }
                Button { Task { if let u = await generar() { elegirCarpeta = URLsCompartidas(urls: u) } } } label: {
                    Label("Elegir carpeta…", systemImage: "folder.badge.plus")
                        .frame(maxWidth: .infinity)
                }
            }
            .buttonStyle(.bordered)
            .controlSize(.large)
            if formato == .pdf {
                SeccionTarjeta(titulo: "Bóveda") {
                    Picker(selection: $categoria) {
                        ForEach(VaultCategoria.allCases) { c in Label(c.nombre, systemImage: c.icono).tag(c) }
                    } label: { Label("Categoría", systemImage: "tray.full") }
                    Toggle("Conservar copia en Documentos", isOn: $conservarCopia)
                    Button { confirmarBoveda = true } label: {
                        Label(conservarCopia ? "Copiar a la Bóveda" : "Mover a la Bóveda", systemImage: "lock.shield")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                }
            }
        }
        .disabled(conContrasena && contrasena.isEmpty && formato == .pdf)
    }

    private var opcionesPDF: OpcionesPDF {
        OpcionesPDF(tamano: tamano, calidad: calidad, textoBuscable: textoBuscable && tieneTexto,
                    contrasena: conContrasena && !contrasena.isEmpty ? contrasena : nil)
    }

    private func generar() async -> [URL]? {
        guard let d = doc else { return nil }
        ocupado = formato == .pdf ? "Creando PDF…" : "Preparando…"
        defer { ocupado = nil }
        do {
            return try await ScanExport.exportar(d, carpeta: store.carpeta(docId), formato: formato, opciones: opcionesPDF)
        } catch {
            aviso = "No se pudo exportar"
            return nil
        }
    }

    private func guardarEnArchivos() async {
        guard let urls = await generar() else { return }
        for u in urls {
            let destino = FileStore.exportaciones.appending(path: u.lastPathComponent)
            try? FileStore.fm.removeItem(at: destino)
            try? FileStore.fm.copyItem(at: u, to: destino)
        }
        aviso = "Guardado en Archivos › Escáner Pro Max"
        exito += 1
    }

    private func moverABoveda() async {
        guard let d = doc, let u = await generar()?.first else { return }
        guard boveda.importar(url: u, nombre: d.nombre, categoria: categoria, mover: true) != nil else {
            aviso = "No se pudo guardar en la Bóveda"
            return
        }
        exito += 1
        if conservarCopia {
            aviso = "Copiado a la Bóveda"
        } else {
            store.eliminar([docId])
            dismiss()
            alMoverABoveda()
        }
    }
}
