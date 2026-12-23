import SwiftUI
import PhotosUI
import UniformTypeIdentifiers

struct VaultView: View {
    @EnvironmentObject private var store: VaultStore

    var body: some View {
        NavigationStack {
            Group {
                if store.desbloqueada { VaultContenido() } else { VaultBloqueada() }
            }
            .navigationTitle("Bóveda")
        }
        .task {
            if Demo.es("boveda.abierta") { await store.desbloquear() }
        }
    }
}

private struct VaultBloqueada: View {
    @EnvironmentObject private var store: VaultStore

    var body: some View {
        VStack(spacing: 20) {
            Spacer()
            Image(systemName: "lock.shield.fill")
                .font(.system(size: 72))
                .foregroundStyle(.tint)
                .symbolRenderingMode(.hierarchical)
            Text("Tus documentos esenciales")
                .font(.title2.bold())
            Text("DNI, pasaporte, tarjetas y contratos cifrados por iOS, fuera de las copias de iCloud y protegidos con \(store.tipoBiometria).")
                .font(.callout)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .frame(maxWidth: 420)
            Button {
                Task { await store.desbloquear() }
            } label: {
                Label("Desbloquear", systemImage: store.tipoBiometria == "Touch ID" ? "touchid" : "faceid")
                    .frame(maxWidth: 320)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            if let e = store.error {
                Text(e).font(.footnote).foregroundStyle(.red).multilineTextAlignment(.center)
            }
            Spacer()
        }
        .padding()
        .frame(maxWidth: .infinity)
    }
}

private struct VaultContenido: View {
    @EnvironmentObject private var store: VaultStore
    @State private var busqueda = ""
    @State private var escanear = false
    @State private var importarArchivo = false
    @State private var fotos: [PhotosPickerItem] = []
    @State private var verFotos = false
    @State private var vista: URLsCompartidas?
    @State private var compartir: URLsCompartidas?
    @State private var editando: VaultItem?
    @State private var categoriaNueva: VaultCategoria = .identidad

    private let columnas = [GridItem(.adaptive(minimum: 150, maximum: 220), spacing: 14)]

    private var filtrados: [VaultItem] {
        busqueda.isEmpty ? store.items : store.items.filter {
            $0.nombre.localizedCaseInsensitiveContains(busqueda) || $0.categoria.nombre.localizedCaseInsensitiveContains(busqueda)
        }
    }

