import SwiftUI
import PencilKit

/// Lienzo de PencilKit. El `PKCanvasView` lo crea y conserva la vista que lo usa.
struct LienzoPK: UIViewRepresentable {
    let canvas: PKCanvasView

    func makeUIView(context: Context) -> PKCanvasView {
        canvas.drawingPolicy = .anyInput
        canvas.backgroundColor = .clear
        canvas.isOpaque = false
        canvas.isScrollEnabled = false
        canvas.overrideUserInterfaceStyle = .light   // los colores de la tinta son los reales también en modo oscuro
        return canvas
    }

    func updateUIView(_ uiView: PKCanvasView, context: Context) {}
}

enum FirmasGuardadas {
    @MainActor static func lista() -> [URL] {
        let dir = DocumentStore.shared.carpetaFirmas
        let urls = (try? FileStore.fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.contentModificationDateKey])) ?? []
        return urls.filter { $0.pathExtension == "png" }.sorted {
            let a = (try? $0.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast
            let b = (try? $1.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? .distantPast
            return a > b
        }
    }

    /// Renderiza el dibujo con fondo transparente y colores del modo claro.
    static func imagen(de dibujo: PKDrawing, rect: CGRect, escala: CGFloat) -> UIImage {
        var img = UIImage()
        UITraitCollection(userInterfaceStyle: .light).performAsCurrent {
            img = dibujo.image(from: rect, scale: escala)
        }
        return img
    }

    @MainActor static func guardar(_ dibujo: PKDrawing) -> URL? {
        guard !dibujo.bounds.isEmpty else { return nil }
        let img = imagen(de: dibujo, rect: dibujo.bounds.insetBy(dx: -8, dy: -8), escala: 3)
        let url = DocumentStore.shared.carpetaFirmas.appending(path: "\(UUID().uuidString).png")
        guard let data = img.pngData(), (try? data.write(to: url, options: .atomic)) != nil else { return nil }
        return url
    }

    /// Firma sintética para el modo demo.
    @MainActor static func sembrarDemo() -> URL? {
        let tam = CGSize(width: 600, height: 220)
        let img = UIGraphicsImageRenderer(size: tam).image { ctx in
            let p = UIBezierPath()
            p.move(to: CGPoint(x: 30, y: 150))
            p.addCurve(to: CGPoint(x: 200, y: 70), controlPoint1: CGPoint(x: 80, y: 20), controlPoint2: CGPoint(x: 140, y: 200))
            p.addCurve(to: CGPoint(x: 380, y: 120), controlPoint1: CGPoint(x: 260, y: -20), controlPoint2: CGPoint(x: 300, y: 220))
            p.addCurve(to: CGPoint(x: 570, y: 90), controlPoint1: CGPoint(x: 440, y: 40), controlPoint2: CGPoint(x: 500, y: 160))
            UIColor(red: 0.05, green: 0.1, blue: 0.45, alpha: 1).setStroke()
            p.lineWidth = 7
            p.lineCapStyle = .round
            p.stroke()
            _ = ctx
        }
        let url = DocumentStore.shared.carpetaFirmas.appending(path: "demo.png")
        try? img.pngData()?.write(to: url)
        return url
    }
}

/// Firmar: elegir una firma guardada (o dibujar una nueva) y colocarla/escalarla sobre la página.
struct FirmaFlujoView: View {
    let docId: UUID
    let pagina: Pagina
    @ObservedObject private var store = DocumentStore.shared
    @Environment(\.dismiss) private var dismiss
    @State private var firmas: [URL] = []
    @State private var elegida: URL?
    @State private var dibujar = false
    @State private var fondo: UIImage?
    @State private var centro = CGPoint(x: 0.7, y: 0.82)
    @State private var ancho: Double = 0.32
    @State private var anchoInicial: Double?
    @State private var origenArrastre: CGPoint?

