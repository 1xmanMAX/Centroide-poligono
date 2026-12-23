import SwiftUI
import Photos
import UniformTypeIdentifiers

enum FormatoExportGeo: String, CaseIterable, Identifiable {
    case zip, pdf, fotos, kml, csv
    var id: String { rawValue }
    var nombre: String {
        switch self {
        case .zip: "ZIP de fotos"
        case .pdf: "PDF panel"
        case .fotos: "Fotos sueltas"
        case .kml: "KML"
        case .csv: "CSV"
        }
    }
    var icono: String {
        switch self {
        case .zip: "doc.zipper"
        case .pdf: "doc.richtext"
        case .fotos: "photo.stack"
        case .kml: "globe"
        case .csv: "tablecells"
        }
    }
    var ayuda: String {
        switch self {
        case .zip: "Un archivo con los JPG (recorte, sello y compresión elegidos) más KML y CSV de los puntos."
        case .pdf: "Panel fotográfico A4 con pie numerado: fecha, coordenadas, dirección y descripción."
        case .fotos: "Los JPG por separado, para compartir o guardar en Fotos."
        case .kml: "Puntos para Google Earth o un SIG."
        case .csv: "Tabla para Excel con coordenadas y datos de cada foto."
        }
    }
    var usaImagenes: Bool { self == .zip || self == .pdf || self == .fotos }
}

/// Hoja «Exportar»: qué, formato, sello, calidad con tamaño estimado y destino (compartir, Archivos, Fotos).
struct GeoExportarView: View {
    let proyecto: UUID
    let seleccion: [UUID]
    var soloSeleccion = false

    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var store = GeoStore.shared
    @AppStorage(Pref.geoSello) private var sello = true
    @AppStorage(Pref.geoCalidadExport) private var calidadRaw = GeoExportQuality.hd.rawValue
    @AppStorage("pref.geo.formatoExport") private var formatoRaw = FormatoExportGeo.zip.rawValue
    @AppStorage("pref.geo.fotosPorPagina") private var porPagina = 2
    @State private var alcanceTodas = false
    @State private var estimado: [GeoExportQuality: Int64] = [:]
    @State private var generando = false
    @State private var progreso = ""
    @State private var resultado: [URL] = []
    @State private var compartir: URLsCompartidas?
    @State private var guardarArchivos = false
    @State private var aviso: String?

    private var calidad: GeoExportQuality { GeoExportQuality(rawValue: calidadRaw) ?? .hd }
    private var formato: FormatoExportGeo { FormatoExportGeo(rawValue: formatoRaw) ?? .zip }
    private var indice: IndiceGeo? { store.indice(proyecto) }

    private var fotos: [FotoGeo] {
        guard let ind = indice else { return [] }
        if alcanceTodas || seleccion.isEmpty { return ind.fotosOrdenadas.reversed() }
        let set = Set(seleccion)
        return ind.fotos.filter { set.contains($0.id) }.sorted { $0.fecha < $1.fecha }
    }

