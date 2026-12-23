import SwiftUI
import PhotosUI
import Photos
import ImageIO

struct IdFoto: Identifiable, Hashable { let id: UUID }

struct GrupoDia: Identifiable {
    let dia: Date
    let fotos: [FotoGeo]
    var id: Date { dia }
}

/// Qué exportar (seleccionadas o todas/filtradas).
struct PedidoExport: Identifiable {
    let id = UUID()
    let seleccion: [UUID]
}

/// Filtros del panel plegable.
struct FiltroGeo: Equatable {
    var etiqueta: String?
    var usarDesde = false
    var desde = Calendar.current.startOfDay(for: Date().addingTimeInterval(-7 * 86400))
    var usarHasta = false
    var hasta = Date()
    var soloSinGPS = false

    var activoPanel: Bool { usarDesde || usarHasta || soloSinGPS }

    func aplicar(_ fotos: [FotoGeo]) -> [FotoGeo] {
        fotos.filter { f in
            if let e = etiqueta, f.etiqueta != e { return false }
            if usarDesde, f.fecha < Calendar.current.startOfDay(for: desde) { return false }
            if usarHasta, let fin = Calendar.current.date(byAdding: .day, value: 1, to: Calendar.current.startOfDay(for: hasta)), f.fecha >= fin { return false }
            if soloSinGPS, f.tieneGPS { return false }
            return true
        }
    }
}

/// Galería del proyecto (estilo Telegram): etiquetas arriba, rejilla por días, pellizcar para columnas, selección múltiple.
struct GeoProyectoView: View {
    let id: UUID
    var abrirCamara = false
    var ruta: Binding<[DestinoGeo]> = .constant([])

    @ObservedObject private var store = GeoStore.shared
    @Environment(\.dismiss) private var dismiss
    @Environment(\.horizontalSizeClass) private var claseH
    @AppStorage("pref.geo.columnas") private var columnasGuardadas = 0
    @State private var filtro = FiltroGeo()
    @State private var verFiltros = false
    @State private var seleccionando = false
    @State private var seleccion: Set<UUID> = []
    @State private var visor: IdFoto?
    @State private var camara = false
    @State private var camaraSistema = false
    @State private var importados: [PhotosPickerItem] = []
    @State private var exportar: PedidoExport?
    @State private var ajustes = false
    @State private var nuevaEtiqueta = false
    @State private var textoEtiqueta = ""
    @State private var borrarSeleccion = false
    @State private var compartir: URLsCompartidas?
    @State private var trabajando: String?
    @State private var escalaPellizco: CGFloat = 1
    @State private var abierto = false

    private var indice: IndiceGeo? { store.indice(id) }
    private var todas: [FotoGeo] { indice?.fotosOrdenadas ?? [] }
    private var visibles: [FotoGeo] { filtro.aplicar(todas) }

    private var columnas: Int {
        if columnasGuardadas >= 2 && columnasGuardadas <= 6 { return columnasGuardadas }
        return claseH == .regular ? 5 : 3
    }

    private var grupos: [GrupoDia] {
        let cal = Calendar.current
        let d = Dictionary(grouping: visibles) { cal.startOfDay(for: $0.fecha) }
        return d.keys.sorted(by: >).map { GrupoDia(dia: $0, fotos: d[$0] ?? []) }
    }

