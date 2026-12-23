import Foundation
import ImageIO
import UniformTypeIdentifiers
import CoreLocation

/// Datos de ubicación que se escriben en EXIF/GPS.
struct DatosGPS: Equatable {
    var lat: Double
    var lon: Double
    var altitud: Double?
    var precision: Double?
    var rumbo: Double?
}

/// Lectura y escritura de metadatos EXIF/GPS con ImageIO.
enum GeoMetadata {
    static func fechaEXIF(_ d: Date, zona: TimeZone = .current) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = zona
        f.dateFormat = "yyyy:MM:dd HH:mm:ss"
        return f.string(from: d)
    }

    static func desplazamiento(_ d: Date, zona: TimeZone = .current) -> String {
        let s = zona.secondsFromGMT(for: d)
        let signo = s < 0 ? "-" : "+"
        return String(format: "%@%02d:%02d", signo, abs(s) / 3600, (abs(s) % 3600) / 60)
    }

    /// Diccionario GPS en el formato de ImageIO (valores absolutos + referencias N/S, E/W).
    static func diccionarioGPS(_ g: DatosGPS, fecha: Date) -> [CFString: Any] {
        var d: [CFString: Any] = [
            kCGImagePropertyGPSVersion: [2, 3, 0, 0],
            kCGImagePropertyGPSLatitude: abs(g.lat),
            kCGImagePropertyGPSLatitudeRef: g.lat >= 0 ? "N" : "S",
            kCGImagePropertyGPSLongitude: abs(g.lon),
            kCGImagePropertyGPSLongitudeRef: g.lon >= 0 ? "E" : "W",
            kCGImagePropertyGPSMapDatum: "WGS-84",
        ]
        if let a = g.altitud {
            d[kCGImagePropertyGPSAltitude] = abs(a)
            d[kCGImagePropertyGPSAltitudeRef] = a < 0 ? 1 : 0
        }
        if let p = g.precision, p > 0 { d[kCGImagePropertyGPSHPositioningError] = p }
        if let r = g.rumbo, r >= 0 {
            d[kCGImagePropertyGPSImgDirection] = r
            d[kCGImagePropertyGPSImgDirectionRef] = "T"
        }
        let utc = TimeZone(identifier: "UTC")!
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = utc
        f.dateFormat = "yyyy:MM:dd"
        d[kCGImagePropertyGPSDateStamp] = f.string(from: fecha)
        f.dateFormat = "HH:mm:ss"
        d[kCGImagePropertyGPSTimeStamp] = f.string(from: fecha)
        return d
    }

    /// Propiedades (EXIF, TIFF y GPS) para una imagen.
    static func propiedades(gps: DatosGPS?, fecha: Date, descripcion: String? = nil) -> [CFString: Any] {
        var exif: [CFString: Any] = [
            kCGImagePropertyExifDateTimeOriginal: fechaEXIF(fecha),
            kCGImagePropertyExifDateTimeDigitized: fechaEXIF(fecha),
        ]
        exif["OffsetTimeOriginal" as CFString] = desplazamiento(fecha)
        exif["OffsetTime" as CFString] = desplazamiento(fecha)
        var tiff: [CFString: Any] = [
            kCGImagePropertyTIFFDateTime: fechaEXIF(fecha),
            kCGImagePropertyTIFFSoftware: "Escáner Pro Max",
        ]
        if let descripcion, !descripcion.isEmpty { tiff[kCGImagePropertyTIFFImageDescription] = descripcion }
        var p: [CFString: Any] = [kCGImagePropertyExifDictionary: exif, kCGImagePropertyTIFFDictionary: tiff]
        if let gps { p[kCGImagePropertyGPSDictionary] = diccionarioGPS(gps, fecha: fecha) }
        return p
    }

    /// Añade GPS y fecha a una imagen JPEG/HEIC SIN recomprimirla (si ImageIO lo permite);
    /// si no, la vuelve a codificar a calidad 1,0. La resolución nunca cambia.
    static func conMetadatos(_ datos: Data, gps: DatosGPS?, fecha: Date, descripcion: String? = nil) -> Data {
        guard let src = CGImageSourceCreateWithData(datos as CFData, nil),
              let tipo = CGImageSourceGetType(src) else { return datos }
        let props = propiedades(gps: gps, fecha: fecha, descripcion: descripcion)

        // 1) Sin pérdidas: copiar la imagen fuente y fusionar los metadatos nuevos.
        let meta = CGImageMetadataCreateMutable()
        for (dic, valores) in props {
            guard let valores = valores as? [CFString: Any] else { continue }
            for (k, v) in valores {
                _ = CGImageMetadataSetValueMatchingImageProperty(meta, dic, k, v as AnyObject)
            }
        }
        let salida1 = NSMutableData()
        if let dest = CGImageDestinationCreateWithData(salida1 as CFMutableData, tipo, 1, nil) {
            let opciones: [CFString: Any] = [kCGImageDestinationMetadata: meta, kCGImageDestinationMergeMetadata: true]
            var error: Unmanaged<CFError>?
            if CGImageDestinationCopyImageSource(dest, src, opciones as CFDictionary, &error), salida1.length > 0,
               let copia = CGImageSourceCreateWithData(salida1 as CFData, nil),
               gps == nil || leerGPS(copia) != nil, leerFecha(copia) != nil {
                return salida1 as Data
            }
        }
        // 2) Respaldo: volver a escribir a calidad máxima con todas las propiedades originales + las nuevas.
        let salida2 = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(salida2 as CFMutableData, tipo, 1, nil) else { return datos }
        var todas = (CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any]) ?? [:]
        for (k, v) in props {
            if var viejo = todas[k] as? [CFString: Any], let nuevo = v as? [CFString: Any] {
                viejo.merge(nuevo) { _, n in n }
                todas[k] = viejo
            } else {
                todas[k] = v
            }
        }
        todas[kCGImageDestinationLossyCompressionQuality] = 1.0
        CGImageDestinationAddImageFromSource(dest, src, 0, todas as CFDictionary)
        return CGImageDestinationFinalize(dest) ? salida2 as Data : datos
    }

    /// Codifica una CGImage con metadatos (JPEG por defecto).
    static func codificar(_ img: CGImage, calidad: CGFloat, gps: DatosGPS?, fecha: Date, descripcion: String? = nil,
                          orientacion: CGImagePropertyOrientation = .up, tipo: UTType = .jpeg) -> Data? {
        let salida = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(salida as CFMutableData, tipo.identifier as CFString, 1, nil) else { return nil }
        var p = propiedades(gps: gps, fecha: fecha, descripcion: descripcion)
        p[kCGImageDestinationLossyCompressionQuality] = calidad
        p[kCGImagePropertyOrientation] = orientacion.rawValue
        CGImageDestinationAddImage(dest, img, p as CFDictionary)
        return CGImageDestinationFinalize(dest) ? salida as Data : nil
    }

    // MARK: Lectura

    static func leerGPS(_ datos: Data) -> DatosGPS? {
        guard let src = CGImageSourceCreateWithData(datos as CFData, nil) else { return nil }
        return leerGPS(src)
    }

    static func leerGPS(url: URL) -> DatosGPS? {
        guard let src = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        return leerGPS(src)
    }

    static func leerGPS(_ src: CGImageSource) -> DatosGPS? {
        guard let p = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any],
              let g = p[kCGImagePropertyGPSDictionary] as? [CFString: Any] else { return nil }
        return gpsDesdeDiccionario(g)
    }

    static func gpsDesdeDiccionario(_ g: [CFString: Any]) -> DatosGPS? {
        guard let lat = numero(g[kCGImagePropertyGPSLatitude]), let lon = numero(g[kCGImagePropertyGPSLongitude]) else { return nil }
        let s = (g[kCGImagePropertyGPSLatitudeRef] as? String)?.uppercased() == "S"
        let w = (g[kCGImagePropertyGPSLongitudeRef] as? String)?.uppercased() == "W"
        var alt = numero(g[kCGImagePropertyGPSAltitude])
        if let a = alt, numero(g[kCGImagePropertyGPSAltitudeRef]) == 1 { alt = -a }
        return DatosGPS(lat: s ? -lat : lat, lon: w ? -lon : lon, altitud: alt,
                        precision: numero(g[kCGImagePropertyGPSHPositioningError]),
                        rumbo: numero(g[kCGImagePropertyGPSImgDirection]))
    }

    /// Fecha original (DateTimeOriginal + OffsetTimeOriginal si existe).
    static func leerFecha(_ src: CGImageSource) -> Date? {
        guard let p = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any],
              let exif = p[kCGImagePropertyExifDictionary] as? [CFString: Any],
              let s = exif[kCGImagePropertyExifDateTimeOriginal] as? String else { return nil }
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        if let off = exif["OffsetTimeOriginal" as CFString] as? String {
            f.dateFormat = "yyyy:MM:dd HH:mm:ssxxx"
            if let d = f.date(from: s + off) { return d }
        }
        f.timeZone = .current
        f.dateFormat = "yyyy:MM:dd HH:mm:ss"
        return f.date(from: s)
    }

    /// Tamaño de la imagen ya orientada (intercambia ancho/alto con orientaciones 5–8).
    static func tamanoOrientado(_ src: CGImageSource) -> CGSize {
        guard let p = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any] else { return .zero }
        let w = numero(p[kCGImagePropertyPixelWidth]) ?? 0
        let h = numero(p[kCGImagePropertyPixelHeight]) ?? 0
        let o = Int(numero(p[kCGImagePropertyOrientation]) ?? 1)
        return o >= 5 && o <= 8 ? CGSize(width: h, height: w) : CGSize(width: w, height: h)
    }

    private static func numero(_ v: Any?) -> Double? {
        if let n = v as? NSNumber { return n.doubleValue }
        if let s = v as? String { return Double(s) }
        return nil
    }
}

