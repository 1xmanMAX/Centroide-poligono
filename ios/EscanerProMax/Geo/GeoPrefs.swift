import Foundation

/// Proporción del recorte de Foto GPS (por defecto 4:3, como en Android).
enum GeoAspect: String, CaseIterable, Identifiable {
    case r43 = "4:3", r169 = "16:9", r11 = "1:1", libre = "Original"
    var id: String { rawValue }
    var valor: Double? {
        switch self {
        case .r43: 4.0 / 3.0
        case .r169: 16.0 / 9.0
        case .r11: 1
        case .libre: nil
        }
    }
}

/// Calidad al exportar. Las fotos se guardan SIEMPRE al máximo; solo se comprimen al salir del dispositivo.
enum GeoExportQuality: String, CaseIterable, Identifiable {
    case hd, maxima, ligera
    var id: String { rawValue }
    var nombre: String {
        switch self {
        case .hd: "HD (como Telegram)"
        case .maxima: "Original"
        case .ligera: "Ligera"
        }
    }
    /// Lado largo máximo en píxeles y calidad JPEG.
    var parametros: (ladoLargo: CGFloat?, calidad: CGFloat) {
        switch self {
        case .hd: (2560, 0.82)
        case .maxima: (nil, 0.95)
        case .ligera: (1280, 0.75)
        }
    }
}
