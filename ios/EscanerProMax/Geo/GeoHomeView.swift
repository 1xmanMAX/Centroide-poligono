import SwiftUI

/// Destino de navegación: un proyecto (opcionalmente abriendo la cámara al entrar).
struct DestinoGeo: Hashable {
    let id: UUID
    var camara = false
    var mapa = false
}

/// Inicio de Foto GPS: proyectos como carpetas.
struct GeoHomeView: View {
    @ObservedObject private var store = GeoStore.shared
    @State private var ruta: [DestinoGeo] = GeoHomeView.rutaDemo
    @State private var busqueda = ""
    @State private var creando = false
    @State private var nombreNuevo = ""
    @State private var renombrando: ProyectoGeo?
    @State private var nombreEditado = ""
    @State private var borrando: ProyectoGeo?

    private let columnas = [GridItem(.adaptive(minimum: 158, maximum: 280), spacing: 16)]

    private var filtrados: [IndiceGeo] {
        let q = busqueda.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { return store.indices }
        return store.indices.filter { ind in
            ind.proyecto.nombre.localizedCaseInsensitiveContains(q)
                || ind.proyecto.etiquetas.contains { $0.localizedCaseInsensitiveContains(q) }
                || ind.fotos.contains { ($0.direccion ?? "").localizedCaseInsensitiveContains(q) || $0.descripcion.localizedCaseInsensitiveContains(q) }
        }
    }

    var body: some View {
        NavigationStack(path: $ruta) {
            ScrollView {
                if store.indices.isEmpty {
                    ContentUnavailableView {
                        Label("Sin proyectos", systemImage: "folder.badge.plus")
                    } description: {
                        Text("Crea un proyecto (una obra, un lote, una inspección) y toma fotos con fecha, hora y ubicación.")
                    } actions: {
                        Button("Nuevo proyecto") { pedirNombre() }.buttonStyle(.borderedProminent)
                    }
                    .padding(.top, 60)
                } else {
                    VStack(alignment: .leading, spacing: 18) {
                        if busqueda.isEmpty, let ultimo = store.indices.first {
                            botonRapido(ultimo)
                        }
                        LazyVGrid(columns: columnas, spacing: 20) {
                            ForEach(filtrados) { ind in
                                NavigationLink(value: DestinoGeo(id: ind.id)) {
                                    GeoTarjetaProyecto(indice: ind)
                                }
                                .buttonStyle(.plain)
                                .contextMenu { menu(ind.proyecto) }
                            }
                        }
                        if filtrados.isEmpty {
                            ContentUnavailableView.search(text: busqueda)
                        }
                    }
                    .padding(.horizontal)
                    .padding(.bottom, 24)
                }
            }
            .navigationTitle("Foto GPS")
            .searchable(text: $busqueda, prompt: "Buscar proyecto, etiqueta o dirección")
            .toolbar {
                ToolbarItem(placement: .primaryAction) {
                    Button { pedirNombre() } label: { Label("Nuevo proyecto", systemImage: "folder.badge.plus") }
                }
            }
            .navigationDestination(for: DestinoGeo.self) { d in
                if d.mapa {
                    GeoMapaView(proyecto: d.id)
                } else {
                    GeoProyectoView(id: d.id, abrirCamara: d.camara, ruta: $ruta)
                }
            }
            .alert("Nuevo proyecto", isPresented: $creando) {
                TextField("Nombre", text: $nombreNuevo)
                Button("Cancelar", role: .cancel) {}
                Button("Crear") {
                    let p = store.crearProyecto(nombreNuevo)
                    ruta.append(DestinoGeo(id: p.id))
                }
            } message: { Text("Por ejemplo: «Obra Av. Central» o «Inspección puente».") }
            .alert("Renombrar proyecto", isPresented: Binding(get: { renombrando != nil }, set: { if !$0 { renombrando = nil } })) {
                TextField("Nombre", text: $nombreEditado)
                Button("Cancelar", role: .cancel) {}
                Button("Guardar") { if let p = renombrando { store.renombrar(p.id, a: nombreEditado) } }
            }
            .confirmationDialog("¿Borrar «\(borrando?.nombre ?? "")»?", isPresented: Binding(get: { borrando != nil }, set: { if !$0 { borrando = nil } }),
                                titleVisibility: .visible) {
                Button("Borrar proyecto y sus fotos", role: .destructive) {
                    if let p = borrando { store.borrarProyecto(p.id) }
                }
            } message: { Text("Las fotos originales se eliminarán de este dispositivo.") }
        }
    }