    var body: some View {
        ScrollView {
            if store.items.isEmpty {
                ContentUnavailableView("La Bóveda está vacía", systemImage: "lock.doc",
                                       description: Text("Escanea tu DNI o importa documentos con el botón +."))
                    .padding(.top, 60)
            }
            if !store.proximosACaducar.isEmpty {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(store.proximosACaducar) { item in
                        Label {
                            Text("\(item.nombre) caduca \(item.caduca!, format: .relative(presentation: .named))")
                        } icon: { Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange) }
                        .font(.subheadline)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(12)
                .background(.orange.opacity(0.12), in: RoundedRectangle(cornerRadius: 14))
                .padding(.horizontal)
            }
            LazyVStack(alignment: .leading, spacing: 18, pinnedViews: []) {
                ForEach(VaultCategoria.allCases) { cat in
                    let del = filtrados.filter { $0.categoria == cat }
                    if !del.isEmpty {
                        Label(cat.nombre, systemImage: cat.icono)
                            .font(.headline)
                            .padding(.horizontal)
                        LazyVGrid(columns: columnas, spacing: 14) {
                            ForEach(del) { item in
                                VaultTarjeta(item: item)
                                    .onTapGesture { vista = URLsCompartidas(urls: [store.url(de: item)]) }
                                    .contextMenu {
                                        Button("Compartir", systemImage: "square.and.arrow.up") {
                                            if let u = store.copiaParaCompartir(item) { compartir = URLsCompartidas(urls: [u]) }
                                        }
                                        Button("Editar", systemImage: "pencil") { editando = item }
                                        Button("Eliminar", systemImage: "trash", role: .destructive) { store.eliminar(item) }
                                    }
                            }
                        }
                        .padding(.horizontal)
                    }
                }
            }
            .padding(.vertical)
        }
        .searchable(text: $busqueda, prompt: "Buscar en la Bóveda")
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button("Bloquear", systemImage: "lock") { store.bloquear() }
            }
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Picker("Categoría", selection: $categoriaNueva) {
                        ForEach(VaultCategoria.allCases) { Label($0.nombre, systemImage: $0.icono).tag($0) }
                    }
                    Divider()
                    if DocumentCameraView.disponible {
                        Button("Escanear", systemImage: "doc.viewfinder") { escanear = true }
                    }
                    Button("Desde Fotos", systemImage: "photo") { verFotos = true }
                    Button("Desde Archivos", systemImage: "folder") { importarArchivo = true }
                } label: { Image(systemName: "plus") }
            }
        }
        .photosPicker(isPresented: $verFotos, selection: $fotos, matching: .images)
        .onChange(of: fotos) { _, nuevos in
            Task {
                for f in nuevos {
                    if let data = try? await f.loadTransferable(type: Data.self), let img = UIImage(data: data) {
                        store.importar(imagen: img, nombre: categoriaNueva.nombre, categoria: categoriaNueva)
                    }
                }
                fotos = []
            }
        }
        .fileImporter(isPresented: $importarArchivo, allowedContentTypes: [.pdf, .image], allowsMultipleSelection: true) { r in
            if case .success(let urls) = r { urls.forEach { store.importar(url: $0, categoria: categoriaNueva) } }
        }
        .fullScreenCover(isPresented: $escanear) {
            DocumentCameraView { imgs in
                escanear = false
                Task {
                    if let pdf = try? await PDFBuilder.pdfSimple(imagenes: imgs, nombre: categoriaNueva.nombre) {
                        store.importar(url: pdf, nombre: categoriaNueva.nombre, categoria: categoriaNueva, mover: true)
                    }
                }
            } onCancel: { escanear = false }
            .ignoresSafeArea()
        }
        .sheet(item: $vista) { QuickLookView(urls: $0.urls).ignoresSafeArea() }
        .sheet(item: $compartir, onDismiss: { try? FileStore.fm.removeItem(at: FileStore.temporal) }) { ShareSheet(items: $0.urls) }
        .sheet(item: $editando) { item in VaultEditar(item: item) }
    }
}

private struct VaultTarjeta: View {
    @EnvironmentObject private var store: VaultStore
    let item: VaultItem

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Miniatura(url: store.url(de: item))
                .frame(height: 110)
                .frame(maxWidth: .infinity)
                .clipShape(RoundedRectangle(cornerRadius: 10))
            Text(item.nombre).font(.subheadline.weight(.semibold)).lineLimit(1)
            Text(item.fecha, format: .dateTime.day().month().year())
                .font(.caption).foregroundStyle(.secondary)
        }
        .padding(10)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 14))
        .contentShape(RoundedRectangle(cornerRadius: 14))
    }
}

private struct VaultEditar: View {
    @EnvironmentObject private var store: VaultStore
    @Environment(\.dismiss) private var dismiss
    @State var item: VaultItem
    @State private var conCaducidad = false

    var body: some View {
        NavigationStack {
            Form {
                TextField("Nombre", text: $item.nombre)
                Picker("Categoría", selection: $item.categoria) {
                    ForEach(VaultCategoria.allCases) { Label($0.nombre, systemImage: $0.icono).tag($0) }
                }
                Toggle("Avisar de caducidad", isOn: $conCaducidad)
                if conCaducidad {
                    DatePicker("Caduca", selection: Binding(get: { item.caduca ?? .now }, set: { item.caduca = $0 }), displayedComponents: .date)
                }
                Section("Nota") { TextField("Número, observaciones…", text: $item.nota, axis: .vertical) }
            }
            .navigationTitle("Editar")
            .navigationBarTitleDisplayMode(.inline)
            .onAppear { conCaducidad = item.caduca != nil }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Guardar") {
                        if !conCaducidad { item.caduca = nil }
                        store.actualizar(item); dismiss()
                    }
                }
            }
        }
    }
}
