import UIKit

/// Datos de ejemplo sintéticos para las capturas automáticas (nunca fotos reales).
enum GeoDemo {
    struct Punto { let lat: Double; let lon: Double; let dir: String; let etiqueta: String?; let desc: String; let dias: Int; let hora: Int; let minuto: Int; let vertical: Bool }

    static let fechaBase: Date = {
        var c = DateComponents()
        c.year = 2026; c.month = 12; c.day = 20; c.hour = 0; c.minute = 0
        return Calendar.current.date(from: c) ?? Date()
    }()

    static let proyectos: [(String, [String], [Punto])] = [
        ("Obra Av. Central", ["tierras", "nivelación", "drenaje"], [
            Punto(lat: -12.046374, lon: -77.042793, dir: "Av. Central 1234, Cercado de Lima, Lima", etiqueta: "tierras", desc: "Excavación de zanja tramo A", dias: 0, hora: 9, minuto: 12, vertical: false),
            Punto(lat: -12.046512, lon: -77.042610, dir: "Av. Central 1250, Cercado de Lima, Lima", etiqueta: "tierras", desc: "Acopio de material excedente", dias: 0, hora: 9, minuto: 40, vertical: false),
            Punto(lat: -12.046701, lon: -77.042402, dir: "Av. Central 1290, Cercado de Lima, Lima", etiqueta: "drenaje", desc: "Colocación de tubería PVC 12\"", dias: 0, hora: 11, minuto: 5, vertical: true),
            Punto(lat: -12.046822, lon: -77.042255, dir: "Jr. Los Olivos 210, Cercado de Lima, Lima", etiqueta: "drenaje", desc: "Buzón B-3 encofrado", dias: 0, hora: 15, minuto: 30, vertical: false),
            Punto(lat: -12.046155, lon: -77.043020, dir: "Av. Central 1190, Cercado de Lima, Lima", etiqueta: "nivelación", desc: "Control de cotas con nivel", dias: 1, hora: 8, minuto: 50, vertical: false),
            Punto(lat: -12.045990, lon: -77.043233, dir: "Av. Central 1150, Cercado de Lima, Lima", etiqueta: "nivelación", desc: "", dias: 1, hora: 10, minuto: 18, vertical: false),
            Punto(lat: -12.045811, lon: -77.043421, dir: "Av. Central 1120, Cercado de Lima, Lima", etiqueta: nil, desc: "Señalización de obra", dias: 1, hora: 16, minuto: 2, vertical: true),
            Punto(lat: -12.045702, lon: -77.043555, dir: "Av. Central 1100, Cercado de Lima, Lima", etiqueta: "tierras", desc: "Compactación de base", dias: 3, hora: 9, minuto: 0, vertical: false),
        ]),
        ("Nivelación lote 4", ["nivelación", "tierras"], [
            Punto(lat: -16.398866, lon: -71.536961, dir: "Calle Mercaderes 118, Arequipa", etiqueta: "nivelación", desc: "Estacado del lote", dias: 2, hora: 8, minuto: 15, vertical: false),
            Punto(lat: -16.398950, lon: -71.537120, dir: "Calle Mercaderes 130, Arequipa", etiqueta: "nivelación", desc: "Lectura de mira", dias: 2, hora: 8, minuto: 45, vertical: false),
            Punto(lat: -16.399040, lon: -71.537260, dir: "Calle Mercaderes 142, Arequipa", etiqueta: "tierras", desc: "Corte de terreno", dias: 4, hora: 14, minuto: 20, vertical: false),
        ]),
        ("Drenaje pluvial sector 2", ["drenaje"], [
            Punto(lat: -13.531950, lon: -71.967463, dir: "Av. El Sol 345, Cusco", etiqueta: "drenaje", desc: "Cuneta revestida", dias: 6, hora: 10, minuto: 10, vertical: false),
        ]),
    ]

