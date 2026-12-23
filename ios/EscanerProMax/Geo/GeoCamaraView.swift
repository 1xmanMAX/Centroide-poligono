import SwiftUI
import AVFoundation

/// Cámara minimalista de Foto GPS.
struct GeoCamaraView: View {
    let proyecto: UUID
    var etiqueta: String?

    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @StateObject private var camara = GeoCamara()
    @ObservedObject private var ubicacion = GeoUbicacion.shared
    @ObservedObject private var store = GeoStore.shared
    @AppStorage(Pref.geoProporcion) private var proporcion = GeoAspect.r43.rawValue
    @State private var ultima: FotoGeo?
    @State private var tomadas = 0
    @State private var destello = false
    @State private var camaraSistema = false
    @State private var etiquetaActual: String?
    @State private var avisoGPS = false
    @State private var demoPrevia: [Bool: UIImage] = [:]
    @State private var lenteDemo: CGFloat = 1

    private var aspecto: GeoAspect { GeoAspect(rawValue: proporcion) ?? .r43 }
    private var simulada: Bool { camara.estado == .sinCamara }
    private var lentes: [CGFloat] { simulada ? [0.5, 1, 2] : camara.lentes }
    private var lenteActual: CGFloat { simulada ? lenteDemo : camara.lente }

    var body: some View {
        GeometryReader { geo in
            let horizontal = geo.size.width > geo.size.height
            ZStack {
                Color.black.ignoresSafeArea()
                previa(horizontal: horizontal, en: geo.size)
                if horizontal {
                    HStack {
                        barraSuperior(vertical: true)
                        Spacer()
                        controles(vertical: true)
                    }
                    .padding(.horizontal, 8)
                } else {
                    VStack {
                        barraSuperior(vertical: false)
                        Spacer()
                        controles(vertical: false)
                    }
                    .padding(.bottom, 8)
                }
                if destello { Color.white.ignoresSafeArea().allowsHitTesting(false) }
            }
        }
        .preferredColorScheme(.dark)
        .statusBarHidden()
        .task {
            etiquetaActual = etiqueta
            ubicacion.iniciar()
            await camara.preparar()
        }
        .onDisappear {
            camara.detener()
            ubicacion.detener()
        }
        .fullScreenCover(isPresented: $camaraSistema) {
            GeoCamaraSistema { datos in
                camaraSistema = false
                if let datos { Task { await guardar(datos, origen: "iphone") } }
            }
            .ignoresSafeArea()
        }
        .alert("Ubicación desactivada", isPresented: $avisoGPS) {
            Button("Abrir Ajustes") { if let u = URL(string: UIApplication.openSettingsURLString) { openURL(u) } }
            Button("Seguir sin GPS", role: .cancel) {}
        } message: {
            Text("Las fotos se guardarán sin coordenadas ni dirección. Para georreferenciarlas, permite la ubicación «Mientras se usa la app» en Ajustes.")
        }
        .sensoryFeedback(.impact(weight: .medium), trigger: tomadas)
    }

    // MARK: Vista previa

    @ViewBuilder
    private func previa(horizontal: Bool, en tam: CGSize) -> some View {
        let marco = GeoCamaraView.marcoVideo(en: tam, horizontal: horizontal)
        ZStack {
            switch camara.estado {
            case .lista, .preparando:
                if camara.estado == .lista {
                    GeoVistaPrevia(camara: camara)
                } else {
                    Color.black
                }
            case .sinCamara:
                if let img = demoPrevia[horizontal] {
                    Image(uiImage: img).resizable().scaledToFill()
                        .scaleEffect(lenteDemo < 1 ? 1 : lenteDemo == 1 ? 1.25 : 1.9)
                        .frame(width: marco.width, height: marco.height)
                        .clipped()
                } else {
                    Color.black.onAppear {
                        let t = horizontal ? CGSize(width: 1600, height: 1200) : CGSize(width: 1200, height: 1600)
                        demoPrevia[horizontal] = Demo.imagenObra(semilla: 4, tamano: t)
                    }
                }
            case .sinPermiso:
                VStack(spacing: 14) {
                    Image(systemName: "camera.fill").font(.largeTitle)
                    Text("Sin acceso a la cámara").font(.headline)
                    Text("Permite la cámara en Ajustes para tomar fotos georreferenciadas.")
                        .font(.subheadline).multilineTextAlignment(.center).foregroundStyle(.secondary)
                    Button("Abrir Ajustes") { if let u = URL(string: UIApplication.openSettingsURLString) { openURL(u) } }
                        .buttonStyle(.borderedProminent)
                }
                .padding(32)
            }
        }
        .frame(width: marco.width, height: marco.height)
        .overlay { mascara(marco: marco.size, horizontal: horizontal) }
        .position(x: marco.midX, y: marco.midY)
    }

