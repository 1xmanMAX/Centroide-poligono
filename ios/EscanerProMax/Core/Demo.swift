import SwiftUI

/// Modo demostración para capturas automáticas en el simulador (CI).
/// Argumentos: `-demo` (datos de ejemplo sintéticos), `-pantalla <id>` (pantalla inicial), `-oscuro`/`-claro`.
/// Ids de pantalla: docs, docs.detalle, docs.editor, docs.filtros, docs.exportar, docs.dni,
/// geo, geo.proyecto, geo.visor, geo.camara, geo.exportar, geo.mapa, boveda, boveda.abierta, ajustes, ajustes.apariencia.
enum Demo {
    static let args = ProcessInfo.processInfo.arguments

    static var activo: Bool { args.contains("-demo") }

    static var pantalla: String {
        guard let i = args.firstIndex(of: "-pantalla"), i + 1 < args.count else { return "" }
        return args[i + 1]
    }

    static func es(_ id: String) -> Bool { activo && pantalla == id }

    static var esquemaForzado: ColorScheme? {
        if args.contains("-oscuro") { return .dark }
        if args.contains("-claro") { return .light }
        return nil
    }

    static var tabInicial: AppTab {
        let p = pantalla
        if p.hasPrefix("geo") { return .geo }
        if p.hasPrefix("boveda") { return .boveda }
        if p.hasPrefix("ajustes") { return .ajustes }
        return .documentos
    }

    /// La Bóveda solo se abre sin Face ID en el simulador y en modo demo.
    static var saltarAutenticacion: Bool {
        #if targetEnvironment(simulator)
        return activo
        #else
        return false
        #endif
    }

    /// Imagen sintética de un documento (nunca datos reales).
    static func imagenDocumento(titulo: String = "FACTURA", lineas: Int = 14, color: UIColor = .white,
                                tamano: CGSize = CGSize(width: 1240, height: 1754)) -> UIImage {
        UIGraphicsImageRenderer(size: tamano).image { ctx in
            color.setFill(); ctx.fill(CGRect(origin: .zero, size: tamano))
            let tit: [NSAttributedString.Key: Any] = [.font: UIFont.boldSystemFont(ofSize: 72), .foregroundColor: UIColor.black]
            (titulo as NSString).draw(at: CGPoint(x: 100, y: 110), withAttributes: tit)
            UIColor(white: 0.2, alpha: 1).setFill()
            for i in 0..<lineas {
                let w = CGFloat([900, 1000, 760, 980, 640][i % 5])
                ctx.fill(CGRect(x: 100, y: 300 + CGFloat(i) * 80, width: w, height: 22))
            }
            UIColor(red: 0.42, green: 0.36, blue: 1, alpha: 1).setFill()
            ctx.fill(CGRect(x: 100, y: tamano.height - 260, width: 420, height: 90))
        }
    }

    /// Foto sintética tipo «obra» (cielo, terreno y una figura) para Foto GPS.
    static func imagenObra(semilla: Int, tamano: CGSize = CGSize(width: 1600, height: 1200)) -> UIImage {
        UIGraphicsImageRenderer(size: tamano).image { ctx in
            let h = CGFloat(semilla % 7) / 7
            UIColor(hue: 0.58, saturation: 0.35, brightness: 0.95, alpha: 1).setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: tamano.width, height: tamano.height * 0.5))
            UIColor(hue: 0.08 + h * 0.06, saturation: 0.5, brightness: 0.55 + h * 0.2, alpha: 1).setFill()
            ctx.fill(CGRect(x: 0, y: tamano.height * 0.5, width: tamano.width, height: tamano.height * 0.5))
            UIColor(hue: 0.12, saturation: 0.8, brightness: 0.9, alpha: 1).setFill()
            let x = CGFloat(200 + (semilla * 173) % 900)
            ctx.cgContext.fillEllipse(in: CGRect(x: x, y: tamano.height * 0.35, width: 360, height: 260))
            UIColor(white: 0.25, alpha: 1).setFill()
            ctx.fill(CGRect(x: x + 400, y: tamano.height * 0.3, width: 60, height: 340))
        }
    }

    /// Cada módulo registra aquí cómo sembrar sus datos de ejemplo.
    static var sembradores: [() -> Void] { [VaultStore.sembrarDemo, ScannerDemo.sembrar, GeoDemo.sembrar] }

    static func prepararDatos() {
        // Empezar siempre desde cero para que las capturas sean reproducibles.
        for url in [FileStore.documentos, FileStore.proyectosGeo, FileStore.boveda] {
            try? FileStore.fm.removeItem(at: url)
        }
        sembradores.forEach { $0() }
    }
}
