import SwiftUI
import CoreImage

enum HerramientaEditor: String, CaseIterable, Identifiable, Hashable {
    case filtros, recortar, ajustes
    var id: String { rawValue }
    var nombre: String {
        switch self {
        case .filtros: "Filtros"
        case .recortar: "Recortar"
        case .ajustes: "Ajustes"
        }
    }
    var icono: String {
        switch self {
        case .filtros: "camera.filters"
        case .recortar: "crop"
        case .ajustes: "slider.horizontal.3"
        }
    }
}

/// Editor de página no destructivo: filtros con vistas previas reales, recorte con 4 asas, brillo/contraste,
/// rotación, deshacer/rehacer y «Aplicar a todas las páginas».
struct PageEditorView: View {
    let docId: UUID
    let paginaId: UUID
    @ObservedObject private var store = DocumentStore.shared
    @Environment(\.dismiss) private var dismiss
    @Environment(\.horizontalSizeClass) private var hSize
    @Environment(\.verticalSizeClass) private var vSize
    @State private var borrador: Pagina
    @State private var inicial: Pagina
    @State private var historial: [Pagina] = []
    @State private var rehechos: [Pagina] = []
    @State private var herramienta: HerramientaEditor
    @State private var base: CIImage?
    @State private var basePeq: CIImage?
    @State private var paraRecorte: UIImage?
    @State private var vista: UIImage?
    @State private var previas: [ScanFilter: UIImage] = [:]
    @State private var renderizando = false
    @State private var confirmarTodas = false
    @State private var confirmarSalir = false
    @State private var detectando = false
    @State private var aviso: String?
    @State private var toque = 0

    init(docId: UUID, paginaId: UUID, herramienta: HerramientaEditor = .filtros) {
        self.docId = docId
        self.paginaId = paginaId
        let p = DocumentStore.shared.documento(docId)?.paginas.first { $0.id == paginaId } ?? Pagina(archivo: "")
        _borrador = State(initialValue: p)
        _inicial = State(initialValue: p)
        _herramienta = State(initialValue: herramienta)
    }

    private var horizontal: Bool { hSize == .regular || vSize == .compact }
    private var cambiado: Bool { borrador != inicial }
    private var claveBase: String { "\(borrador.rotacion)|\(String(describing: borrador.recorte))|\(basePeq != nil)" }