    /// Rectángulo 4:3 (o 3:4) del vídeo dentro de la pantalla, desplazado para dejar sitio a los controles.
    static func marcoVideo(en t: CGSize, horizontal: Bool) -> CGRect {
        let a: CGFloat = horizontal ? 4 / 3 : 3 / 4
        var w = t.width, h = w / a
        if h > t.height { h = t.height; w = h * a }
        let y = horizontal ? (t.height - h) / 2 : max(0, min((t.height - h) / 2 - 30, t.height - h))
        return CGRect(x: (t.width - w) / 2, y: y, width: w, height: h)
    }

    /// Oscurece lo que quedará fuera del recorte elegido.
    private func mascara(marco: CGSize, horizontal: Bool) -> some View {
        let r = RecorteGeo.centrado(tamano: marco, aspecto: aspecto)
        let rect = CGRect(x: r.x * marco.width, y: r.y * marco.height, width: r.ancho * marco.width, height: r.alto * marco.height)
        return ZStack {
            if !r.esCompleto {
                Path { p in
                    p.addRect(CGRect(origin: .zero, size: marco))
                    p.addRect(rect)
                }
                .fill(Color.black.opacity(0.55), style: FillStyle(eoFill: true))
                Rectangle().strokeBorder(.white.opacity(0.7), lineWidth: 1)
                    .frame(width: rect.width, height: rect.height)
                    .position(x: rect.midX, y: rect.midY)
            }
        }
        .allowsHitTesting(false)
        .animation(.snappy, value: proporcion)
    }

    // MARK: Controles

