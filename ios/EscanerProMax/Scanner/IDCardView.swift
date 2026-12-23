import SwiftUI
import PhotosUI
import CoreImage

/// Modo DNI: anverso + reverso en una sola página A4 a tamaño real, con marca de agua «Copia solo para…» + fecha.
struct IDCardView: View {
    @Binding var ruta: [RutaEscaner]
    @ObservedObject private var store = DocumentStore.shared
    @Environment(\.horizontalSizeClass) private var hSize
    @Environment(\.verticalSizeClass) private var vSize
    @State private var anverso: UIImage? = Demo.es("docs.dni") ? ScannerDemo.tarjeta("DOCUMENTO DE IDENTIDAD", ejemplo: "ANVERSO · EJEMPLO") : nil
    @State private var reverso: UIImage? = Demo.es("docs.dni") ? ScannerDemo.tarjeta("REVERSO", ejemplo: "DATOS FICTICIOS") : nil
    @State private var conMarca = true
    @State private var finalidad = Demo.es("docs.dni") ? "alquiler de vivienda" : ""
    @State private var vista: UIImage?
    @State private var version = 0
    @State private var lado = 0
    @State private var verFotos = false
    @State private var foto: PhotosPickerItem?
    @State private var escanear = false
    @State private var ocupado: String?
    @State private var exito = 0

    private var horizontal: Bool { hSize == .regular || vSize == .compact }
    private var marca: String? { conMarca ? IDCardLayout.textoMarca(finalidad: finalidad) : nil }