    var body: some View {
        Group {
            if horizontal {
                HStack(spacing: 0) {
                    lienzo
                    Divider()
                    panel(vertical: true)
                        .frame(width: hSize == .regular ? 360 : 300)
                        .background(Color(.secondarySystemGroupedBackground))
                }
            } else {
                VStack(spacing: 0) {
                    lienzo
                    panel(vertical: false)
                        .background(Color(.secondarySystemGroupedBackground))
                }
            }
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("Editar página")
        .navigationBarTitleDisplayMode(.inline)
        .navigationBarBackButtonHidden(true)
        .toolbar { barra }
        .confirmationDialog("¿Descartar los cambios?", isPresented: $confirmarSalir, titleVisibility: .visible) {
            Button("Descartar cambios", role: .destructive) { dismiss() }
        }
        .confirmationDialog("Aplicar a todas las páginas", isPresented: $confirmarTodas, titleVisibility: .visible) {
            Button("Aplicar «\(borrador.filtro.nombre)» y ajustes a todas") {
                store.actualizarPagina(borrador, en: docId)
                store.aplicarATodas(borrador, en: docId)
                inicial = borrador
                aviso = "Aplicado a todas las páginas"
                toque += 1
            }
        } message: { Text("El recorte y la rotación de cada página no cambian.") }
        .avisoFlotante($aviso)
        .sensoryFeedback(.selection, trigger: toque)
        .task { await cargarBase() }
        .task(id: ScanRender.clave(borrador) + "\(base != nil)|\(basePeq != nil)") { await renderVista() }
        .task(id: claveBase) { await renderPrevias() }
        .task(id: "\(borrador.rotacion)|\(base != nil)") {
            guard let base else { return }
            let rot = borrador.rotacion
            paraRecorte = await Task.detached { ScanFilterEngine.uiImage(ScanFilterEngine.rotar(base, rot)) }.value
        }
    }

    // MARK: Lienzo

    @ViewBuilder private var lienzo: some View {
        ZStack {
            if herramienta == .recortar, let img = paraRecorte {
                RecorteView(imagen: img, rotacion: borrador.rotacion,
                            cuad: Binding(get: { borrador.recorte ?? .completo }, set: { borrador.recorte = $0.esCompleto ? nil : $0 }),
                            alEmpezar: { guardarHistorial() })
            } else if let vista {
                Image(uiImage: vista)
                    .resizable()
                    .scaledToFit()
                    .background(Color.white)
                    .shadow(color: .black.opacity(0.18), radius: 10, y: 4)
                    .padding(20)
                    .accessibilityLabel("Vista previa con el filtro \(borrador.filtro.nombre)")
            } else {
                ProgressView()
            }
            if renderizando && herramienta != .recortar && vista != nil {
                ProgressView().padding(10).background(.regularMaterial, in: Circle())
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing).padding(28)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .clipped()
    }

    // MARK: Panel

    private func panel(vertical: Bool) -> some View {
        VStack(spacing: 12) {
            Picker("Herramienta", selection: $herramienta) {
                ForEach(HerramientaEditor.allCases) { h in Label(h.nombre, systemImage: h.icono).tag(h) }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)
            .padding(.top, 12)

            Group {
                switch herramienta {
                case .filtros: filtros(vertical: vertical)
                case .recortar: recorte
                case .ajustes: ajustes
                }
            }
            .frame(maxHeight: vertical ? .infinity : nil, alignment: .top)
        }
        .padding(.bottom, 10)
    }

    @ViewBuilder private func filtros(vertical: Bool) -> some View {
        if vertical {
            ScrollView {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 84), spacing: 10)], spacing: 12) {
                    ForEach(ScanFilter.allCases) { f in celdaFiltro(f) }
                }
                .padding(.horizontal)
                pieFiltros.padding(.horizontal).padding(.top, 8)
            }
        } else {
            VStack(spacing: 10) {
                ScrollViewReader { proxy in
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 10) {
                            ForEach(ScanFilter.allCases) { f in celdaFiltro(f).id(f) }
                        }
                        .padding(.horizontal)
                    }
                    .onAppear { proxy.scrollTo(borrador.filtro, anchor: .center) }
                }
                pieFiltros.padding(.horizontal)
            }
        }
    }

    private var pieFiltros: some View {
        HStack(alignment: .firstTextBaseline) {
            Text(borrador.filtro.descripcion)
                .font(.footnote)
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, alignment: .leading)
            if (store.documento(docId)?.paginas.count ?? 0) > 1 {
                Button { confirmarTodas = true } label: {
                    Label("Aplicar a todas", systemImage: "square.stack.3d.down.right")
                        .font(.footnote.weight(.semibold))
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
            }
        }
    }

    private func celdaFiltro(_ f: ScanFilter) -> some View {
        let sel = borrador.filtro == f
        return Button {
            guard !sel else { return }
            cambiar { $0.filtro = f }
        } label: {
            VStack(spacing: 6) {
                ZStack {
                    Color(.tertiarySystemFill)
                    if let img = previas[f] {
                        Image(uiImage: img).resizable().scaledToFill()
                    } else {
                        ProgressView().controlSize(.small)
                    }
                }
                .frame(width: 70, height: 92)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay {
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(sel ? AnyShapeStyle(.tint) : AnyShapeStyle(Color.primary.opacity(0.1)), lineWidth: sel ? 3 : 1)
                }
                Text(f.nombre)
                    .font(.caption2.weight(sel ? .bold : .regular))
                    .foregroundStyle(sel ? AnyShapeStyle(.tint) : AnyShapeStyle(.primary))
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                    .frame(width: 80)
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(f.nombre)
        .accessibilityHint(f.descripcion)
        .accessibilityAddTraits(sel ? .isSelected : [])
    }

    private var recorte: some View {
        VStack(spacing: 12) {
            Text("Arrastra las esquinas hasta los bordes del documento. La perspectiva se corrige al guardar.")
                .font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center)
                .padding(.horizontal)
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 10) { botonesRecorte(ancho: false) }
                VStack(spacing: 10) { botonesRecorte(ancho: true) }.padding(.horizontal)
            }
            .controlSize(.regular)
        }
        .padding(.bottom, 6)
    }

    @ViewBuilder private func botonesRecorte(ancho: Bool) -> some View {
        Button {
            Task { await detectar() }
        } label: {
            Label(detectando ? "Detectando…" : "Detectar bordes", systemImage: "viewfinder")
                .lineLimit(1)
                .frame(maxWidth: ancho ? .infinity : nil)
        }
        .buttonStyle(.borderedProminent)
        .disabled(detectando || base == nil)
        Button { cambiar { $0.recorte = nil } } label: {
            Label("Sin recorte", systemImage: "arrow.up.left.and.arrow.down.right")
                .lineLimit(1)
                .frame(maxWidth: ancho ? .infinity : nil)
        }
        .buttonStyle(.bordered)
        Button { cambiar { $0.rotacion = ($0.rotacion + 90) % 360 } } label: {
            Label("Rotar", systemImage: "rotate.right")
                .lineLimit(1)
                .frame(maxWidth: ancho ? .infinity : nil)
        }
        .buttonStyle(.bordered)
    }

    private var ajustes: some View {
        VStack(spacing: 14) {
            deslizador("Brillo", icono: "sun.max", valor: Binding(get: { borrador.brillo }, set: { borrador.brillo = $0 }), rango: -1...1)
            deslizador("Contraste", icono: "circle.lefthalf.filled", valor: Binding(get: { borrador.contraste }, set: { borrador.contraste = $0 }), rango: 0.5...1.8)
            HStack {
                Button { cambiar { $0.rotacion = ($0.rotacion + 270) % 360 } } label: { Label("Izquierda", systemImage: "rotate.left") }
                Button { cambiar { $0.rotacion = ($0.rotacion + 90) % 360 } } label: { Label("Derecha", systemImage: "rotate.right") }
                Spacer()
                Button("Restablecer") { cambiar { $0.brillo = 0; $0.contraste = 1 } }
                    .disabled(!borrador.tieneAjustes)
            }
            .buttonStyle(.bordered)
        }
        .padding(.horizontal)
    }

    private func deslizador(_ t: String, icono: String, valor: Binding<Double>, rango: ClosedRange<Double>) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Label(t, systemImage: icono).font(.subheadline)
                Spacer()
                Text(valor.wrappedValue, format: .number.precision(.fractionLength(2))).font(.caption.monospacedDigit()).foregroundStyle(.secondary)
            }
            Slider(value: valor, in: rango) { Text(t) } onEditingChanged: { if $0 { guardarHistorial() } }
        }
    }

    @ToolbarContentBuilder private var barra: some ToolbarContent {
        ToolbarItem(placement: .cancellationAction) {
            Button("Cancelar") { if cambiado { confirmarSalir = true } else { dismiss() } }
        }
        ToolbarItemGroup(placement: .primaryAction) {
            Button { deshacer() } label: { Label("Deshacer", systemImage: "arrow.uturn.backward") }
                .disabled(historial.isEmpty)
            Button { rehacer() } label: { Label("Rehacer", systemImage: "arrow.uturn.forward") }
                .disabled(rehechos.isEmpty)
            Button { guardar() } label: { Text("Guardar").bold() }
        }
    }

    // MARK: Lógica

    private func guardarHistorial() {
        historial.append(borrador)
        if historial.count > 50 { historial.removeFirst() }
        rehechos = []
    }

    private func cambiar(_ f: (inout Pagina) -> Void) {
        guardarHistorial()
        withAnimation(.snappy) { f(&borrador) }
        toque += 1
    }

    private func deshacer() {
        guard let p = historial.popLast() else { return }
        rehechos.append(borrador)
        borrador = p
    }

    private func rehacer() {
        guard let p = rehechos.popLast() else { return }
        historial.append(borrador)
        borrador = p
    }

    private func guardar() {
        var p = borrador
        let geometria = p.recorte != inicial.recorte || p.rotacion != inicial.rotacion
        if geometria { p.lineasOCR = [] }
        if cambiado { store.actualizarPagina(p, en: docId) }
        if geometria && store.ocrAutomatico { store.reconocer(docId, paginas: [p.id]) }
        dismiss()
    }

    private func cargarBase() async {
        let url = store.urlOriginal(docId, borrador)
        // Primero una versión pequeña (≈640 px) para las vistas previas de filtros, que así salen al instante.
        basePeq = await Task.detached(priority: .userInitiated) { () -> CIImage? in
            guard let ci = ScanFilterEngine.cargar(url),
                  let cg = ScanFilterEngine.uiImage(ScanFilterEngine.escalar(ci, maxLado: 640))?.cgImage else { return nil }
            return CIImage(cgImage: cg)
        }.value
        base = await Task.detached(priority: .userInitiated) { () -> CIImage? in
            // Se materializa reducido para que cada cambio no vuelva a decodificar el original.
            guard let ci = ScanFilterEngine.cargar(url),
                  let cg = ScanFilterEngine.uiImage(ScanFilterEngine.escalar(ci, maxLado: 1800))?.cgImage else { return nil }
            return CIImage(cgImage: cg)
        }.value
    }

    private func renderVista() async {
        guard let base else {
            // Mientras llega la base grande, una vista rápida desde la pequeña.
            guard let peq = basePeq, vista == nil else { return }
            let p = borrador
            let dir = store.carpeta(docId)
            let img = await Task.detached(priority: .userInitiated) {
                ScanRender.renderizar(base: peq, pagina: p, carpeta: dir, maxLado: 640)
            }.value
            if !Task.isCancelled, vista == nil { vista = img }
            return
        }
        renderizando = true
        try? await Task.sleep(for: .milliseconds(40))
        guard !Task.isCancelled else { return }
        let p = borrador
        let dir = store.carpeta(docId)
        // Vista rápida a baja resolución y después la definitiva.
        let primera = vista == nil
        for lado: CGFloat in (primera ? [640, 1600] : [1600]) {
            if lado > 640 {
                // La versión definitiva espera a las vistas previas de filtros (Core Image comparte la CPU/GPU).
                var esperas = 0
                while previas.count < ScanFilter.allCases.count && esperas < 60 && !Task.isCancelled {
                    try? await Task.sleep(for: .milliseconds(50))
                    esperas += 1
                }
            }
            let img = await Task.detached(priority: .userInitiated) {
                ScanRender.renderizar(base: base, pagina: p, carpeta: dir, maxLado: lado)
            }.value
            guard !Task.isCancelled else { return }
            vista = img
        }
        renderizando = false
    }

    private func renderPrevias() async {
        guard let base = basePeq else { return }
        let p = borrador
        // Base pequeña materializada una vez: cada filtro trabaja sobre ~220 px, no sobre el original.
        let peq = await Task.detached(priority: .userInitiated) { () -> CIImage? in
            let geo = ScanFilterEngine.rotar(ScanFilterEngine.recortar(base, p.recorte), p.rotacion)
            guard let cg = ScanFilterEngine.uiImage(ScanFilterEngine.escalar(geo, maxLado: 220))?.cgImage else { return nil }
            return CIImage(cgImage: cg)
        }.value
        guard let peq, !Task.isCancelled else { return }
        // Se muestran según van saliendo; primero el filtro elegido y los visibles.
        let orden = [p.filtro] + ScanFilter.allCases.filter { $0 != p.filtro }
        var nuevas: [ScanFilter: UIImage] = [:]
        for f in orden {
            let img = await Task.detached(priority: .userInitiated) { ScanFilterEngine.uiImage(ScanFilterEngine.aplicar(f, a: peq)) }.value
            guard !Task.isCancelled else { return }
            nuevas[f] = img
            previas[f] = img
        }
        previas = nuevas
    }

    private func detectar() async {
        guard let base else { return }
        detectando = true
        let q = await Task.detached(priority: .userInitiated) { () -> Cuadrilatero? in
            guard let img = ScanFilterEngine.uiImage(base), let cg = img.cgImage else { return nil }
            return ScanVision.detectarDocumento(en: cg)
        }.value
        detectando = false
        if let q { cambiar { $0.recorte = q } } else { aviso = "No se encontraron bordes claros" }
    }
}