    @ViewBuilder
    private func barraSuperior(vertical: Bool) -> some View {
        let contenido = Group {
            botonCirculo("xmark", etiqueta: "Cerrar") { dismiss() }
            if camara.tieneFlash || simulada {
                botonCirculo(iconoFlash, etiqueta: "Flash") { siguienteFlash() }
            }
            Button {
                let todos = GeoAspect.allCases
                let i = todos.firstIndex(of: aspecto) ?? 0
                proporcion = todos[(i + 1) % todos.count].rawValue
            } label: {
                Text(aspecto == .libre ? "Orig." : aspecto.rawValue)
                    .font(.footnote.weight(.bold).monospacedDigit())
                    .foregroundStyle(.white)
                    .frame(minWidth: 44, minHeight: 36)
                    .padding(.horizontal, 4)
                    .background(Capsule().fill(.black.opacity(0.45)))
            }
            .accessibilityLabel("Recorte \(aspecto.rawValue)")
            if let p = store.indice(proyecto)?.proyecto, !p.etiquetas.isEmpty {
                Menu {
                    Button("Sin etiqueta") { etiquetaActual = nil }
                    ForEach(p.etiquetas, id: \.self) { e in Button(e) { etiquetaActual = e } }
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "tag.fill")
                        if let e = etiquetaActual { Text(e).lineLimit(1) }
                    }
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 10)
                    .frame(minHeight: 36)
                    .background(Capsule().fill(.black.opacity(0.45)))
                }
                .accessibilityLabel("Etiqueta \(etiquetaActual ?? "ninguna")")
            }
            indicadorGPS
        }
        if vertical {
            VStack(spacing: 14) { contenido; Spacer() }.padding(.vertical, 12)
        } else {
            HStack(spacing: 10) { contenido }
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 12)
                .padding(.top, 8)
        }
    }

    private var indicadorGPS: some View {
        let p = ubicacion.precisionActual
        let color = GeoCamaraView.colorPrecision(p, sinPermiso: ubicacion.sinPermiso)
        let texto = ubicacion.sinPermiso ? "Sin GPS" : p.map { "±\(Int($0.rounded())) m" } ?? "GPS…"
        return Button {
            if ubicacion.sinPermiso { avisoGPS = true }
        } label: {
            HStack(spacing: 5) {
                Circle().fill(color).frame(width: 8, height: 8)
                Text(texto).font(.caption.weight(.semibold).monospacedDigit())
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 10)
            .frame(minHeight: 36)
            .background(Capsule().fill(.black.opacity(0.45)))
        }
        .accessibilityLabel(ubicacion.sinPermiso ? "Ubicación desactivada" : "Precisión GPS \(texto)")
    }

    static func colorPrecision(_ p: Double?, sinPermiso: Bool) -> Color {
        guard !sinPermiso, let p else { return Color.gray }
        if p <= 10 { return Color.green }
        if p <= 30 { return Color.yellow }
        return Color.red
    }

    private var iconoFlash: String {
        switch camara.flash {
        case .on: "bolt.fill"
        case .off: "bolt.slash.fill"
        default: "bolt.badge.automatic.fill"
        }
    }

    private func siguienteFlash() {
        switch camara.flash {
        case .auto: camara.flash = .on
        case .on: camara.flash = .off
        default: camara.flash = .auto
        }
    }

    private func botonCirculo(_ icono: String, etiqueta: String, accion: @escaping () -> Void) -> some View {
        Button(action: accion) {
            Image(systemName: icono)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 40, height: 40)
                .background(Circle().fill(.black.opacity(0.45)))
        }
        .accessibilityLabel(etiqueta)
    }

    @ViewBuilder
    private func controles(vertical: Bool) -> some View {
        let selectorLentes = Group {
            if lentes.count > 1 {
                ForEach(lentes, id: \.self) { l in
                    let activa = abs(l - lenteActual) < 0.01
                    Button {
                        if simulada { lenteDemo = l } else { camara.elegirLente(l) }
                    } label: {
                        Text(GeoCamaraView.textoLente(l, activa: activa))
                            .font(.system(size: activa ? 13 : 11, weight: .bold).monospacedDigit())
                            .foregroundStyle(activa ? Color.yellow : Color.white)
                            .frame(width: activa ? 40 : 32, height: activa ? 40 : 32)
                            .background(Circle().fill(.black.opacity(0.5)))
                    }
                    .accessibilityLabel("Lente \(GeoCamaraView.textoLente(l, activa: true))")
                }
            }
        }
        let disparador = Button(action: disparar) {
            ZStack {
                Circle().strokeBorder(.white, lineWidth: 4).frame(width: 78, height: 78)
                Circle().fill(.white).frame(width: 64, height: 64).scaleEffect(camara.disparando ? 0.85 : 1)
            }
        }
        .disabled(!(camara.estado == .lista || simulada))
        .accessibilityLabel("Disparar")

        let miniatura = Button { dismiss() } label: {
            ZStack {
                RoundedRectangle(cornerRadius: 10).fill(.white.opacity(0.15))
                if let u = ultima {
                    GeoMiniatura(url: store.url(u, proyecto: proyecto), lado: 160, foto: u)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                }
                if tomadas > 0 {
                    Text("\(tomadas)")
                        .font(.caption2.bold())
                        .foregroundStyle(.white)
                        .padding(4)
                        .background(Circle().fill(.tint))
                        .offset(x: 22, y: -22)
                }
            }
            .frame(width: 52, height: 52)
        }
        .accessibilityLabel(tomadas > 0 ? "Ver \(tomadas) fotos tomadas" : "Volver a la galería")

        let sistema = Button { camaraSistema = true } label: {
            VStack(spacing: 2) {
                Image(systemName: "iphone.rear.camera")
                    .font(.system(size: 18, weight: .semibold))
                    .frame(width: 52, height: 52)
                    .background(Circle().fill(.black.opacity(0.45)))
                Text("Cámara del iPhone").font(.system(size: 9, weight: .semibold)).lineLimit(1).fixedSize()
            }
            .foregroundStyle(.white)
        }
        .disabled(!GeoCamaraSistema.disponible && !Demo.activo)
        .accessibilityLabel("Usar la cámara del iPhone")

        if vertical {
            HStack(spacing: 14) {
                VStack(spacing: 10) { selectorLentes }
                VStack(spacing: 26) {
                    sistema
                    disparador
                    miniatura
                }
            }
            .padding(.trailing, 8)
        } else {
            VStack(spacing: 18) {
                HStack(spacing: 12) { selectorLentes }
                HStack {
                    miniatura.frame(maxWidth: .infinity)
                    disparador
                    sistema.frame(maxWidth: .infinity)
                }
                .padding(.horizontal, 24)
            }
        }
    }

    static func textoLente(_ l: CGFloat, activa: Bool) -> String {
        let n = l < 1 ? "0,5" : String(format: "%.0f", l)
        return activa ? n + "×" : n
    }

    // MARK: Acciones

    private func disparar() {
        withAnimation(.easeOut(duration: 0.08)) { destello = true }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) { withAnimation(.easeIn(duration: 0.2)) { destello = false } }
        if simulada {
            // Simulador: guarda una imagen sintética para probar el flujo.
            if let d = GeoDemo.jpeg(semilla: 20 + tomadas, vertical: false) { Task { await guardar(d, origen: "demo") } }
            return
        }
        camara.disparar { datos in
            guard let datos else { return }
            Task { await guardar(datos, origen: "app") }
        }
    }

    private func guardar(_ datos: Data, origen: String) async {
        let gps = ubicacion.datosActuales
        tomadas += 1
        if let f = await store.agregar(datos: datos, en: proyecto, fecha: Date(), gps: gps,
                                       direccion: gps == nil ? nil : ubicacion.direccionActual,
                                       etiqueta: etiquetaActual, origen: origen) {
            ultima = f
        }
    }
}