    static func sembrar() {
        let raiz = FileStore.proyectosGeo
        for (n, (nombre, etiquetas, puntos)) in proyectos.enumerated() {
            let pid = UUID(uuidString: String(format: "00000000-0000-4000-8000-%012d", n + 1)) ?? UUID()
            let dir = raiz.appending(path: pid.uuidString)
            var ind = IndiceGeo(proyecto: ProyectoGeo(id: pid, nombre: nombre, fecha: fechaBase.addingTimeInterval(-86400 * 10), etiquetas: etiquetas))
            for (i, p) in puntos.enumerated() {
                let semilla = n * 10 + i
                guard let datos = jpeg(semilla: semilla, vertical: p.vertical) else { continue }
                let fecha = fechaBase.addingTimeInterval(TimeInterval(p.hora * 3600 + p.minuto * 60 - p.dias * 86400))
                // La tercera foto del segundo proyecto queda sin GPS para mostrar el aviso.
                let gps: DatosGPS? = (n == 1 && i == 2) ? nil : DatosGPS(lat: p.lat, lon: p.lon, altitud: 150 + Double(i), precision: Double(3 + i % 5), rumbo: Double((i * 47) % 360))
                let fid = UUID(uuidString: String(format: "00000000-0000-4000-9000-%06d%06d", n + 1, i + 1)) ?? UUID()
                guard var f = try? GeoArchivo.escribirFoto(datos: datos, dir: dir, fecha: fecha, gps: gps, aspecto: .r43, origen: "demo", id: fid) else { continue }
                f.direccion = gps == nil ? nil : p.dir
                f.etiqueta = p.etiqueta
                f.descripcion = p.desc
                if let g = gps, let png = GeoSello.mapaSintetico(semilla: semilla, rumbo: g.rumbo) {
                    let u = GeoSello.urlMapa(dir: dir, foto: fid)
                    _ = FileStore.dir(u.deletingLastPathComponent())
                    try? png.write(to: u, options: .atomic)
                }
                ind.fotos.append(f)
            }
            // Logos sintéticos (formas y letras, ninguna marca real) en el proyecto principal.
            if n == 0 {
                _ = FileStore.dir(dir.appending(path: "logos"))
                if let o = GeoSello.logoSintetico("AC", color: UIColor(red: 0.95, green: 0.55, blue: 0.1, alpha: 1), circular: false) {
                    try? o.write(to: GeoSello.urlLogo(dir: dir, tipo: .obra), options: .atomic)
                }
                if let e = GeoSello.logoSintetico("MD", color: UIColor(red: 0.1, green: 0.35, blue: 0.7, alpha: 1), circular: true) {
                    try? e.write(to: GeoSello.urlLogo(dir: dir, tipo: .entidad), options: .atomic)
                }
            }
            try? GeoArchivo.guardar(ind, en: dir)
            // Versiones selladas listas antes de la primera pantalla (las capturas no esperan a generarlas).
            for f in ind.fotos {
                _ = GeoSello.derivado(f, original: GeoArchivo.carpetaFotos(dir).appending(path: f.archivo))
            }
        }
    }

    /// JPEG sintético a escala 1 (2000 × 1500 px), como una foto de cámara pequeña.
    static func jpeg(semilla: Int, vertical: Bool) -> Data? {
        let puntos = vertical ? CGSize(width: 1200, height: 1600) : CGSize(width: 1600, height: 1200)
        let pixeles = vertical ? CGSize(width: 1500, height: 2000) : CGSize(width: 2000, height: 1500)
        let img = Demo.imagenObra(semilla: semilla, tamano: puntos)
        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 1
        formato.opaque = true
        let r = UIGraphicsImageRenderer(size: pixeles, format: formato)
        return r.jpegData(withCompressionQuality: 0.92) { _ in img.draw(in: CGRect(origin: .zero, size: pixeles)) }
    }

    /// Proyecto con más fotos (el que abren las capturas).
    static let proyectoPrincipal = UUID(uuidString: "00000000-0000-4000-8000-000000000001")!
}
