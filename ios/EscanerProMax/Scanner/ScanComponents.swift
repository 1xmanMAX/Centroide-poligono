import SwiftUI
import UIKit
import VisionKit

/// Rutas de navegación del módulo.
enum RutaEscaner: Hashable {
    case documento(UUID)
    case editor(UUID, UUID, HerramientaEditor)
    case dni
}

/// Página renderizada (asíncrona, con caché).
struct PaginaRender: View {
    let docId: UUID
    let pagina: Pagina
    var maxLado: CGFloat = ScanRender.ladoMiniatura
    var modo: ContentMode = .fit
    @State private var imagen: UIImage?

    var body: some View {
        ZStack {
            if let imagen {
                Image(uiImage: imagen).resizable().aspectRatio(contentMode: modo)
            } else {
                Rectangle().fill(Color(.tertiarySystemFill))
                    .overlay(ProgressView())
            }
        }
        .task(id: ScanRender.clave(pagina) + "\(maxLado)") {
            let dir = DocumentStore.shared.carpeta(docId)
            imagen = await ScanRender.imagenAsync(pagina: pagina, carpeta: dir, maxLado: maxLado)
        }
        .accessibilityHidden(true)
    }
}

/// Miniatura de página con proporción fija y esquinas redondeadas.
struct MiniaturaPagina: View {
    let docId: UUID
    let pagina: Pagina
    var ancho: CGFloat = 56
    var seleccionada = false
    var numero: Int?

    var body: some View {
        PaginaRender(docId: docId, pagina: pagina, maxLado: ScanRender.ladoMiniatura, modo: .fill)
            .frame(width: ancho, height: ancho * 1.36)
            .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .strokeBorder(seleccionada ? AnyShapeStyle(.tint) : AnyShapeStyle(Color.primary.opacity(0.12)),
                                  lineWidth: seleccionada ? 3 : 1)
            }
            .overlay(alignment: .bottomTrailing) {
                if let numero {
                    Text("\(numero)")
                        .font(.caption2.weight(.bold).monospacedDigit())
                        .padding(.horizontal, 5).padding(.vertical, 1)
                        .background(.ultraThinMaterial, in: Capsule())
                        .padding(3)
                }
            }
            .accessibilityElement()
            .accessibilityLabel(numero.map { "Página \($0)" } ?? "Página")
            .accessibilityAddTraits(seleccionada ? .isSelected : [])
    }
}

/// Sección con título al estilo de Ajustes, para pantallas en dos columnas.
struct SeccionTarjeta<Contenido: View>: View {
    let titulo: String
    var pie: String?
    @ViewBuilder var contenido: Contenido

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(titulo.uppercased())
                .font(.footnote.weight(.medium))
                .foregroundStyle(.secondary)
                .padding(.horizontal, 4)
            VStack(alignment: .leading, spacing: 12) { contenido }
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            if let pie {
                Text(pie).font(.footnote).foregroundStyle(.secondary).padding(.horizontal, 4)
            }
        }
    }
}

/// «Guardar en Archivos»: selector del sistema para exportar copias.
struct ExportadorArchivos: UIViewControllerRepresentable {
    let urls: [URL]
    var alTerminar: (Bool) -> Void = { _ in }

    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        let vc = UIDocumentPickerViewController(forExporting: urls, asCopy: true)
        vc.delegate = context.coordinator
        return vc
    }

    func updateUIViewController(_ uiViewController: UIDocumentPickerViewController, context: Context) {}

    func makeCoordinator() -> Coordinator { Coordinator(alTerminar) }

    final class Coordinator: NSObject, UIDocumentPickerDelegate {
        let fin: (Bool) -> Void
        init(_ fin: @escaping (Bool) -> Void) { self.fin = fin }
        func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) { fin(true) }
        func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) { fin(false) }
    }
}

/// Imagen con Live Text (VisionKit): seleccionar texto, detectar datos (teléfonos, direcciones, fechas) y códigos.
struct LiveTextImagen: UIViewRepresentable {
    let imagen: UIImage
    var activo = true

    func makeUIView(context: Context) -> UIImageView {
        let v = UIImageView()
        v.contentMode = .scaleAspectFit
        v.isUserInteractionEnabled = true
        v.setContentHuggingPriority(.defaultLow, for: .horizontal)
        v.setContentHuggingPriority(.defaultLow, for: .vertical)
        v.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        v.setContentCompressionResistancePriority(.defaultLow, for: .vertical)
        if ImageAnalyzer.isSupported {
            let i = ImageAnalysisInteraction()
            i.preferredInteractionTypes = .automatic
            v.addInteraction(i)
            context.coordinator.interaccion = i
        }
        return v
    }

    func updateUIView(_ v: UIImageView, context: Context) {
        guard v.image !== imagen else { return }
        v.image = imagen
        context.coordinator.analizar(imagen, activo: activo)
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    @MainActor
    final class Coordinator {
        var interaccion: ImageAnalysisInteraction?
        private let analizador = ImageAnalyzer.isSupported ? ImageAnalyzer() : nil
        private var tarea: Task<Void, Never>?

        func analizar(_ img: UIImage, activo: Bool) {
            tarea?.cancel()
            interaccion?.analysis = nil
            guard activo, let analizador, let interaccion else { return }
            tarea = Task {
                let cfg = ImageAnalyzer.Configuration([.text, .machineReadableCode])
                let a = try? await analizador.analyze(img, configuration: cfg)
                if !Task.isCancelled { interaccion.analysis = a }
            }
        }
    }
}

extension View {
    /// Aviso flotante breve.
    func avisoFlotante(_ texto: Binding<String?>) -> some View {
        overlay(alignment: .top) {
            if let t = texto.wrappedValue {
                Label(t, systemImage: "checkmark.circle.fill")
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.regularMaterial, in: Capsule())
                    .shadow(color: .black.opacity(0.15), radius: 8, y: 3)
                    .padding(.top, 8)
                    .transition(.move(edge: .top).combined(with: .opacity))
                    .task(id: t) {
                        try? await Task.sleep(for: .seconds(2.2))
                        withAnimation { texto.wrappedValue = nil }
                    }
                    .accessibilityAddTraits(.updatesFrequently)
            }
        }
        .animation(.spring(duration: 0.35), value: texto.wrappedValue)
    }

    /// Capa de «trabajando…» que bloquea la interacción.
    func trabajando(_ texto: String?) -> some View {
        overlay {
            if let texto {
                ZStack {
                    Color.black.opacity(0.12).ignoresSafeArea()
                    VStack(spacing: 12) {
                        ProgressView().controlSize(.large)
                        Text(texto).font(.subheadline.weight(.medium))
                    }
                    .padding(24)
                    .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                }
            }
        }
    }
}

/// Fecha corta en español: «23 dic 2026».
enum FechaCorta {
    static let f: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "es_ES")
        f.dateStyle = .medium
        f.timeStyle = .none
        return f
    }()
    static func texto(_ d: Date) -> String { f.string(from: d) }
}