    var body: some View {
        Group {
            if horizontal {
                HStack(alignment: .top, spacing: 24) {
                    previa.frame(maxWidth: .infinity, maxHeight: .infinity)
                    ScrollView { controles.padding(.vertical) }
                        .frame(width: hSize == .regular ? 380 : 330)
                }
                .padding(.horizontal)
            } else {
                ScrollView {
                    VStack(spacing: 20) {
                        previa.frame(height: 340)
                        controles
                    }
                    .padding()
                }
            }
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("Copia de DNI")
        .navigationBarTitleDisplayMode(.inline)
        .safeAreaInset(edge: .bottom) {
            Button { Task { await crear() } } label: {
                Label("Crear documento", systemImage: "doc.badge.plus")
                    .font(.headline)
                    .frame(maxWidth: 380)
                    .padding(.vertical, 6)
            }
            .buttonStyle(.borderedProminent)
            .buttonBorderShape(.capsule)
            .controlSize(.large)
            .disabled(anverso == nil)
            .padding(.bottom, 8)
        }
        .photosPicker(isPresented: $verFotos, selection: $foto, matching: .images)
        .onChange(of: foto) { _, item in
            guard let item else { return }
            foto = nil
            Task {
                if let d = try? await item.loadTransferable(type: Data.self), let i = UIImage(data: d) { await asignar(i) }
            }
        }
        .fullScreenCover(isPresented: $escanear) {
            DocumentCameraView(onFinish: { imgs in
                escanear = false
                if let i = imgs.first { Task { await asignar(i, yaRecortada: true) } }
            }, onCancel: { escanear = false })
            .ignoresSafeArea()
        }
        .task(id: "\(version)|\(conMarca)|\(finalidad)") {
            let a = anverso, r = reverso, m = marca
            try? await Task.sleep(for: .milliseconds(120))
            guard !Task.isCancelled else { return }
            vista = await Task.detached { IDCardLayout.componer(anverso: a, reverso: r, marca: m, dpi: 110) }.value
        }
        .trabajando(ocupado)
        .sensoryFeedback(.success, trigger: exito)
    }

    private var previa: some View {
        ZStack {
            if let vista {
                Image(uiImage: vista)
                    .resizable()
                    .scaledToFit()
                    .shadow(color: .black.opacity(0.18), radius: 10, y: 4)
                    .accessibilityLabel("Vista previa de la página A4")
            } else {
                ProgressView()
            }
        }
        .padding(.vertical, 12)
    }

    private var controles: some View {
        VStack(spacing: 20) {
            SeccionTarjeta(titulo: "Caras de la tarjeta", pie: "Se recortan solas. Al imprimir al 100 % miden 85,6 × 54 mm, como el original.") {
                HStack(spacing: 12) {
                    hueco("Anverso", imagen: anverso, i: 0)
                    hueco("Reverso", imagen: reverso, i: 1)
                }
            }
            SeccionTarjeta(titulo: "Marca de agua", pie: "Evita que la copia se use para otra cosa distinta de la que indicas.") {
                Toggle(isOn: $conMarca.animation()) { Label("Añadir marca de agua", systemImage: "checkmark.seal") }
                if conMarca {
                    TextField("Finalidad (p. ej. alquiler de vivienda)", text: $finalidad)
                        .padding(10)
                        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10))
                    Text(IDCardLayout.textoMarca(finalidad: finalidad))
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(.secondary)
                }
            }
        }
    }

    private func hueco(_ titulo: String, imagen: UIImage?, i: Int) -> some View {
        Menu {
            if DocumentCameraView.disponible {
                Button { lado = i; escanear = true } label: { Label("Escanear", systemImage: "doc.viewfinder") }
            }
            Button { lado = i; verFotos = true } label: { Label("Elegir de Fotos", systemImage: "photo.on.rectangle") }
            if imagen != nil {
                Button(role: .destructive) {
                    if i == 0 { anverso = nil } else { reverso = nil }
                    version += 1
                } label: { Label("Quitar", systemImage: "trash") }
            }
        } label: {
            VStack(spacing: 6) {
                ZStack {
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill(Color(.tertiarySystemFill))
                    if let imagen {
                        Image(uiImage: imagen).resizable().scaledToFill()
                    } else {
                        Image(systemName: i == 0 ? "person.text.rectangle" : "rectangle.and.text.magnifyingglass")
                            .font(.title2)
                            .foregroundStyle(.tint)
                    }
                }
                .aspectRatio(85.6 / 54, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(Color.primary.opacity(0.1)))
                Text(titulo).font(.caption.weight(.medium)).foregroundStyle(.primary)
            }
        }
        .accessibilityLabel(imagen == nil ? "Añadir \(titulo.lowercased())" : "\(titulo), cambiar")
    }

    /// Recorta la tarjeta con Vision, corrige la perspectiva y la deja en horizontal.
    private func asignar(_ img: UIImage, yaRecortada: Bool = false) async {
        ocupado = "Recortando tarjeta…"
        let res = await Task.detached(priority: .userInitiated) { () -> UIImage in
            let normal = Importador.orientada(img)
            guard let cg = normal.cgImage else { return normal }
            var ci = ScanFilterEngine.alOrigen(CIImage(cgImage: cg))
            if !yaRecortada, let q = ScanVision.detectarDocumento(en: cg) { ci = ScanFilterEngine.recortar(ci, q) }
            if ci.extent.height > ci.extent.width { ci = ScanFilterEngine.rotar(ci, 270) }
            return ScanFilterEngine.uiImage(ci) ?? normal
        }.value
        if lado == 0 { anverso = res } else { reverso = res }
        version += 1
        ocupado = nil
    }

    private func crear() async {
        ocupado = "Creando copia…"
        let a = anverso, r = reverso, m = marca
        let pagina = await Task.detached(priority: .userInitiated) { IDCardLayout.componer(anverso: a, reverso: r, marca: m, dpi: 300) }.value
        var doc = store.crear(nombre: "DNI (copia) \(NombreAutomatico.formato(.now))", imagenes: [pagina], filtro: .original)
        doc.etiquetas = ["DNI"]
        doc.nombreAutomatico = false
        store.actualizar(doc)
        ocupado = nil
        exito += 1
        if !ruta.isEmpty { ruta.removeLast() }
        ruta.append(.documento(doc.id))
    }
}