    var body: some View {
        NavigationStack {
            Group {
                if let elegida, let firma = UIImage(contentsOfFile: elegida.path) {
                    colocar(firma)
                } else {
                    elegir
                }
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle(elegida == nil ? "Firmar" : "Coloca la firma")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } }
                if elegida != nil {
                    ToolbarItem(placement: .confirmationAction) { Button("Colocar") { colocarFirma() }.bold() }
                }
            }
        }
        .sheet(isPresented: $dibujar) {
            PadFirmaView { url in
                firmas = FirmasGuardadas.lista()
                elegida = url
            }
        }
        .task {
            firmas = FirmasGuardadas.lista()
            fondo = await ScanRender.imagenAsync(pagina: pagina, carpeta: store.carpeta(docId), maxLado: 1600)
        }
    }

    private var elegir: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Button { dibujar = true } label: {
                    Label("Dibujar una firma nueva", systemImage: "signature")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                if !firmas.isEmpty {
                    Text("Firmas guardadas").font(.footnote.weight(.medium)).foregroundStyle(.secondary)
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 160), spacing: 12)], spacing: 12) {
                        ForEach(firmas, id: \.self) { u in
                            Button { elegida = u } label: {
                                Group {
                                    if let i = UIImage(contentsOfFile: u.path) { Image(uiImage: i).resizable().scaledToFit() }
                                }
                                .padding(12)
                                .frame(height: 90)
                                .frame(maxWidth: .infinity)
                                .background(Color.white, in: RoundedRectangle(cornerRadius: 12))
                                .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(Color.primary.opacity(0.1)))
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("Firma guardada")
                            .contextMenu {
                                Button(role: .destructive) {
                                    try? FileStore.fm.removeItem(at: u)
                                    firmas = FirmasGuardadas.lista()
                                } label: { Label("Borrar firma", systemImage: "trash") }
                            }
                        }
                    }
                }
                Text("Tus firmas se guardan solo en este dispositivo para reutilizarlas.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            .padding()
            .frame(maxWidth: 640)
            .frame(maxWidth: .infinity)
        }
    }

    private func colocar(_ firma: UIImage) -> some View {
        VStack(spacing: 0) {
            GeometryReader { geo in
                if let fondo {
                    let r = RecorteView.encajar(fondo.size, en: CGRect(origin: .zero, size: geo.size).insetBy(dx: 20, dy: 20))
                    let w = CGFloat(ancho) * r.width
                    let h = w * firma.size.height / max(firma.size.width, 1)
                    ZStack {
                        Image(uiImage: fondo).resizable()
                            .frame(width: r.width, height: r.height)
                            .shadow(color: .black.opacity(0.15), radius: 8, y: 3)
                            .position(x: r.midX, y: r.midY)
                        Image(uiImage: firma).resizable()
                            .frame(width: w, height: h)
                            .overlay(RoundedRectangle(cornerRadius: 4).strokeBorder(.tint, style: StrokeStyle(lineWidth: 1.5, dash: [5, 4])))
                            .position(x: r.minX + centro.x * r.width, y: r.minY + centro.y * r.height)
                            .gesture(
                                DragGesture()
                                    .onChanged { v in
                                        if origenArrastre == nil { origenArrastre = centro }
                                        guard let o = origenArrastre else { return }
                                        centro = CGPoint(x: min(max(o.x + v.translation.width / r.width, 0), 1),
                                                         y: min(max(o.y + v.translation.height / r.height, 0), 1))
                                    }
                                    .onEnded { _ in origenArrastre = nil }
                                    .simultaneously(with: MagnifyGesture()
                                        .onChanged { v in
                                            if anchoInicial == nil { anchoInicial = ancho }
                                            ancho = min(max((anchoInicial ?? ancho) * Double(v.magnification), 0.08), 0.95)
                                        }
                                        .onEnded { _ in anchoInicial = nil })
                            )
                            .accessibilityLabel("Firma. Arrástrala para moverla")
                    }
                } else {
                    ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            HStack {
                Image(systemName: "textformat.size.smaller")
                Slider(value: $ancho, in: 0.08...0.95) { Text("Tamaño de la firma") }
                Image(systemName: "textformat.size.larger")
            }
            .padding()
            .background(.bar)
        }
    }

    private func colocarFirma() {
        guard let elegida else { return }
        let dir = store.carpeta(docId)
        let nombre = "firma-\(UUID().uuidString).png"
        guard (try? FileStore.fm.copyItem(at: elegida, to: dir.appending(path: nombre))) != nil else { return }
        var p = store.documento(docId)?.paginas.first { $0.id == pagina.id } ?? pagina
        p.firmas.append(FirmaColocada(archivo: nombre, centroX: Double(centro.x), centroY: Double(centro.y), ancho: ancho))
        store.actualizarPagina(p, en: docId)
        dismiss()
    }
}

/// Pad para dibujar la firma con el dedo o el Apple Pencil.
struct PadFirmaView: View {
    var alGuardar: (URL) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var canvas = PKCanvasView()
    @State private var color = 0
    private let colores: [(String, UIColor)] = [("Negro", .black), ("Azul", UIColor(red: 0.05, green: 0.15, blue: 0.6, alpha: 1))]

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                ZStack(alignment: .bottom) {
                    RoundedRectangle(cornerRadius: 16).fill(Color.white)
                    Rectangle().fill(Color.gray.opacity(0.4)).frame(height: 1).padding(.horizontal, 30).padding(.bottom, 50)
                    LienzoPK(canvas: canvas)
                }
                .frame(maxWidth: 640, maxHeight: 280)
                .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(Color.primary.opacity(0.1)))
                Picker("Color", selection: $color) {
                    ForEach(colores.indices, id: \.self) { Text(colores[$0].0).tag($0) }
                }
                .pickerStyle(.segmented)
                .frame(maxWidth: 300)
                Text("Firma con el dedo o con el Apple Pencil").font(.footnote).foregroundStyle(.secondary)
                Spacer()
            }
            .padding()
            .navigationTitle("Nueva firma")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } }
                ToolbarItem(placement: .topBarLeading) {
                    Button("Borrar") { canvas.drawing = PKDrawing() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Guardar") {
                        if let u = FirmasGuardadas.guardar(canvas.drawing) { alGuardar(u) }
                        dismiss()
                    }
                    .bold()
                }
            }
            .onAppear { aplicarColor() }
            .onChange(of: color) { _, _ in aplicarColor() }
        }
        .presentationDetents([.medium, .large])
    }

    private func aplicarColor() {
        canvas.tool = PKInkingTool(.pen, color: colores[color].1, width: 4)
    }
}