// MARK: - Recorte con 4 asas

struct RecorteView: View {
    let imagen: UIImage            // original ya rotado para mostrar
    let rotacion: Int
    @Binding var cuad: Cuadrilatero
    var alEmpezar: () -> Void = {}
    @State private var arrastrando: Int?

    static let nombres = ["superior izquierda", "superior derecha", "inferior derecha", "inferior izquierda"]

    var body: some View {
        GeometryReader { geo in
            let r = Self.encajar(imagen.size, en: CGRect(origin: .zero, size: geo.size).insetBy(dx: 30, dy: 30))
            let pts = cuad.puntos.map { p -> CGPoint in
                let d = Self.aPantalla(p, rotacion: rotacion)
                return CGPoint(x: r.minX + CGFloat(d.x) * r.width, y: r.minY + CGFloat(d.y) * r.height)
            }
            ZStack {
                Image(uiImage: imagen)
                    .resizable()
                    .frame(width: r.width, height: r.height)
                    .position(x: r.midX, y: r.midY)
                Path { p in
                    p.addRect(r)
                    p.addLines(pts)
                    p.closeSubpath()
                }
                .fill(Color.black.opacity(0.45), style: FillStyle(eoFill: true))
                .allowsHitTesting(false)
                Path { p in
                    p.addLines(pts)
                    p.closeSubpath()
                }
                .stroke(.tint, lineWidth: 2)
                .allowsHitTesting(false)
                ForEach(0..<4, id: \.self) { i in
                    Circle()
                        .fill(.white)
                        .frame(width: 26, height: 26)
                        .overlay(Circle().strokeBorder(.tint, lineWidth: 3))
                        .shadow(color: .black.opacity(0.3), radius: 3)
                        .scaleEffect(arrastrando == i ? 1.3 : 1)
                        .frame(width: 48, height: 48)
                        .contentShape(Circle())
                        .position(pts[i])
                        .gesture(
                            DragGesture(minimumDistance: 0, coordinateSpace: .named("recorte"))
                                .onChanged { v in
                                    if arrastrando == nil { alEmpezar(); arrastrando = i }
                                    let u = min(max((v.location.x - r.minX) / max(r.width, 1), 0), 1)
                                    let w = min(max((v.location.y - r.minY) / max(r.height, 1), 0), 1)
                                    var ps = cuad.puntos
                                    ps[i] = Self.aOriginal(PuntoN(x: Double(u), y: Double(w)), rotacion: rotacion)
                                    cuad.puntos = ps
                                }
                                .onEnded { _ in withAnimation(.snappy) { arrastrando = nil } }
                        )
                        .accessibilityElement()
                        .accessibilityLabel("Esquina \(Self.nombres[i])")
                        .accessibilityAdjustableAction { dir in
                            var ps = cuad.puntos
                            let delta = dir == .increment ? 0.02 : -0.02
                            ps[i].x = min(max(ps[i].x + delta, 0), 1)
                            cuad.puntos = ps
                        }
                }
            }
            .coordinateSpace(.named("recorte"))
        }
        .sensoryFeedback(.selection, trigger: arrastrando)
    }

    static func encajar(_ tam: CGSize, en r: CGRect) -> CGRect {
        guard tam.width > 0, tam.height > 0 else { return r }
        let s = min(r.width / tam.width, r.height / tam.height)
        let w = tam.width * s, h = tam.height * s
        return CGRect(x: r.midX - w / 2, y: r.midY - h / 2, width: w, height: h)
    }

    /// Del original (sin rotar) a la imagen mostrada (rotada `rotacion` grados en sentido horario).
    static func aPantalla(_ p: PuntoN, rotacion: Int) -> PuntoN {
        switch ((rotacion % 360) + 360) % 360 {
        case 90: PuntoN(x: 1 - p.y, y: p.x)
        case 180: PuntoN(x: 1 - p.x, y: 1 - p.y)
        case 270: PuntoN(x: p.y, y: 1 - p.x)
        default: p
        }
    }

    static func aOriginal(_ p: PuntoN, rotacion: Int) -> PuntoN {
        switch ((rotacion % 360) + 360) % 360 {
        case 90: PuntoN(x: p.y, y: 1 - p.x)
        case 180: PuntoN(x: 1 - p.x, y: 1 - p.y)
        case 270: PuntoN(x: 1 - p.y, y: p.x)
        default: p
        }
    }
}
