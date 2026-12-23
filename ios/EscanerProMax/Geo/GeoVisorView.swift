import SwiftUI
import MapKit

/// Visor estilo galería Samsung: deslizar entre fotos, pellizcar para zoom y deslizar hacia arriba para ver los detalles.
struct GeoVisorView: View {
    let proyecto: UUID
    let fotos: [UUID]
    let inicial: UUID

    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var store = GeoStore.shared
    @State private var actual: UUID
    @State private var detalles = Demo.es("geo.visor")
    @State private var barras = true
    @State private var arrastre: CGFloat = 0
    @State private var compartir: URLsCompartidas?
    @State private var borrar = false
    @State private var preparando = false
    /// Ver el original sin sello (el sello nunca se graba en el original).
    @State private var verOriginal = false
    @AppStorage(Pref.geoSello) private var sello = true

    init(proyecto: UUID, fotos: [UUID], inicial: UUID) {
        self.proyecto = proyecto
        self.fotos = fotos
        self.inicial = inicial
        _actual = State(initialValue: inicial)
    }

    private var lista: [FotoGeo] {
        guard let ind = store.indice(proyecto) else { return [] }
        let porId = Dictionary(uniqueKeysWithValues: ind.fotos.map { ($0.id, $0) })
        return fotos.compactMap { porId[$0] }
    }

    private var foto: FotoGeo? { store.indice(proyecto)?.fotos.first { $0.id == actual } }

    var body: some View {
        GeometryReader { geo in
            let horizontal = geo.size.width > geo.size.height
            ZStack {
                Color.black.ignoresSafeArea()
                if horizontal {
                    HStack(spacing: 0) {
                        paginas
                        if detalles, let f = foto {
                            panel(f)
                                .frame(width: min(420, geo.size.width * 0.45))
                                .transition(.move(edge: .trailing))
                        }
                    }
                } else {
                    VStack(spacing: 0) {
                        paginas
                            .frame(height: detalles ? geo.size.height * 0.42 : nil)
                        if detalles, let f = foto {
                            panel(f).transition(.move(edge: .bottom))
                        }
                    }
                }
                if barras && !detalles { barraSuperior.frame(maxHeight: .infinity, alignment: .top) }
            }
            .animation(.snappy, value: detalles)
        }
        .preferredColorScheme(.dark)
        .statusBarHidden(!barras && !detalles)
        .sheet(item: $compartir) { c in ShareSheet(items: c.urls) }
        .confirmationDialog("¿Borrar esta foto?", isPresented: $borrar, titleVisibility: .visible) {
            Button("Borrar", role: .destructive) { borrarActual() }
        } message: { Text("Se eliminará el original de este dispositivo.") }
        .onChange(of: lista.isEmpty) { _, vacia in if vacia { dismiss() } }
    }

    private var paginas: some View {
        TabView(selection: $actual) {
            ForEach(lista) { f in
                GeoFotoZoom(url: store.url(f, proyecto: proyecto), recorte: f.recorte,
                            foto: verOriginal || !sello ? nil : f, version: store.versionSello)
                    .tag(f.id)
                    .ignoresSafeArea(edges: detalles ? [] : .all)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .never))
        .offset(y: arrastre)
        .onTapGesture { withAnimation(.easeInOut(duration: 0.2)) { if detalles { detalles = false } else { barras.toggle() } } }
        .simultaneousGesture(
            DragGesture(minimumDistance: 24)
                .onChanged { v in
                    guard abs(v.translation.height) > abs(v.translation.width) else { return }
                    if !detalles && v.translation.height > 0 { arrastre = v.translation.height * 0.6 }
                }
                .onEnded { v in
                    let vertical = abs(v.translation.height) > abs(v.translation.width) * 1.3
                    withAnimation(.snappy) {
                        arrastre = 0
                        guard vertical else { return }
                        if v.translation.height < -50 { detalles = true }
                        else if v.translation.height > 80 { if detalles { detalles = false } else { dismiss() } }
                    }
                }
        )
        .overlay(alignment: .bottom) {
            if !detalles && barras {
                VStack(spacing: 4) {
                    Image(systemName: "chevron.compact.up").font(.title2)
                    Text("Desliza hacia arriba para ver los detalles").font(.caption2)
                }
                .foregroundStyle(.white.opacity(0.75))
                .padding(.bottom, 14)
                .allowsHitTesting(false)
            }
        }
    }

