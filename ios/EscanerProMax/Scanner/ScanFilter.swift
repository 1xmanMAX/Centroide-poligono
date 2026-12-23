import Foundation

/// Filtros del escáner. El procesado (Core Image) está en ScanFilterEngine.swift.
enum ScanFilter: String, CaseIterable, Identifiable, Codable {
    case original, auto, documento, byn, grises, color, sinSombras, tinta, ahorro, pizarra, recibo, foto

    var id: String { rawValue }

    var nombre: String {
        switch self {
        case .original: "Original"
        case .auto: "Auto"
        case .documento: "Documento"
        case .byn: "B/N nítido"
        case .grises: "Grises"
        case .color: "Color vivo"
        case .sinSombras: "Sin sombras"
        case .tinta: "Tinta"
        case .ahorro: "Ahorro de tinta"
        case .pizarra: "Pizarra"
        case .recibo: "Recibo"
        case .foto: "Foto"
        }
    }
}
