import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

/// Ajustes del proyecto: nombre, etiquetas (renombrar, archivar, restaurar) y borrar.
struct GeoAjustesProyectoView: View {
    let proyecto: UUID
    var alBorrar: () -> Void

    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var store = GeoStore.shared
    @AppStorage(Pref.geoProporcion) private var proporcion = GeoAspect.r43.rawValue
    @State private var nombre = ""
    @State private var nueva = ""
    @State private var renombrando: String?
    @State private var textoRenombrar = ""
    @State private var confirmarBorrado = false
    @AppStorage(Pref.geoSello) private var sello = true
    @State private var tipoLogo: TipoLogo = .obra
    @State private var elegirFoto = false
    @State private var elegirArchivo = false
    @State private var itemLogo: PhotosPickerItem?

    private var ind: IndiceGeo? { store.indice(proyecto) }

    var body: some View {
        NavigationStack {
            Form {
                Section("Nombre") {
                    TextField("Nombre del proyecto", text: $nombre)
                        .onSubmit { store.renombrar(proyecto, a: nombre) }
                }
                Section {
                    Toggle("Referencia sobre la foto", isOn: $sello)
                    ForEach(TipoLogo.allCases) { t in
                        GeoFilaLogo(proyecto: proyecto, tipo: t,
                                    alElegirFoto: { tipoLogo = t; elegirFoto = true },
                                    alElegirArchivo: { tipoLogo = t; elegirArchivo = true })
                    }
                } header: { Text("Sello de las fotos") } footer: {
                    Text("Al procesar cada foto se le añade la fecha y hora, el lugar, un minimapa, las coordenadas y UTM (WGS84), y los logos si los eliges. El original se guarda siempre sin sello.")
                }
                Section {
                    ForEach(ind?.proyecto.etiquetas ?? [], id: \.self) { e in
                        HStack {
                            Label(e, systemImage: "tag")
                            Spacer()
                            Text("\(ind?.fotos.filter { $0.etiqueta == e }.count ?? 0)").foregroundStyle(.secondary)
                        }
                        .swipeActions {
                            Button { store.archivarEtiqueta(e, en: proyecto) } label: { Label("Archivar", systemImage: "archivebox") }
                                .tint(.orange)
                            Button { textoRenombrar = e; renombrando = e } label: { Label("Renombrar", systemImage: "pencil") }
                        }
                        .contextMenu {
                            Button { textoRenombrar = e; renombrando = e } label: { Label("Renombrar", systemImage: "pencil") }
                            Button { store.archivarEtiqueta(e, en: proyecto) } label: { Label("Archivar", systemImage: "archivebox") }
                        }
                    }
                    HStack {
                        TextField("Nueva etiqueta (una palabra)", text: $nueva)
                            .textInputAutocapitalization(.never)
                            .onSubmit(crear)
                        Button("Añadir", action: crear).disabled(EtiquetaGeo.normalizar(nueva) == nil)
                    }
                } header: { Text("Etiquetas") } footer: {
                    Text("Desliza una etiqueta para renombrarla o archivarla. Archivar la oculta de la barra sin quitarla de las fotos.")
                }
                if let archivadas = ind?.proyecto.etiquetasArchivadas, !archivadas.isEmpty {
                    Section("Archivadas") {
                        ForEach(archivadas, id: \.self) { e in
                            HStack {
                                Label(e, systemImage: "archivebox").foregroundStyle(.secondary)
                                Spacer()
                                Button("Restaurar") { store.restaurarEtiqueta(e, en: proyecto) }
                            }
                        }
                    }
                }
                Section {
                    Picker("Recorte de las fotos nuevas", selection: $proporcion) {
                        ForEach(GeoAspect.allCases) { Text($0.rawValue).tag($0.rawValue) }
                    }
                } footer: {
                    Text("El recorte no destruye nada: el original se guarda completo y se recorta solo al exportar.")
                }
                if let ind {
                    Section("Información") {
                        LabeledContent("Fotos", value: "\(ind.fotos.count)")
                        LabeledContent("Con GPS", value: "\(ind.fotos.filter(\.tieneGPS).count)")
                        LabeledContent("Espacio", value: FileStore.tamanoLegible(FileStore.tamano(de: store.dir(proyecto))))
                        LabeledContent("Creado", value: GeoFormato.diaCorto(ind.proyecto.fecha))
                    }
                }
                Section {
                    Button("Borrar proyecto", role: .destructive) { confirmarBorrado = true }
                }
            }
            .navigationTitle("Ajustes del proyecto")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Listo") {
                        store.renombrar(proyecto, a: nombre)
                        dismiss()
                    }
                }
            }
            .onAppear { nombre = ind?.proyecto.nombre ?? "" }
            .photosPicker(isPresented: $elegirFoto, selection: $itemLogo, matching: .images)
            .fileImporter(isPresented: $elegirArchivo, allowedContentTypes: [.image]) { r in
                guard case .success(let u) = r else { return }
                let acceso = u.startAccessingSecurityScopedResource()
                defer { if acceso { u.stopAccessingSecurityScopedResource() } }
                if let d = try? Data(contentsOf: u) { store.guardarLogo(d, tipo: tipoLogo, proyecto: proyecto) }
            }
            .onChange(of: itemLogo) { _, nuevo in
                guard let nuevo else { return }
                let t = tipoLogo
                Task {
                    if let d = try? await nuevo.loadTransferable(type: Data.self) { store.guardarLogo(d, tipo: t, proyecto: proyecto) }
                    itemLogo = nil
                }
            }
            .alert("Renombrar etiqueta", isPresented: Binding(get: { renombrando != nil }, set: { if !$0 { renombrando = nil } })) {
                TextField("Una palabra", text: $textoRenombrar).textInputAutocapitalization(.never)
                Button("Cancelar", role: .cancel) {}
                Button("Guardar") { if let e = renombrando { store.renombrarEtiqueta(e, a: textoRenombrar, en: proyecto) } }
            }
            .confirmationDialog("¿Borrar el proyecto y todas sus fotos?", isPresented: $confirmarBorrado, titleVisibility: .visible) {
                Button("Borrar", role: .destructive) {
                    store.borrarProyecto(proyecto)
                    dismiss()
                    alBorrar()
                }
            }
        }
    }

    private func crear() {
        if store.crearEtiqueta(nueva, en: proyecto) != nil { nueva = "" }
    }
}