    var body: some View {
        NavigationStack {
            GeometryReader { geo in
                ScrollView {
                    if geo.size.width > 640 {
                        HStack(alignment: .top, spacing: 16) {
                            VStack(spacing: 16) { seccionQue; seccionFormato }
                            VStack(spacing: 16) { seccionOpciones; seccionResultado }
                        }
                        .padding()
                    } else {
                        VStack(spacing: 16) { seccionQue; seccionFormato; seccionOpciones; seccionResultado }.padding()
                    }
                }
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Exportar")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cerrar") { dismiss() } }
            }
            .safeAreaInset(edge: .bottom) { botonPrincipal }
        }
        .presentationDetents([.large])
        .task(id: "\(fotos.count)-\(sello)") { await estimar() }
        .onChange(of: formatoRaw) { _, _ in resultado = [] }
        .onChange(of: calidadRaw) { _, _ in resultado = [] }
        .onChange(of: sello) { _, _ in resultado = [] }
        .sheet(item: $compartir) { c in ShareSheet(items: c.urls) }
        .sheet(isPresented: $guardarArchivos) { GeoGuardarEnArchivos(urls: resultado) }
    }

    // MARK: Secciones

    private var seccionQue: some View {
        GeoTarjeta("Qué exportar", icono: "checklist") {
            if soloSeleccion {
                Picker("Fotos", selection: $alcanceTodas) {
                    Text("Seleccionadas (\(seleccion.count))").tag(false)
                    Text("Todas (\(indice?.fotos.count ?? 0))").tag(true)
                }
                .pickerStyle(.segmented)
            }
            HStack(spacing: 10) {
                ForEach(Array(fotos.suffix(5).enumerated()), id: \.offset) { _, f in
                    GeoMiniatura(url: store.url(f, proyecto: proyecto), lado: 160, foto: sello ? f : nil)
                        .frame(width: 46, height: 46)
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                }
                Spacer(minLength: 0)
            }
            Text(resumen).font(.subheadline).foregroundStyle(.secondary)
        }
    }

    private var resumen: String {
        let n = fotos.count
        let gps = fotos.filter(\.tieneGPS).count
        var s = n == 1 ? "1 foto" : "\(n) fotos"
        if gps < n { s += " · \(n - gps) sin GPS" }
        if let a = fotos.first?.fecha, let b = fotos.last?.fecha {
            let da = GeoFormato.diaCorto(a), db = GeoFormato.diaCorto(b)
            s += da == db ? " · \(da)" : " · \(da) – \(db)"
        }
        return s
    }

    private var seccionFormato: some View {
        GeoTarjeta("Formato", icono: "doc.on.doc") {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 96), spacing: 8)], spacing: 8) {
                ForEach(FormatoExportGeo.allCases) { f in
                    let activo = f == formato
                    Button { formatoRaw = f.rawValue } label: {
                        VStack(spacing: 6) {
                            Image(systemName: f.icono).font(.title3)
                            Text(f.nombre).font(.caption.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.8)
                        }
                        .frame(maxWidth: .infinity, minHeight: 64)
                        .foregroundStyle(activo ? AnyShapeStyle(Color.white) : AnyShapeStyle(Color.primary))
                        .background(RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(activo ? AnyShapeStyle(.tint) : AnyShapeStyle(Color(.tertiarySystemFill))))
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(activo ? .isSelected : [])
                }
            }
            Text(formato.ayuda).font(.footnote).foregroundStyle(.secondary)
            if formato == .pdf {
                Picker("Fotos por página", selection: $porPagina) {
                    Text("2 por página").tag(2)
                    Text("4 por página").tag(4)
                }
                .pickerStyle(.segmented)
            }
        }
    }

    @ViewBuilder
    private var seccionOpciones: some View {
        if formato.usaImagenes {
            GeoTarjeta("Fotos", icono: "photo") {
                Toggle(isOn: $sello) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Sello sobre la foto")
                        Text("Fecha y hora, lugar, minimapa, coordenadas, UTM y logos").font(.caption).foregroundStyle(.secondary)
                    }
                }
                if formato != .pdf {
                    Divider()
                    Text("Calidad").font(.subheadline.weight(.semibold))
                    Picker("Calidad", selection: $calidadRaw) {
                        ForEach(GeoExportQuality.allCases) { q in Text(nombreCorto(q)).tag(q.rawValue) }
                    }
                    .pickerStyle(.segmented)
                    HStack {
                        Text(ayudaCalidad).font(.footnote).foregroundStyle(.secondary)
                        Spacer()
                        if let t = estimado[calidad] {
                            Text("≈ \(FileStore.tamanoLegible(t))").font(.footnote.weight(.semibold).monospacedDigit())
                        } else {
                            ProgressView().controlSize(.small)
                        }
                    }
                }
            }
        } else {
            GeoTarjeta("Puntos", icono: "mappin.and.ellipse") {
                Text("\(fotos.filter(\.tieneGPS).count) de \(fotos.count) fotos tienen coordenadas.").font(.subheadline)
                Text("Las fotos sin GPS no aparecen en el KML; en el CSV salen con las coordenadas vacías.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
        }
    }

    private func nombreCorto(_ q: GeoExportQuality) -> String {
        switch q {
        case .hd: "HD"
        case .maxima: "Original"
        case .ligera: "Ligera"
        }
    }

    private var ayudaCalidad: String {
        switch calidad {
        case .hd: "2560 px, como Telegram HD"
        case .maxima: "Resolución completa"
        case .ligera: "1280 px, para mensajes"
        }
    }

    @ViewBuilder
    private var seccionResultado: some View {
        if !resultado.isEmpty {
            GeoTarjeta("Listo", icono: "checkmark.circle.fill") {
                ForEach(resultado.prefix(3), id: \.self) { u in
                    HStack {
                        Image(systemName: u.pathExtension == "pdf" ? "doc.richtext" : u.pathExtension == "zip" ? "doc.zipper" : "doc")
                        Text(u.lastPathComponent).font(.subheadline).lineLimit(1).truncationMode(.middle)
                        Spacer()
                        Text(FileStore.tamanoLegible(FileStore.tamano(de: u))).font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                    }
                }
                if resultado.count > 3 { Text("y \(resultado.count - 3) archivos más").font(.caption).foregroundStyle(.secondary) }
                HStack(spacing: 10) {
                    Button { compartir = URLsCompartidas(urls: resultado) } label: {
                        Label("Compartir", systemImage: "square.and.arrow.up").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    Button { guardarArchivos = true } label: {
                        Label("Archivos", systemImage: "folder").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    if formato == .fotos || formato == .zip {
                        Button { Task { await guardarEnFotos() } } label: {
                            Label("Fotos", systemImage: "photo.badge.plus").frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.bordered)
                    }
                }
                .controlSize(.regular)
                if let aviso { Text(aviso).font(.footnote).foregroundStyle(.secondary) }
            }
        }
    }

    private var botonPrincipal: some View {
        Button {
            Task { await generar() }
        } label: {
            HStack {
                if generando { ProgressView().tint(.white) }
                Text(generando ? progreso : "Exportar \(fotos.count == 1 ? "1 foto" : "\(fotos.count) fotos")")
                    .font(.headline)
            }
            .frame(maxWidth: .infinity, minHeight: 50)
        }
        .buttonStyle(.borderedProminent)
        .buttonBorderShape(.roundedRectangle(radius: 14))
        .disabled(fotos.isEmpty || generando)
        .padding(.horizontal)
        .padding(.vertical, 8)
        .frame(maxWidth: 560)
        .frame(maxWidth: .infinity)
        .background(.bar)
    }

    // MARK: Trabajo

    /// Comprime hasta 2 fotos de muestra y extrapola el tamaño de cada calidad.
    private func estimar() async {
        let muestra = Array(fotos.prefix(2)).map { ($0, store.url($0, proyecto: proyecto)) }
        let total = fotos.count
        let selloAhora = sello
        guard !muestra.isEmpty else { estimado = [:]; return }
        let originales = fotos.reduce(Int64(0)) { $0 + FileStore.tamano(de: store.url($1, proyecto: proyecto)) }
        let r = await Task.detached(priority: .utility) { () -> [GeoExportQuality: Int64] in
            var d: [GeoExportQuality: Int64] = [:]
            for q in [GeoExportQuality.hd, .ligera] {
                let bytes = muestra.compactMap { GeoImagen.exportar($0.1, foto: $0.0, calidad: q, sello: selloAhora)?.count }
                guard !bytes.isEmpty else { continue }
                d[q] = Int64(bytes.reduce(0, +) / bytes.count) * Int64(total)
            }
            return d
        }.value
        var e = r
        e[.maxima] = originales
        estimado = e
    }

    private func generar() async {
        guard let ind = indice else { return }
        generando = true
        resultado = []
        aviso = nil
        progreso = "Preparando…"
        let pares = fotos.map { ($0, store.url($0, proyecto: proyecto)) }
        let nombre = ind.proyecto.nombre
        let base = FileStore.nombreSeguro(nombre)
        let q = calidad, s = sello, f = formato, pp = porPagina
        progreso = f == .pdf ? "Creando PDF…" : "Procesando \(pares.count) fotos…"
        let urls: [URL] = await Task.detached(priority: .userInitiated) {
            let carpeta = GeoExportador.carpetaNueva(base)
            let soloFotos = pares.map(\.0)
            switch f {
            case .zip:
                let fotosDir = FileStore.dir(carpeta.appending(path: "fotos"))
                let jpgs = GeoExportador.jpgs(pares, calidad: q, sello: s, carpeta: fotosDir)
                let zipURL = carpeta.appending(path: "\(base).zip")
                guard var zip = try? ZipGeo(destino: zipURL) else { return [] }
                for u in jpgs {
                    if let d = try? Data(contentsOf: u) { try? zip.agregar("\(base)/\(u.lastPathComponent)", datos: d) }
                }
                try? zip.agregar("\(base)/\(base).kml", datos: Data(GeoExport.kml(soloFotos, proyecto: nombre).utf8))
                try? zip.agregar("\(base)/\(base).csv", datos: Data(GeoExport.csv(soloFotos).utf8))
                try? zip.cerrar()
                return [zipURL] + jpgs
            case .fotos:
                return GeoExportador.jpgs(pares, calidad: q, sello: s, carpeta: carpeta)
            case .pdf:
                let u = carpeta.appending(path: "\(base) - panel fotográfico.pdf")
                do { try GeoExport.pdfPanel(fotos: pares, proyecto: nombre, porPagina: pp, sello: s, destino: u) } catch { return [] }
                return [u]
            case .kml:
                let u = carpeta.appending(path: "\(base).kml")
                return (try? GeoExport.kml(soloFotos, proyecto: nombre).write(to: u, atomically: true, encoding: .utf8)) != nil ? [u] : []
            case .csv:
                let u = carpeta.appending(path: "\(base).csv")
                return (try? GeoExport.csv(soloFotos).write(to: u, atomically: true, encoding: .utf8)) != nil ? [u] : []
            }
        }.value
        generando = false
        // En «ZIP» se comparte el ZIP; los JPG quedan aparte para «Guardar en Fotos».
        resultado = f == .zip ? Array(urls.prefix(1)) : urls
        jpgsSueltos = f == .zip ? Array(urls.dropFirst()) : urls.filter { $0.pathExtension == "jpg" }
        if urls.isEmpty { aviso = "No se pudo exportar. Comprueba el espacio libre." }
        UINotificationFeedbackGenerator().notificationOccurred(urls.isEmpty ? .error : .success)
    }

    @State private var jpgsSueltos: [URL] = []

    private func guardarEnFotos() async {
        let estado = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard estado == .authorized || estado == .limited else {
            aviso = "Sin permiso para añadir a Fotos. Actívalo en Ajustes › Privacidad › Fotos."
            return
        }
        let urls = jpgsSueltos
        do {
            try await PHPhotoLibrary.shared().performChanges {
                for u in urls {
                    PHAssetCreationRequest.forAsset().addResource(with: .photo, fileURL: u, options: nil)
                }
            }
            aviso = "\(urls.count) fotos guardadas en Fotos."
        } catch {
            aviso = "No se pudieron guardar en Fotos."
        }
    }
}

/// Tarjeta de sección con título.
struct GeoTarjeta<Contenido: View>: View {
    let titulo: String
    let icono: String
    let contenido: Contenido

    init(_ titulo: String, icono: String, @ViewBuilder contenido: () -> Contenido) {
        self.titulo = titulo
        self.icono = icono
        self.contenido = contenido()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label(titulo, systemImage: icono).font(.headline)
            contenido
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Color(.secondarySystemGroupedBackground)))
    }
}

/// «Guardar en Archivos» (selector de documentos del sistema en modo exportar).
struct GeoGuardarEnArchivos: UIViewControllerRepresentable {
    let urls: [URL]
    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        UIDocumentPickerViewController(forExporting: urls, asCopy: true)
    }
    func updateUIViewController(_ uiViewController: UIDocumentPickerViewController, context: Context) {}
}