    static var rutaDemo: [DestinoGeo] {
        guard Demo.activo, Demo.pantalla.hasPrefix("geo.") else { return [] }
        let p = DestinoGeo(id: GeoDemo.proyectoPrincipal)
        return Demo.pantalla == "geo.mapa" ? [p, DestinoGeo(id: p.id, mapa: true)] : [p]
    }

    private func pedirNombre() {
        nombreNuevo = ""
        creando = true
    }

    @ViewBuilder
    private func menu(_ p: ProyectoGeo) -> some View {
        Button { ruta.append(DestinoGeo(id: p.id, camara: true)) } label: { Label("Tomar foto", systemImage: "camera") }
        Button { nombreEditado = p.nombre; renombrando = p } label: { Label("Renombrar", systemImage: "pencil") }
        Button(role: .destructive) { borrando = p } label: { Label("Borrar", systemImage: "trash") }
    }

    /// Acceso directo a la cámara del último proyecto usado.
    private func botonRapido(_ ind: IndiceGeo) -> some View {
        Button {
            ruta.append(DestinoGeo(id: ind.id, camara: true))
        } label: {
            HStack(spacing: 14) {
                Image(systemName: "camera.fill")
                    .font(.title3)
                    .foregroundStyle(.white)
                    .frame(width: 48, height: 48)
                    .background(Circle().fill(.tint))
                VStack(alignment: .leading, spacing: 2) {
                    Text("Tomar foto").font(.headline)
                    Text(ind.proyecto.nombre).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
                Spacer()
                Image(systemName: "chevron.right").foregroundStyle(.tertiary)
            }
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Color(.secondarySystemGroupedBackground)))
        }
        .buttonStyle(.plain)
        .padding(.top, 4)
        .accessibilityHint("Abre la cámara en el proyecto \(ind.proyecto.nombre)")
    }
}

/// Tarjeta de proyecto con mosaico de portada (hasta 4 fotos).
struct GeoTarjetaProyecto: View {
    let indice: IndiceGeo
    @ObservedObject private var store = GeoStore.shared

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            mosaico
                .aspectRatio(4 / 3, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Color.primary.opacity(0.08)))
            VStack(alignment: .leading, spacing: 2) {
                Text(indice.proyecto.nombre)
                    .font(.headline)
                    .lineLimit(2)
                    .foregroundStyle(.primary)
                Text(subtitulo)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            .padding(.horizontal, 2)
        }
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }

    private var subtitulo: String {
        let n = indice.fotos.count
        let fotos = n == 1 ? "1 foto" : "\(n) fotos"
        guard let u = indice.ultimaFecha else { return fotos }
        return "\(fotos) · \(GeoFormato.diaCorto(u))"
    }

    @ViewBuilder
    private var mosaico: some View {
        let fotos = Array(indice.fotosOrdenadas.prefix(4))
        let urls = fotos.map { store.url($0, proyecto: indice.id) }
        GeometryReader { geo in
            let h: CGFloat = 2
            switch urls.count {
            case 0:
                ZStack {
                    Rectangle().fill(Color(.secondarySystemGroupedBackground))
                    Image(systemName: "folder.fill")
                        .font(.system(size: 44))
                        .foregroundStyle(.tint)
                        .symbolRenderingMode(.hierarchical)
                }
            case 1, 2:
                GeoMiniatura(url: urls[0], lado: 520, foto: fotos[0])
            case 3:
                HStack(spacing: h) {
                    GeoMiniatura(url: urls[0], lado: 420, foto: fotos[0]).frame(width: (geo.size.width - h) * 0.62)
                    VStack(spacing: h) {
                        GeoMiniatura(url: urls[1], lado: 260, foto: fotos[1])
                        GeoMiniatura(url: urls[2], lado: 260, foto: fotos[2])
                    }
                }
            default:
                VStack(spacing: h) {
                    HStack(spacing: h) {
                        GeoMiniatura(url: urls[0], lado: 300, foto: fotos[0])
                        GeoMiniatura(url: urls[1], lado: 300, foto: fotos[1])
                    }
                    HStack(spacing: h) {
                        GeoMiniatura(url: urls[2], lado: 300, foto: fotos[2])
                        GeoMiniatura(url: urls[3], lado: 300, foto: fotos[3])
                    }
                }
            }
        }
    }
}