    var body: some View {
        Group {
            if let indice {
                contenido(indice)
            } else {
                ContentUnavailableView("Proyecto no encontrado", systemImage: "folder.badge.questionmark")
            }
        }
        .navigationTitle(indice?.proyecto.nombre ?? "Proyecto")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar { barra }
        .onAppear(perform: alAparecer)
        .fullScreenCover(item: $visor) { v in
            GeoVisorView(proyecto: id, fotos: visibles.map(\.id), inicial: v.id)
        }
        .fullScreenCover(isPresented: $camara) {
            GeoCamaraView(proyecto: id, etiqueta: filtro.etiqueta)
        }
        .fullScreenCover(isPresented: $camaraSistema) {
            GeoCamaraSistema { datos in
                camaraSistema = false
                guard let datos else { return }
                Task { await guardarDeCamaraSistema(datos) }
            }
            .ignoresSafeArea()
        }
        .sheet(item: $exportar) { p in
            GeoExportarView(proyecto: id, seleccion: p.seleccion.isEmpty ? visibles.map(\.id) : p.seleccion,
                            soloSeleccion: !p.seleccion.isEmpty)
        }
        .sheet(isPresented: $ajustes) {
            GeoAjustesProyectoView(proyecto: id) { dismiss() }
        }
        .sheet(item: $compartir) { c in ShareSheet(items: c.urls) }
        .alert("Nueva etiqueta", isPresented: $nuevaEtiqueta) {
            TextField("Una palabra", text: $textoEtiqueta)
                .textInputAutocapitalization(.never)
            Button("Cancelar", role: .cancel) {}
            Button("Crear") {
                if let e = store.crearEtiqueta(textoEtiqueta, en: id) {
                    if seleccionando && !seleccion.isEmpty { store.etiquetar(seleccion, con: e, en: id) } else { filtro.etiqueta = e }
                }
            }
        } message: { Text("Las etiquetas son de una sola palabra: tierras, drenaje, nivelación…") }
        .confirmationDialog("¿Borrar \(seleccion.count) fotos?", isPresented: $borrarSeleccion, titleVisibility: .visible) {
            Button("Borrar", role: .destructive) {
                store.borrar(seleccion, en: id)
                seleccion = []
                seleccionando = false
            }
        }
        .onChange(of: importados) { _, items in
            guard !items.isEmpty else { return }
            importados = []
            Task { await importar(items) }
        }
        .overlay {
            if let trabajando {
                ProgressView(trabajando)
                    .padding(24)
                    .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
            }
        }
        .sensoryFeedback(.selection, trigger: seleccion)
        .sensoryFeedback(.impact(weight: .light), trigger: columnas)
    }

    private func alAparecer() {
        guard !abierto else { return }
        abierto = true
        GeoUbicacion.shared.iniciar()
        Task {
            try? await Task.sleep(for: .milliseconds(350))
            if abrirCamara || Demo.es("geo.camara") { camara = true }
            if Demo.es("geo.visor"), let f = todas.first(where: { $0.descripcion.contains("Buzón") }) ?? todas.first { visor = IdFoto(id: f.id) }
            if Demo.es("geo.exportar") { exportar = PedidoExport(seleccion: []) }
            await GeoMapas.completar(id)
            await store.completarDirecciones(id)
        }
    }

    // MARK: Contenido

    @ViewBuilder
    private func contenido(_ ind: IndiceGeo) -> some View {
        VStack(spacing: 0) {
            barraEtiquetas(ind)
            galeria(ind)
        }
    }

