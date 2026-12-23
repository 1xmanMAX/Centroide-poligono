import SwiftUI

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

    private var ind: IndiceGeo? { store.indice(proyecto) }

    var body: some View {
        NavigationStack {
            Form {
                Section("Nombre") {
                    TextField("Nombre del proyecto", text: $nombre)
                        .onSubmit { store.renombrar(proyecto, a: nombre) }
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