    private var barraSuperior: some View {
        HStack(spacing: 12) {
            Button { dismiss() } label: {
                Image(systemName: "chevron.left").font(.headline).frame(width: 44, height: 44)
            }
            .accessibilityLabel("Cerrar")
            if let f = foto {
                VStack(alignment: .leading, spacing: 1) {
                    Text(GeoFormato.fechaHora(f.fecha)).font(.subheadline.weight(.semibold))
                    if let d = f.direccion { Text(d).font(.caption).lineLimit(1).opacity(0.8) }
                }
            }
            Spacer()
            if sello {
                Button { verOriginal.toggle() } label: {
                    Image(systemName: verOriginal ? "seal" : "seal.fill").font(.headline).frame(width: 44, height: 44)
                }
                .accessibilityLabel(verOriginal ? "Ver con la referencia" : "Ver original sin sello")
            }
            Button { Task { await compartirActual() } } label: {
                Image(systemName: "square.and.arrow.up").font(.headline).frame(width: 44, height: 44)
            }
            .accessibilityLabel("Compartir")
            Button { withAnimation { detalles = true } } label: {
                Image(systemName: "info.circle").font(.headline).frame(width: 44, height: 44)
            }
            .accessibilityLabel("Detalles")
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 8)
        .background(LinearGradient(colors: [.black.opacity(0.6), .clear], startPoint: .top, endPoint: .bottom).ignoresSafeArea())
    }

    private func panel(_ f: FotoGeo) -> some View {
        GeoDetallesFoto(proyecto: proyecto, foto: f,
                        alCompartir: { Task { await compartirActual() } },
                        alBorrar: { borrar = true },
                        alCerrar: { withAnimation(.snappy) { detalles = false } },
                        preparando: preparando)
            .background(
                UnevenRoundedRectangle(topLeadingRadius: 18, topTrailingRadius: 18)
                    .fill(Color(.systemGroupedBackground))
                    .ignoresSafeArea(edges: .bottom)
            )
    }

    private func compartirActual() async {
        guard let f = foto else { return }
        preparando = true
        let calidad = GeoExportQuality(rawValue: UserDefaults.standard.string(forKey: Pref.geoCalidadExport) ?? "") ?? .hd
        let sello = UserDefaults.standard.object(forKey: Pref.geoSello) as? Bool ?? true
        let par = [(f, store.url(f, proyecto: proyecto))]
        let urls = await Task.detached(priority: .userInitiated) { GeoExportador.jpgs(par, calidad: calidad, sello: sello) }.value
        preparando = false
        if !urls.isEmpty { compartir = URLsCompartidas(urls: urls) }
    }

    private func borrarActual() {
        let l = lista
        guard let i = l.firstIndex(where: { $0.id == actual }) else { return }
        let siguiente = i + 1 < l.count ? l[i + 1].id : (i > 0 ? l[i - 1].id : nil)
        store.borrar([actual], en: proyecto)
        if let siguiente { actual = siguiente } else { dismiss() }
    }
}

/// Foto con zoom: pellizcar (1×–6×), doble toque y arrastrar cuando hay zoom.
struct GeoFotoZoom: View {
    let url: URL
    let recorte: RecorteGeo
    /// Si se da, se muestra la versión sellada (en caché) de esta foto.
    var foto: FotoGeo? = nil
    var version = 0
    private struct Clave: Equatable { let url: URL; let recorte: RecorteGeo; let foto: FotoGeo?; let version: Int }
    @State private var imagen: UIImage?
    @State private var zoom: CGFloat = 1
    @State private var zoomBase: CGFloat = 1
    @State private var desplazamiento: CGSize = .zero
    @State private var desplazamientoBase: CGSize = .zero