    private func galeria(_ ind: IndiceGeo) -> some View {
        ScrollView {
            if verFiltros { panelFiltros(ind).transition(.move(edge: .top).combined(with: .opacity)) }
            if visibles.isEmpty {
                vacio
            } else {
                rejilla
            }
        }
        .coordinateSpace(name: "rejilla")
        .simultaneousGesture(
            MagnifyGesture()
                .onChanged { escalaPellizco = $0.magnification }
                .onEnded { v in
                    escalaPellizco = 1
                    var n = columnas
                    if v.magnification > 1.15 { n -= 1 } else if v.magnification < 0.87 { n += 1 }
                    n = min(6, max(2, n))
                    if n != columnas { withAnimation(.snappy) { columnasGuardadas = n } }
                }
        )
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if seleccionando { barraSeleccion(ind) } else { barraCamara }
        }
        .animation(.snappy, value: verFiltros)
    }

    private var vacio: some View {
        ContentUnavailableView {
            Label(todas.isEmpty ? "Aún no hay fotos" : "Ninguna foto con este filtro", systemImage: todas.isEmpty ? "camera" : "line.3.horizontal.decrease.circle")
        } description: {
            Text(todas.isEmpty ? "Toca el botón de la cámara. Cada foto guarda la fecha, la hora y la ubicación." : "Cambia la etiqueta o los filtros.")
        }
        .padding(.top, 60)
    }

    private var rejilla: some View {
        let cols = Array(repeating: GridItem(.flexible(), spacing: 2), count: columnas)
        return LazyVGrid(columns: cols, spacing: 2, pinnedViews: [.sectionHeaders]) {
            ForEach(grupos) { g in
                Section {
                    ForEach(g.fotos) { f in celda(f) }
                } header: {
                    cabeceraDia(g.dia, fotos: g.fotos)
                }
            }
        }
        .padding(.bottom, 8)
    }

    private func cabeceraDia(_ dia: Date, fotos: [FotoGeo]) -> some View {
        HStack {
            Text(GeoProyectoView.tituloDia(dia))
                .font(.subheadline.weight(.semibold))
            Text("\(fotos.count)").font(.caption).foregroundStyle(.secondary)
            Spacer()
            if seleccionando {
                let todasDia = Set(fotos.map(\.id))
                Button(todasDia.isSubset(of: seleccion) ? "Quitar" : "Seleccionar") {
                    if todasDia.isSubset(of: seleccion) { seleccion.subtract(todasDia) } else { seleccion.formUnion(todasDia) }
                }
                .font(.caption.weight(.semibold))
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 7)
        .frame(maxWidth: .infinity)
        .background(.bar)
    }

    static func tituloDia(_ d: Date) -> String {
        let t = GeoFormato.dia(d)
        return t.prefix(1).uppercased() + String(t.dropFirst())
    }

    private func celda(_ f: FotoGeo) -> some View {
        let marcada = seleccion.contains(f.id)
        return Color.clear
            .aspectRatio(1, contentMode: .fit)
            .overlay { GeoMiniatura(url: store.url(f, proyecto: id), lado: columnas <= 3 ? 600 : 420, foto: f) }
            .clipped()
            .overlay(alignment: .bottomLeading) {
                if !f.tieneGPS {
                    Image(systemName: "location.slash.fill")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(.white)
                        .padding(4)
                        .background(Circle().fill(.black.opacity(0.45)))
                        .padding(4)
                        .accessibilityLabel("Sin GPS")
                }
            }
            .overlay(alignment: .topTrailing) {
                if seleccionando {
                    Image(systemName: marcada ? "checkmark.circle.fill" : "circle")
                        .font(.title3)
                        .symbolRenderingMode(marcada ? .multicolor : .monochrome)
                        .foregroundStyle(marcada ? AnyShapeStyle(.tint) : AnyShapeStyle(Color.white))
                        .background(Circle().fill(marcada ? Color.white : Color.black.opacity(0.2)).padding(2))
                        .shadow(radius: 2)
                        .padding(5)
                }
            }
            .overlay {
                if marcada { Rectangle().fill(.tint.opacity(0.18)) }
            }
            .scaleEffect(marcada ? 0.94 : 1)
            .animation(.snappy(duration: 0.15), value: marcada)
            .contentShape(Rectangle())
            .onTapGesture {
                if seleccionando { alternar(f.id) } else { visor = IdFoto(id: f.id) }
            }
            .onLongPressGesture(minimumDuration: 0.35) {
                if !seleccionando { seleccionando = true }
                alternar(f.id)
            }
            .accessibilityElement()
            .accessibilityLabel(etiquetaAccesible(f))
            .accessibilityAddTraits(marcada ? [.isButton, .isSelected] : .isButton)
    }

    private func etiquetaAccesible(_ f: FotoGeo) -> String {
        var s = "Foto del \(GeoFormato.fechaHora(f.fecha))"
        if let e = f.etiqueta { s += ", etiqueta \(e)" }
        if !f.tieneGPS { s += ", sin GPS" }
        return s
    }

    private func alternar(_ id: UUID) {
        if seleccion.contains(id) { seleccion.remove(id) } else { seleccion.insert(id) }
    }

    // MARK: Barras

    private func barraEtiquetas(_ ind: IndiceGeo) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                chip("Todas", cantidad: todas.count, activo: filtro.etiqueta == nil) { filtro.etiqueta = nil }
                ForEach(ind.proyecto.etiquetas, id: \.self) { e in
                    chip(e, cantidad: todas.filter { $0.etiqueta == e }.count, activo: filtro.etiqueta == e) {
                        filtro.etiqueta = filtro.etiqueta == e ? nil : e
                    }
                    .contextMenu {
                        Button { store.archivarEtiqueta(e, en: id); if filtro.etiqueta == e { filtro.etiqueta = nil } } label: {
                            Label("Archivar etiqueta", systemImage: "archivebox")
                        }
                    }
                }
                Button {
                    textoEtiqueta = ""
                    nuevaEtiqueta = true
                } label: {
                    Image(systemName: "plus")
                        .font(.subheadline.weight(.semibold))
                        .frame(width: 34, height: 34)
                        .background(Circle().strokeBorder(Color.secondary.opacity(0.4)))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Nueva etiqueta")
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
        }
        .background(.bar)
        .overlay(alignment: .bottom) { Divider() }
    }

    private func chip(_ texto: String, cantidad: Int, activo: Bool, accion: @escaping () -> Void) -> some View {
        Button(action: accion) {
            HStack(spacing: 5) {
                Text(texto).font(.subheadline.weight(activo ? .semibold : .regular))
                Text("\(cantidad)").font(.caption.monospacedDigit()).opacity(0.75)
            }
            .padding(.horizontal, 13)
            .frame(minHeight: 34)
            .foregroundStyle(activo ? AnyShapeStyle(Color.white) : AnyShapeStyle(Color.primary))
            .background(Capsule().fill(activo ? AnyShapeStyle(.tint) : AnyShapeStyle(Color(.secondarySystemFill))))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(activo ? .isSelected : [])
    }

    private func panelFiltros(_ ind: IndiceGeo) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Label("Filtrar", systemImage: "line.3.horizontal.decrease.circle").font(.headline)
                Spacer()
                if filtro.activoPanel || filtro.etiqueta != nil {
                    Button("Limpiar") { filtro = FiltroGeo() }.font(.subheadline)
                }
            }
            Toggle(isOn: $filtro.usarDesde) {
                HStack {
                    Text("Desde")
                    Spacer()
                    DatePicker("Desde", selection: $filtro.desde, displayedComponents: .date).labelsHidden().disabled(!filtro.usarDesde)
                }
            }
            Toggle(isOn: $filtro.usarHasta) {
                HStack {
                    Text("Hasta")
                    Spacer()
                    DatePicker("Hasta", selection: $filtro.hasta, displayedComponents: .date).labelsHidden().disabled(!filtro.usarHasta)
                }
            }
            Picker("Etiqueta", selection: $filtro.etiqueta) {
                Text("Todas").tag(String?.none)
                ForEach(ind.proyecto.etiquetas, id: \.self) { Text($0).tag(String?.some($0)) }
            }
            .pickerStyle(.menu)
            Toggle("Solo fotos sin GPS", isOn: $filtro.soloSinGPS)
            Text("\(visibles.count) de \(todas.count) fotos").font(.caption).foregroundStyle(.secondary)
        }
        .padding(14)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color(.secondarySystemGroupedBackground)))
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
    }

    private var barraCamara: some View {
        HStack(alignment: .center) {
            PhotosPicker(selection: $importados, maxSelectionCount: 50, matching: .images,
                         preferredItemEncoding: .current, photoLibrary: .shared()) {
                botonRedondo("photo.on.rectangle.angled", texto: "Fotos")
            }
            .accessibilityLabel("Importar de Fotos")
            Spacer()
            Button {
                camara = true
            } label: {
                Image(systemName: "camera.fill")
                    .font(.system(size: 28, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 74, height: 74)
                    .background(Circle().fill(.tint))
                    .shadow(color: .black.opacity(0.2), radius: 8, y: 3)
            }
            .accessibilityLabel("Tomar foto")
            Spacer()
            Button {
                camaraSistema = true
            } label: {
                botonRedondo("iphone.rear.camera", texto: "iPhone")
            }
            .disabled(!GeoCamaraSistema.disponible && !Demo.activo)
            .accessibilityLabel("Cámara del iPhone")
        }
        .padding(.horizontal, 36)
        .padding(.top, 10)
        .padding(.bottom, 6)
        .frame(maxWidth: 520)
        .frame(maxWidth: .infinity)
        .background(alignment: .bottom) {
            LinearGradient(colors: [Color(.systemBackground).opacity(0), Color(.systemBackground).opacity(0.9)], startPoint: .top, endPoint: .center)
                .ignoresSafeArea()
        }
    }

    private func botonRedondo(_ icono: String, texto: String) -> some View {
        VStack(spacing: 3) {
            Image(systemName: icono)
                .font(.title3)
                .frame(width: 48, height: 48)
                .background(Circle().fill(.regularMaterial))
            Text(texto).font(.caption2).foregroundStyle(.secondary)
        }
    }

    private func barraSeleccion(_ ind: IndiceGeo) -> some View {
        HStack(spacing: 0) {
            accionSeleccion("Compartir", icono: "square.and.arrow.up") { Task { await compartirSeleccion() } }
            Menu {
                Button { store.etiquetar(seleccion, con: nil, en: id) } label: { Label("Sin etiqueta", systemImage: "tag.slash") }
                ForEach(ind.proyecto.etiquetas, id: \.self) { e in
                    Button(e) { store.etiquetar(seleccion, con: e, en: id) }
                }
                Button { textoEtiqueta = ""; nuevaEtiqueta = true } label: { Label("Nueva etiqueta…", systemImage: "plus") }
            } label: {
                etiquetaAccion("Etiquetar", icono: "tag")
            }
            .frame(maxWidth: .infinity)
            accionSeleccion("Exportar", icono: "shippingbox") { exportar = PedidoExport(seleccion: visibles.map(\.id).filter(seleccion.contains)) }
            accionSeleccion("Borrar", icono: "trash", rol: .destructive) { borrarSeleccion = true }
        }
        .disabled(seleccion.isEmpty)
        .padding(.vertical, 8)
        .background(.bar)
        .overlay(alignment: .top) { Divider() }
    }

    private func accionSeleccion(_ t: String, icono: String, rol: ButtonRole? = nil, accion: @escaping () -> Void) -> some View {
        Button(role: rol, action: accion) { etiquetaAccion(t, icono: icono) }
            .frame(maxWidth: .infinity)
            .foregroundStyle(rol == .destructive ? AnyShapeStyle(Color.red) : AnyShapeStyle(.tint))
    }

    private func etiquetaAccion(_ t: String, icono: String) -> some View {
        VStack(spacing: 3) {
            Image(systemName: icono).font(.title3)
            Text(t).font(.caption2)
        }
        .frame(maxWidth: .infinity, minHeight: 44)
    }

    @ToolbarContentBuilder
    private var barra: some ToolbarContent {
        ToolbarItemGroup(placement: .topBarTrailing) {
            if seleccionando {
                Button(seleccion.count == visibles.count ? "Ninguna" : "Todas") {
                    seleccion = seleccion.count == visibles.count ? [] : Set(visibles.map(\.id))
                }
                Button("Listo") { seleccionando = false; seleccion = [] }.bold()
            } else {
                Button("Seleccionar") { seleccionando = true }
                    .disabled(todas.isEmpty)
                Menu {
                    Button { exportar = PedidoExport(seleccion: []) } label: { Label("Exportar", systemImage: "square.and.arrow.up.on.square") }
                        .disabled(todas.isEmpty)
                    Button { verFiltros.toggle() } label: {
                        Label(verFiltros ? "Ocultar filtros" : "Filtrar", systemImage: "line.3.horizontal.decrease.circle")
                    }
                    Button { ruta.wrappedValue.append(DestinoGeo(id: id, mapa: true)) } label: { Label("Mapa", systemImage: "map") }
                        .disabled(!todas.contains(where: \.tieneGPS))
                    Divider()
                    Button { ajustes = true } label: { Label("Ajustes del proyecto", systemImage: "gearshape") }
                } label: {
                    Image(systemName: filtro.activoPanel ? "line.3.horizontal.decrease.circle.fill" : "ellipsis.circle")
                        .accessibilityLabel("Más opciones")
                }
            }
        }
    }

    // MARK: Acciones

    private func compartirSeleccion() async {
        let fotos = visibles.filter { seleccion.contains($0.id) }
        guard !fotos.isEmpty else { return }
        trabajando = "Preparando \(fotos.count) fotos…"
        let calidad = GeoExportQuality(rawValue: UserDefaults.standard.string(forKey: Pref.geoCalidadExport) ?? "") ?? .hd
        let sello = UserDefaults.standard.object(forKey: Pref.geoSello) as? Bool ?? true
        let pares = fotos.map { ($0, store.url($0, proyecto: id)) }
        let urls = await Task.detached(priority: .userInitiated) {
            GeoExportador.jpgs(pares, calidad: calidad, sello: sello)
        }.value
        trabajando = nil
        if !urls.isEmpty { compartir = URLsCompartidas(urls: urls) }
    }

    private func importar(_ items: [PhotosPickerItem]) async {
        trabajando = "Importando \(items.count) fotos…"
        defer { trabajando = nil }
        var pedirPermiso = true
        for item in items {
            guard let datos = try? await item.loadTransferable(type: Data.self) else { continue }
            var gps = GeoMetadata.leerGPS(datos)
            var fecha: Date?
            if let src = CGImageSourceCreateWithData(datos as CFData, nil) { fecha = GeoMetadata.leerFecha(src) }
            if gps == nil || fecha == nil, let ident = item.itemIdentifier {
                if pedirPermiso && PHPhotoLibrary.authorizationStatus(for: .readWrite) == .notDetermined {
                    pedirPermiso = false
                    _ = await PHPhotoLibrary.requestAuthorization(for: .readWrite)
                }
                if let asset = PHAsset.fetchAssets(withLocalIdentifiers: [ident], options: nil).firstObject {
                    if gps == nil, let l = asset.location {
                        gps = DatosGPS(lat: l.coordinate.latitude, lon: l.coordinate.longitude,
                                       altitud: l.verticalAccuracy >= 0 ? l.altitude : nil,
                                       precision: l.horizontalAccuracy >= 0 ? l.horizontalAccuracy : nil, rumbo: nil)
                    }
                    if fecha == nil { fecha = asset.creationDate }
                }
            }
            var direccion: String?
            if let g = gps { direccion = await GeoUbicacion.shared.direccion(lat: g.lat, lon: g.lon) }
            await store.agregar(datos: datos, en: id, fecha: fecha ?? Date(), gps: gps, direccion: direccion,
                                etiqueta: filtro.etiqueta, origen: "fotos")
        }
    }

    private func guardarDeCamaraSistema(_ datos: Data) async {
        let u = GeoUbicacion.shared
        let gps = u.datosActuales
        await store.agregar(datos: datos, en: id, fecha: Date(), gps: gps, direccion: gps == nil ? nil : u.direccionActual,
                            etiqueta: filtro.etiqueta, origen: "iphone")
        UINotificationFeedbackGenerator().notificationOccurred(.success)
    }
}

/// Generación de archivos para compartir/exportar (fuera del hilo principal).
enum GeoExportador {
    static func carpetaNueva(_ nombre: String) -> URL {
        let url = FileStore.temporal.appending(path: "\(FileStore.nombreSeguro(nombre))-\(UUID().uuidString.prefix(6))")
        return FileStore.dir(url)
    }

    static func jpgs(_ fotos: [(FotoGeo, URL)], calidad: GeoExportQuality, sello: Bool, carpeta: URL? = nil) -> [URL] {
        let destino = carpeta ?? carpetaNueva("Fotos")
        var urls: [URL] = []
        for (i, (f, url)) in fotos.enumerated() {
            autoreleasepool {
                guard let data = GeoImagen.exportar(url, foto: f, calidad: calidad, sello: sello) else { return }
                let u = destino.appending(path: GeoExport.nombreFoto(f, numero: i + 1))
                if (try? data.write(to: u)) != nil { urls.append(u) }
            }
        }
        return urls
    }
}