/// Marcador, bolígrafo y borrador sobre la página (ideal con Apple Pencil en iPad).
struct AnotarView: View {
    let docId: UUID
    let pagina: Pagina
    @ObservedObject private var store = DocumentStore.shared
    @Environment(\.dismiss) private var dismiss
    @State private var canvas = PKCanvasView()
    @State private var fondo: UIImage?
    @State private var lienzo: CGSize = .zero
    @State private var herramienta = 0
    @State private var cargado = false

    private struct Herr { let nombre: String; let icono: String; let tool: () -> PKTool; let color: Color }
    private let herramientas: [Herr] = [
        Herr(nombre: "Resaltador amarillo", icono: "highlighter", tool: { PKInkingTool(.marker, color: .systemYellow, width: 26) }, color: .yellow),
        Herr(nombre: "Resaltador verde", icono: "highlighter", tool: { PKInkingTool(.marker, color: .systemGreen, width: 26) }, color: .green),
        Herr(nombre: "Resaltador rosa", icono: "highlighter", tool: { PKInkingTool(.marker, color: .systemPink, width: 26) }, color: .pink),
        Herr(nombre: "Bolígrafo negro", icono: "pencil.tip", tool: { PKInkingTool(.pen, color: .black, width: 3) }, color: .black),
        Herr(nombre: "Bolígrafo azul", icono: "pencil.tip", tool: { PKInkingTool(.pen, color: .systemBlue, width: 3) }, color: .blue),
        Herr(nombre: "Bolígrafo rojo", icono: "pencil.tip", tool: { PKInkingTool(.pen, color: .systemRed, width: 3) }, color: .red),
        Herr(nombre: "Borrador", icono: "eraser", tool: { PKEraserTool(.vector) }, color: .gray),
    ]

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                GeometryReader { geo in
                    if let fondo {
                        let r = RecorteView.encajar(fondo.size, en: CGRect(origin: .zero, size: geo.size).insetBy(dx: 16, dy: 16))
                        ZStack {
                            Image(uiImage: fondo).resizable()
                            LienzoPK(canvas: canvas)
                        }
                        .frame(width: r.width, height: r.height)
                        .shadow(color: .black.opacity(0.15), radius: 8, y: 3)
                        .position(x: r.midX, y: r.midY)
                        .onAppear { prepararLienzo(r.size) }
                        .onChange(of: r.size) { _, s in prepararLienzo(s) }
                    } else {
                        ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                    }
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(herramientas.indices, id: \.self) { i in
                            let h = herramientas[i]
                            Button {
                                herramienta = i
                                canvas.tool = h.tool()
                            } label: {
                                Image(systemName: h.icono)
                                    .font(.title3)
                                    .foregroundStyle(h.color)
                                    .frame(width: 46, height: 46)
                                    .background(herramienta == i ? AnyShapeStyle(.tint.opacity(0.18)) : AnyShapeStyle(Color.clear), in: RoundedRectangle(cornerRadius: 10))
                            }
                            .accessibilityLabel(h.nombre)
                            .accessibilityAddTraits(herramienta == i ? .isSelected : [])
                        }
                        Divider().frame(height: 30)
                        Button { canvas.undoManager?.undo() } label: { Image(systemName: "arrow.uturn.backward").frame(width: 46, height: 46) }
                            .accessibilityLabel("Deshacer")
                        Button { canvas.drawing = PKDrawing() } label: { Image(systemName: "trash").frame(width: 46, height: 46) }
                            .accessibilityLabel("Borrar todo")
                    }
                    .padding(.horizontal)
                }
                .padding(.vertical, 6)
                .background(.bar)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Anotar")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Guardar") { guardar() }.bold() }
            }
        }
        .task {
            var sinCapa = pagina
            sinCapa.capa = nil
            fondo = await ScanRender.imagenAsync(pagina: sinCapa, carpeta: store.carpeta(docId), maxLado: 1800)
            canvas.tool = herramientas[0].tool()
        }
    }

    private func prepararLienzo(_ tam: CGSize) {
        guard tam.width > 1 else { return }
        if !cargado {
            cargado = true
            if let f = pagina.dibujo, let data = try? Data(contentsOf: store.carpeta(docId).appending(path: f)),
               let d = try? PKDrawing(data: data) {
                let w0 = pagina.lienzoAncho ?? Double(tam.width)
                let s = tam.width / CGFloat(max(w0, 1))
                canvas.drawing = d.transformed(using: CGAffineTransform(scaleX: s, y: s))
            }
        } else if lienzo.width > 1, abs(lienzo.width - tam.width) > 0.5 {
            let s = tam.width / lienzo.width
            canvas.drawing = canvas.drawing.transformed(using: CGAffineTransform(scaleX: s, y: s))
        }
        lienzo = tam
    }

    private func guardar() {
        let dir = store.carpeta(docId)
        var p = store.documento(docId)?.paginas.first { $0.id == pagina.id } ?? pagina
        for f in [p.capa, p.dibujo].compactMap({ $0 }) { try? FileStore.fm.removeItem(at: dir.appending(path: f)) }
        let dibujo = canvas.drawing
        if dibujo.strokes.isEmpty || lienzo.width < 1 {
            p.capa = nil
            p.dibujo = nil
        } else {
            let px = (fondo?.size.width ?? lienzo.width) * (fondo?.scale ?? 1)
            let img = FirmasGuardadas.imagen(de: dibujo, rect: CGRect(origin: .zero, size: lienzo), escala: min(4, max(1, px / lienzo.width)))
            let capa = "capa-\(UUID().uuidString).png"
            let datos = "dibujo-\(UUID().uuidString).data"
            try? img.pngData()?.write(to: dir.appending(path: capa), options: .atomic)
            try? dibujo.dataRepresentation().write(to: dir.appending(path: datos), options: .atomic)
            p.capa = capa
            p.dibujo = datos
            p.lienzoAncho = Double(lienzo.width)
            p.lienzoAlto = Double(lienzo.height)
        }
        store.actualizarPagina(p, en: docId)
        dismiss()
    }
}