    var body: some View {
        GeometryReader { geo in
            ZStack {
                if let imagen {
                    Image(uiImage: imagen)
                        .resizable()
                        .scaledToFit()
                        .scaleEffect(zoom)
                        .offset(desplazamiento)
                } else {
                    ProgressView().tint(.white)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
            .contentShape(Rectangle())
            .gesture(
                MagnifyGesture()
                    .onChanged { v in zoom = min(6, max(1, zoomBase * v.magnification)) }
                    .onEnded { _ in
                        zoomBase = zoom
                        if zoom <= 1.01 { reiniciar() }
                    }
            )
            .highPriorityGesture(
                DragGesture()
                    .onChanged { v in
                        desplazamiento = CGSize(width: desplazamientoBase.width + v.translation.width,
                                                height: desplazamientoBase.height + v.translation.height)
                    }
                    .onEnded { _ in desplazamientoBase = desplazamiento },
                including: zoom > 1.01 ? .all : .subviews
            )
            .onTapGesture(count: 2) {
                withAnimation(.snappy) {
                    if zoom > 1.01 { reiniciar() } else { zoom = 2.5; zoomBase = 2.5 }
                }
            }
        }
        .clipped()
        .task(id: Clave(url: url, recorte: recorte, foto: foto, version: version)) {
            let u = url, r = recorte
            let lado = max(UIScreen.main.bounds.width, UIScreen.main.bounds.height) * UIScreen.main.scale * 1.5
            var sellada: URL?
            if let foto {
                let d = await GeoSellado.shared.url(foto, original: u)
                if d != u { sellada = d }
            }
            let s = sellada
            let cg = await Task.detached(priority: .userInitiated) { () -> CGImage? in
                if let s, let img = GeoImagen.cargar(s, maximo: lado) { return img }
                return GeoImagen.recortada(u, recorte: r, ladoLargo: lado)
            }.value
            imagen = cg.map { UIImage(cgImage: $0) }
        }
    }

    private func reiniciar() {
        zoom = 1; zoomBase = 1
        desplazamiento = .zero; desplazamientoBase = .zero
    }
}

/// Panel de detalles de una foto (se guarda al instante, sin tocar el original).
struct GeoDetallesFoto: View {
    let proyecto: UUID
    let foto: FotoGeo
    var alCompartir: () -> Void
    var alBorrar: () -> Void
    var alCerrar: () -> Void
    var preparando = false

    @ObservedObject private var store = GeoStore.shared
    @State private var descripcion = ""
    @State private var copiado: String?
    @State private var buscando = false

    private var proyectoGeo: ProyectoGeo? { store.indice(proyecto)?.proyecto }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Capsule().fill(Color.secondary.opacity(0.5)).frame(width: 40, height: 5)
                }
                .frame(maxWidth: .infinity)
                .padding(.top, 8)
                .contentShape(Rectangle())
                .onTapGesture(perform: alCerrar)
                .accessibilityLabel("Ocultar detalles")
                .accessibilityAddTraits(.isButton)

                fechaYEtiqueta
                ubicacion
                tarjeta("Descripción", icono: "text.alignleft") {
                    TextField("Añade una descripción (sale en el sello y el panel)", text: $descripcion, axis: .vertical)
                        .lineLimit(1...5)
                        .onSubmit(guardarDescripcion)
                }
                tarjeta("Recorte al exportar", icono: "crop") {
                    Picker("Proporción", selection: Binding(get: { foto.recorte.aspecto }, set: cambiarRecorte)) {
                        ForEach(GeoAspect.allCases) { Text($0.rawValue).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    Text("\(foto.orientacion == .horizontal ? "Horizontal" : "Vertical") · \(foto.ancho) × \(foto.alto) px · el original no se modifica")
                        .font(.caption).foregroundStyle(.secondary)
                }
                HStack(spacing: 12) {
                    Button(action: alCompartir) {
                        Label(preparando ? "Preparando…" : "Compartir", systemImage: "square.and.arrow.up").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(preparando)
                    Button(role: .destructive, action: alBorrar) {
                        Label("Borrar", systemImage: "trash").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                }
                .controlSize(.large)
                .padding(.bottom, 20)
            }
            .padding(.horizontal, 16)
        }
        .scrollDismissesKeyboard(.interactively)
        .onAppear { descripcion = foto.descripcion }
        .onChange(of: foto.id) { _, _ in descripcion = foto.descripcion }
        .onChange(of: descripcion) { _, _ in guardarDescripcion() }
        .overlay(alignment: .top) {
            if let copiado {
                Text(copiado)
                    .font(.footnote.weight(.semibold))
                    .padding(.horizontal, 14).padding(.vertical, 8)
                    .background(.regularMaterial, in: Capsule())
                    .padding(.top, 6)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
    }

    private var fechaYEtiqueta: some View {
        tarjeta("Fecha y hora", icono: "calendar") {
            DatePicker("Fecha", selection: Binding(get: { foto.fecha }, set: cambiarFecha), displayedComponents: [.date, .hourAndMinute])
                .labelsHidden()
            if let ed = foto.fechaEditada, ed != foto.fechaCaptura {
                HStack {
                    Text("Original: \(GeoFormato.fechaHora(foto.fechaCaptura))").font(.caption).foregroundStyle(.secondary)
                    Spacer()
                    Button("Restaurar") {
                        var f = foto; f.fechaEditada = nil; store.actualizar(f, en: proyecto)
                    }
                    .font(.caption.weight(.semibold))
                }
            }
            Divider()
            HStack {
                Label("Etiqueta", systemImage: "tag").font(.subheadline)
                Spacer()
                Menu {
                    Button("Sin etiqueta") { cambiarEtiqueta(nil) }
                    ForEach(proyectoGeo?.etiquetas ?? [], id: \.self) { e in
                        Button { cambiarEtiqueta(e) } label: {
                            if foto.etiqueta == e { Label(e, systemImage: "checkmark") } else { Text(e) }
                        }
                    }
                } label: {
                    Text(foto.etiqueta ?? "Ninguna")
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 12).padding(.vertical, 6)
                        .background(Capsule().fill(Color(.tertiarySystemFill)))
                }
            }
        }
    }

    @ViewBuilder
    private var ubicacion: some View {
        if foto.tieneGPS, let lat = foto.lat, let lon = foto.lon {
            let coord = CLLocationCoordinate2D(latitude: lat, longitude: lon)
            tarjeta("Ubicación", icono: "location") {
                Map(initialPosition: .region(MKCoordinateRegion(center: coord, latitudinalMeters: 350, longitudinalMeters: 350)),
                    interactionModes: []) {
                    Marker("", systemImage: "camera.fill", coordinate: coord).tint(Color.accentColor)
                }
                .id(foto.id)
                .frame(height: 150)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .onTapGesture { abrirEnMapas(coord) }
                .accessibilityLabel("Mapa. Toca para abrir en Mapas")
                if let d = foto.direccion, !d.isEmpty {
                    Text(d).font(.body)
                } else {
                    Button {
                        Task { await buscarDireccion(lat: lat, lon: lon) }
                    } label: {
                        Label(buscando ? "Buscando dirección…" : "Buscar dirección", systemImage: "mappin.and.ellipse")
                    }
                    .font(.subheadline)
                    .disabled(buscando)
                }
                filaCopiar(GeoFormato.decimal(lat, lon), titulo: "Decimal")
                filaCopiar(GeoFormato.gms(lat, lon), titulo: "GMS")
                HStack(spacing: 16) {
                    if let a = foto.altitud { dato("Altitud", String(format: "%.0f m", a)) }
                    if let p = foto.precision { dato("Precisión", "±\(Int(p.rounded())) m") }
                    if let r = foto.rumbo { dato("Rumbo", String(format: "%.0f° %@", r, GeoVisorTexto.puntoCardinal(r))) }
                }
            }
        } else {
            tarjeta("Ubicación", icono: "location.slash") {
                Text("Esta foto no tiene coordenadas GPS. Se tomó sin permiso de ubicación o la imagen importada no las incluía.")
                    .font(.subheadline).foregroundStyle(.secondary)
            }
        }
    }

    private func dato(_ t: String, _ v: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(t).font(.caption).foregroundStyle(.secondary)
            Text(v).font(.subheadline.monospacedDigit())
        }
    }

    private func filaCopiar(_ texto: String, titulo: String) -> some View {
        Button {
            UIPasteboard.general.string = texto
            UINotificationFeedbackGenerator().notificationOccurred(.success)
            withAnimation { copiado = "Copiado: \(titulo)" }
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.4) { withAnimation { copiado = nil } }
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 1) {
                    Text(titulo).font(.caption).foregroundStyle(.secondary)
                    Text(texto).font(.subheadline.monospacedDigit()).foregroundStyle(.primary).textSelection(.enabled)
                }
                Spacer()
                Image(systemName: "doc.on.doc").foregroundStyle(.tint)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Copiar coordenadas \(titulo): \(texto)")
    }

    private func tarjeta<C: View>(_ titulo: String, icono: String, @ViewBuilder _ contenido: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Label(titulo, systemImage: icono).font(.footnote.weight(.semibold)).foregroundStyle(.secondary)
            contenido()
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color(.secondarySystemGroupedBackground)))
    }

    // MARK: Cambios

    private func cambiarFecha(_ d: Date) {
        var f = foto
        f.fechaEditada = abs(d.timeIntervalSince(f.fechaCaptura)) < 60 ? nil : d
        store.actualizar(f, en: proyecto)
    }

    private func cambiarEtiqueta(_ e: String?) {
        store.etiquetar([foto.id], con: e, en: proyecto)
    }

    private func cambiarRecorte(_ a: GeoAspect) {
        var f = foto
        f.recorte = RecorteGeo.centrado(tamano: f.tamano, aspecto: a)
        store.actualizar(f, en: proyecto)
    }

    private func guardarDescripcion() {
        guard descripcion != foto.descripcion else { return }
        var f = foto
        f.descripcion = descripcion
        store.actualizar(f, en: proyecto)
    }

    private func buscarDireccion(lat: Double, lon: Double) async {
        buscando = true
        defer { buscando = false }
        if let d = await GeoUbicacion.shared.direccion(lat: lat, lon: lon) {
            var f = foto
            f.direccion = d
            store.actualizar(f, en: proyecto)
        }
    }

    private func abrirEnMapas(_ c: CLLocationCoordinate2D) {
        let item = MKMapItem(placemark: MKPlacemark(coordinate: c))
        item.name = proyectoGeo?.nombre ?? "Foto GPS"
        item.openInMaps()
    }
}

enum GeoVisorTexto {
    static func puntoCardinal(_ grados: Double) -> String {
        let p = ["N", "NE", "E", "SE", "S", "SO", "O", "NO"]
        let i = Int(((grados.truncatingRemainder(dividingBy: 360) + 360).truncatingRemainder(dividingBy: 360) / 45).rounded()) % 8
        return p[i]
    }
}
