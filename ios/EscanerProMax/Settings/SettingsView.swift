import SwiftUI

struct SettingsView: View {
    @AppStorage(Pref.paleta) private var paleta = AppPalette.morado.rawValue
    @AppStorage(Pref.apariencia) private var apariencia = AppAppearance.sistema.rawValue
    @AppStorage(Pref.ocrAutomatico) private var ocr = true
    @AppStorage(Pref.filtroPorDefecto) private var filtro = ScanFilter.auto.rawValue
    @AppStorage(Pref.calidadPDF) private var calidadPDF = 1
    @AppStorage(Pref.geoProporcion) private var proporcion = GeoAspect.r43.rawValue
    @AppStorage(Pref.geoSello) private var sello = true
    @AppStorage(Pref.geoCalidadExport) private var calidadGeo = GeoExportQuality.hd.rawValue
    @State private var ruta: [String] = Demo.es("ajustes.apariencia") ? ["apariencia"] : []
    @State private var espacio: [(String, Int64)] = []

    var body: some View {
        NavigationStack(path: $ruta) {
            Form {
                Section {
                    NavigationLink(value: "apariencia") {
                        HStack {
                            Label("Apariencia", systemImage: "paintpalette")
                            Spacer()
                            Circle().fill((AppPalette(rawValue: paleta) ?? .morado).color).frame(width: 18, height: 18)
                        }
                    }
                }
                Section("Escáner") {
                    Picker("Filtro por defecto", selection: $filtro) {
                        ForEach(ScanFilter.allCases) { Text($0.nombre).tag($0.rawValue) }
                    }
                    Toggle("Reconocer texto (OCR) al guardar", isOn: $ocr)
                    Picker("Calidad del PDF", selection: $calidadPDF) {
                        Text("Pequeño").tag(0)
                        Text("Equilibrado").tag(1)
                        Text("Máxima").tag(2)
                    }
                }
                Section {
                    Picker("Recorte por defecto", selection: $proporcion) {
                        ForEach(GeoAspect.allCases) { Text($0.rawValue).tag($0.rawValue) }
                    }
                    Toggle("Sello con fecha y coordenadas", isOn: $sello)
                    Picker("Calidad al exportar", selection: $calidadGeo) {
                        ForEach(GeoExportQuality.allCases) { Text($0.nombre).tag($0.rawValue) }
                    }
                } header: { Text("Foto GPS") } footer: {
                    Text("Las fotos se guardan siempre en calidad original para poder editarlas. La compresión solo se aplica al exportar o compartir.")
                }
                Section("Almacenamiento") {
                    ForEach(espacio, id: \.0) { e in
                        LabeledContent(e.0, value: FileStore.tamanoLegible(e.1))
                    }
                }
                Section {
                    LabeledContent("Versión", value: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "—")
                    LabeledContent("Privacidad", value: "Todo se procesa en el dispositivo")
                }
            }
            .navigationTitle("Ajustes")
            .navigationDestination(for: String.self) { _ in AparienciaView() }
            .task {
                let datos: [(String, URL)] = [("Documentos", FileStore.documentos), ("Foto GPS", FileStore.proyectosGeo),
                                             ("Exportados", FileStore.exportaciones)]
                espacio = await Task.detached { datos.map { ($0.0, FileStore.tamano(de: $0.1)) } }.value
            }
        }
    }
}

struct AparienciaView: View {
    @AppStorage(Pref.paleta) private var paleta = AppPalette.morado.rawValue
    @AppStorage(Pref.apariencia) private var apariencia = AppAppearance.sistema.rawValue
    private let columnas = [GridItem(.adaptive(minimum: 72), spacing: 16)]

    var body: some View {
        Form {
            Section("Modo") {
                Picker("Modo", selection: $apariencia) {
                    ForEach(AppAppearance.allCases) { Text($0.nombre).tag($0.rawValue) }
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
            }
            Section("Color") {
                LazyVGrid(columns: columnas, spacing: 16) {
                    ForEach(AppPalette.allCases) { p in
                        Button {
                            withAnimation { paleta = p.rawValue }
                        } label: {
                            VStack(spacing: 6) {
                                ZStack {
                                    Circle().fill(p.color).frame(width: 46, height: 46)
                                    if paleta == p.rawValue {
                                        Image(systemName: "checkmark").font(.headline.bold()).foregroundStyle(.white)
                                    }
                                }
                                Text(p.nombre).font(.caption).foregroundStyle(.primary)
                            }
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(p.nombre)
                        .accessibilityAddTraits(paleta == p.rawValue ? .isSelected : [])
                    }
                }
                .padding(.vertical, 8)
            }
            Section("Vista previa") {
                HStack {
                    Button("Botón") {}.buttonStyle(.borderedProminent)
                    Button("Secundario") {}.buttonStyle(.bordered)
                    Spacer()
                    Toggle("", isOn: .constant(true)).labelsHidden()
                }
            }
        }
        .navigationTitle("Apariencia")
    }
}