/// Formatos de texto: coordenadas, fecha y sello.
enum GeoFormato {
    static func decimal(_ lat: Double, _ lon: Double) -> String {
        String(format: "%.6f, %.6f", lat, lon)
    }

    /// Grados, minutos y segundos: 12°02'46.1"S 77°02'34.1"W.
    static func gms(_ valor: Double, esLatitud: Bool) -> String {
        let ref = esLatitud ? (valor >= 0 ? "N" : "S") : (valor >= 0 ? "E" : "W")
        var total = (abs(valor) * 36000).rounded() // décimas de segundo
        let grados = Int(total / 36000); total -= Double(grados) * 36000
        let minutos = Int(total / 600); total -= Double(minutos) * 600
        let segundos = total / 10
        return String(format: esLatitud ? "%02d°%02d'%04.1f\"%@" : "%03d°%02d'%04.1f\"%@", grados, minutos, segundos, ref)
    }

    static func gms(_ lat: Double, _ lon: Double) -> String {
        "\(gms(lat, esLatitud: true)) \(gms(lon, esLatitud: false))"
    }

    static func fechaHora(_ d: Date) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "es_ES")
        f.dateFormat = "dd/MM/yyyy HH:mm"
        return f.string(from: d)
    }

    static func dia(_ d: Date) -> String {
        d.formatted(.dateTime.weekday(.wide).day().month(.wide).year().locale(Locale(identifier: "es_ES")))
    }

    static func diaCorto(_ d: Date) -> String {
        d.formatted(.dateTime.day().month(.abbreviated).year().locale(Locale(identifier: "es_ES")))
    }

    static func iso(_ d: Date) -> String {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime]
        return f.string(from: d)
    }

    /// Líneas del sello que se dibuja sobre la foto exportada.
    static func lineasSello(_ f: FotoGeo) -> [String] {
        var l = [fechaHora(f.fecha)]
        if f.tieneGPS, let lat = f.lat, let lon = f.lon {
            var c = "\(decimal(lat, lon))  ·  \(gms(lat, lon))"
            if let p = f.precision, p > 0 { c += "  ±\(Int(p.rounded())) m" }
            l.append(c)
        } else {
            l.append("Sin ubicación GPS")
        }
        if let d = f.direccion, !d.isEmpty { l.append(d) }
        let desc = f.descripcion.trimmingCharacters(in: .whitespacesAndNewlines)
        if !desc.isEmpty { l.append(desc) }
        return l
    }
}
