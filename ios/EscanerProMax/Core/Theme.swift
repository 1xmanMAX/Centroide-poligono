import SwiftUI

/// Paletas que el usuario puede elegir en Ajustes › Apariencia. Todas probadas en claro y oscuro.
enum AppPalette: String, CaseIterable, Identifiable {
    case morado, azul, verde, turquesa, naranja, rojo, rosa, grafito

    var id: String { rawValue }

    var nombre: String {
        switch self {
        case .morado: "Morado"
        case .azul: "Azul"
        case .verde: "Verde"
        case .turquesa: "Turquesa"
        case .naranja: "Naranja"
        case .rojo: "Rojo"
        case .rosa: "Rosa"
        case .grafito: "Grafito"
        }
    }

    var color: Color {
        switch self {
        case .morado: Color(red: 0.42, green: 0.36, blue: 1.00)
        case .azul: Color(red: 0.04, green: 0.48, blue: 1.00)
        case .verde: Color(red: 0.16, green: 0.66, blue: 0.33)
        case .turquesa: Color(red: 0.00, green: 0.66, blue: 0.62)
        case .naranja: Color(red: 0.96, green: 0.52, blue: 0.04)
        case .rojo: Color(red: 0.90, green: 0.22, blue: 0.24)
        case .rosa: Color(red: 0.92, green: 0.28, blue: 0.56)
        case .grafito: Color(light: Color(white: 0.22), dark: Color(white: 0.82))
        }
    }
}

enum AppAppearance: String, CaseIterable, Identifiable {
    case sistema, claro, oscuro
    var id: String { rawValue }
    var nombre: String {
        switch self {
        case .sistema: "Automático"
        case .claro: "Claro"
        case .oscuro: "Oscuro"
        }
    }
    var colorScheme: ColorScheme? {
        switch self {
        case .sistema: nil
        case .claro: .light
        case .oscuro: .dark
        }
    }
}

extension Color {
    /// Color que cambia con el modo claro/oscuro del sistema.
    init(light: Color, dark: Color) {
        self.init(uiColor: UIColor { $0.userInterfaceStyle == .dark ? UIColor(dark) : UIColor(light) })
    }
}

/// Claves de @AppStorage compartidas por toda la app.
enum Pref {
    static let paleta = "pref.paleta"
    static let apariencia = "pref.apariencia"
    static let ocrAutomatico = "pref.ocrAutomatico"
    static let filtroPorDefecto = "pref.filtroPorDefecto"
    static let calidadPDF = "pref.calidadPDF"
    static let geoProporcion = "pref.geo.proporcion"
    static let geoSello = "pref.geo.sello"
    static let geoCalidadExport = "pref.geo.calidadExport"
    static let bovedaBloqueoInmediato = "pref.boveda.bloqueoInmediato"
}