/// Fila de un logo del sello del proyecto (elegir de Fotos o Archivos, cambiar o quitar).
struct GeoFilaLogo: View {
    let proyecto: UUID
    let tipo: TipoLogo
    var alElegirFoto: () -> Void
    var alElegirArchivo: () -> Void
    @ObservedObject private var store = GeoStore.shared
    @State private var imagen: UIImage?

    var body: some View {
        HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 8, style: .continuous).fill(Color(.tertiarySystemFill))
                if let imagen {
                    Image(uiImage: imagen).resizable().scaledToFit().padding(4)
                } else {
                    Image(systemName: tipo == .obra ? "building.2" : "building.columns").foregroundStyle(.secondary)
                }
            }
            .frame(width: 52, height: 40)
            VStack(alignment: .leading, spacing: 2) {
                Text(tipo.titulo)
                Text(imagen == nil ? "Opcional" : "Arriba a la derecha de la foto").font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            Menu {
                Button(action: alElegirFoto) { Label("Elegir de Fotos", systemImage: "photo.on.rectangle") }
                Button(action: alElegirArchivo) { Label("Elegir de Archivos", systemImage: "folder") }
                if imagen != nil {
                    Button(role: .destructive) { store.quitarLogo(tipo, proyecto: proyecto) } label: { Label("Quitar", systemImage: "trash") }
                }
            } label: {
                Text(imagen == nil ? "Elegir" : "Cambiar")
            }
        }
        .task(id: store.versionSello) {
            imagen = store.urlLogo(tipo, proyecto: proyecto).flatMap { UIImage(contentsOfFile: $0.path) }
        }
    }
}
