import UIKit
import ImageIO

/// Una línea del sello: texto, tamaño relativo (× unidad), negrita y nº máximo de renglones.
struct LineaSello: Equatable {
    let texto: String
    let tam: CGFloat
    var negrita = false
    var maxLineas = 1
}

/// Recursos gráficos del sello: minimapa (guardado por foto) y logos del proyecto.
struct RecursosSello {
    var mapa: CGImage?
    var logos: [CGImage] = []
    static let vacio = RecursosSello()
}

enum TipoLogo: String, CaseIterable, Identifiable {
    case obra, entidad
    var id: String { rawValue }
    var titulo: String { self == .obra ? "Logo de la obra" : "Logo de la entidad ejecutora" }
}

/// Rectángulos del sello calculados para una imagen (para pruebas y depuración).
struct DisposicionSello {
    let texto: CGRect
    let mapa: CGRect?
    let logos: CGRect?
    let unidad: CGFloat
}

/// Sello (referencia) de la foto georreferenciada, ENCIMA de la imagen y con el mismo diseño que la app Android
/// (geo/StampRenderer.kt): abajo a la izquierda el minimapa con chincheta y, junto a él, el texto blanco con contorno
/// y sombra (fecha y hora, UTM, coordenadas y lugar); los logos opcionales arriba a la derecha sobre una tarjeta
/// blanca. Todo se mide en «unidades» = 1 % del lado corto, así se ve igual en una foto pequeña que en 48 MP.
/// Si el fondo bajo el texto es claro o recargado, se pone detrás un degradado translúcido suave (contraste ≥ 4,5:1).
enum GeoSello {
    static let version = "s1"
    static let margenU: CGFloat = 2.2
    static let huecoU: CGFloat = 1.4
    static let logoU: CGFloat = 10
    static let mapaU: CGFloat = 17
    static let maxVelo: CGFloat = 0.62
    static let lumObjetivo: CGFloat = 0.16

    // MARK: Texto

    static func fechaHora(_ d: Date, zona: TimeZone = .current) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = zona
        f.dateFormat = "dd/MM/yyyy HH:mm:ss"
        let s = zona.secondsFromGMT(for: d)
        let off = String(format: "%@%02d:%02d", s < 0 ? "−" : "+", abs(s) / 3600, (abs(s) % 3600) / 60)
        return "\(f.string(from: d)) (UTC\(off))"
    }

    /// Líneas del sello: fecha y hora, UTM, coordenadas y lugar. Nada más.
    static func lineas(_ f: FotoGeo, zona: TimeZone = .current) -> [LineaSello] {
        var l = [LineaSello(texto: fechaHora(f.fecha, zona: zona), tam: 3.2, negrita: true)]
        if f.tieneGPS, let lat = f.lat, let lon = f.lon {
            l.append(LineaSello(texto: UTM.desde(lat: lat, lon: lon).lineaSello + "  WGS84", tam: 3.5, negrita: true))
            l.append(LineaSello(texto: "\(GeoFormato.decimal(lat, lon))  ·  \(GeoFormato.gms(lat, lon))", tam: 2.6))
        } else {
            l.append(LineaSello(texto: "Sin ubicación GPS", tam: 3.5, negrita: true))
        }
        if let d = f.direccion?.trimmingCharacters(in: .whitespacesAndNewlines), !d.isEmpty {
            l.append(LineaSello(texto: d, tam: 2.9, maxLineas: 2))
        }
        return l
    }

    // MARK: Archivos

    /// Carpeta del proyecto a partir del original (…/<proyecto>/fotos/<archivo>).
    static func dirProyecto(original: URL) -> URL { original.deletingLastPathComponent().deletingLastPathComponent() }
    static func urlMapa(dir: URL, foto: UUID) -> URL { dir.appending(path: "mapas").appending(path: "\(foto.uuidString).png") }
    static func urlLogo(dir: URL, tipo: TipoLogo) -> URL { dir.appending(path: "logos").appending(path: "\(tipo.rawValue).png") }
    static func carpetaSellado(dir: URL) -> URL { dir.appending(path: "sellado") }

    private static func cargarCG(_ url: URL) -> CGImage? {
        guard let src = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        return CGImageSourceCreateImageAtIndex(src, 0, nil)
    }

    static func recursos(original: URL, foto: FotoGeo) -> RecursosSello {
        let dir = dirProyecto(original: original)
        let mapa = foto.tieneGPS ? cargarCG(urlMapa(dir: dir, foto: foto.id)) : nil
        let logos = TipoLogo.allCases.compactMap { cargarCG(urlLogo(dir: dir, tipo: $0)) }
        return RecursosSello(mapa: mapa, logos: logos)
    }

    private static func marca(_ url: URL) -> String {
        guard let v = try? url.resourceValues(forKeys: [.contentModificationDateKey, .fileSizeKey]),
              let d = v.contentModificationDate else { return "-" }
        return "\(Int(d.timeIntervalSince1970 * 1000))/\(v.fileSize ?? 0)"
    }

    /// Clave de la versión sellada: cambia si cambia cualquier cosa que se ve en el sello o el recorte.
    static func clave(_ f: FotoGeo, dir: URL) -> String {
        var partes = [version, String(f.fecha.timeIntervalSince1970), TimeZone.current.identifier,
                      "\(f.recorte.x),\(f.recorte.y),\(f.recorte.ancho),\(f.recorte.alto)",
                      "\(f.lat ?? 999),\(f.lon ?? 999)", f.direccion ?? ""]
        partes.append(f.tieneGPS ? marca(urlMapa(dir: dir, foto: f.id)) : "-")
        for t in TipoLogo.allCases { partes.append(marca(urlLogo(dir: dir, tipo: t))) }
        var h: UInt64 = 0xcbf29ce484222325
        for b in partes.joined(separator: "|").utf8 { h = (h ^ UInt64(b)) &* 0x100000001b3 }
        return String(format: "%016llx", h)
    }

    /// Versión sellada para mostrar (galería y visor), en caché en disco; se regenera cuando cambia la clave.
    /// El original nunca se modifica.
    static func derivado(_ f: FotoGeo, original: URL, ladoLargo: CGFloat = 2560) -> URL? {
        let dir = dirProyecto(original: original)
        let carpeta = FileStore.dir(carpetaSellado(dir: dir))
        let destino = carpeta.appending(path: "\(f.id.uuidString)-\(clave(f, dir: dir)).jpg")
        if FileStore.fm.fileExists(atPath: destino.path) { return destino }
        let prefijo = f.id.uuidString + "-"
        for viejo in (try? FileStore.fm.contentsOfDirectory(at: carpeta, includingPropertiesForKeys: nil)) ?? []
        where viejo.lastPathComponent.hasPrefix(prefijo) {
            try? FileStore.fm.removeItem(at: viejo)
        }
        guard let img = GeoImagen.recortada(original, recorte: f.recorte, ladoLargo: ladoLargo) else { return nil }
        let sellada = dibujar(sobre: img, foto: f, recursos: recursos(original: original, foto: f)) ?? img
        guard let datos = GeoMetadata.codificar(sellada, calidad: 0.88, gps: nil, fecha: f.fecha) else { return nil }
        do { try datos.write(to: destino, options: .atomic) } catch { return nil }
        return destino
    }

    static func borrarDerivados(_ f: UUID, dir: URL) {
        let carpeta = carpetaSellado(dir: dir)
        for u in (try? FileStore.fm.contentsOfDirectory(at: carpeta, includingPropertiesForKeys: nil)) ?? []
        where u.lastPathComponent.hasPrefix(f.uuidString) {
            try? FileStore.fm.removeItem(at: u)
        }
    }

    // MARK: Contraste

    static func luminancia(_ r: CGFloat, _ g: CGFloat, _ b: CGFloat) -> CGFloat {
        func c(_ v: CGFloat) -> CGFloat { v <= 0.03928 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4) }
        return 0.2126 * c(r) + 0.7152 * c(g) + 0.0722 * c(b)
    }

    static func contraste(_ a: CGFloat, _ b: CGFloat) -> CGFloat { (max(a, b) + 0.05) / (min(a, b) + 0.05) }

    /// Luminancia del percentil 80 y desviación típica del fondo en `rect`.
    static func medirFondo(_ img: CGImage, rect: CGRect) -> (lum: CGFloat, recargado: CGFloat) {
        let r = rect.integral.intersection(CGRect(x: 0, y: 0, width: img.width, height: img.height))
        guard r.width >= 1, r.height >= 1, let recorte = img.cropping(to: r) else { return (0, 0) }
        let n = 24
        var px = [UInt8](repeating: 0, count: n * n * 4)
        guard let ctx = CGContext(data: &px, width: n, height: n, bitsPerComponent: 8, bytesPerRow: n * 4,
                                  space: CGColorSpaceCreateDeviceRGB(),
                                  bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return (0, 0) }
        ctx.interpolationQuality = .medium
        ctx.draw(recorte, in: CGRect(x: 0, y: 0, width: n, height: n))
        var lums: [CGFloat] = []
        lums.reserveCapacity(n * n)
        for i in 0..<(n * n) {
            lums.append(luminancia(CGFloat(px[i * 4]) / 255, CGFloat(px[i * 4 + 1]) / 255, CGFloat(px[i * 4 + 2]) / 255))
        }
        lums.sort()
        let p80 = lums[min(lums.count - 1, Int(CGFloat(lums.count) * 0.8))]
        let media = lums.reduce(0, +) / CGFloat(lums.count)
        let varianza = lums.reduce(0) { $0 + ($1 - media) * ($1 - media) } / CGFloat(lums.count)
        return (p80, varianza.squareRoot())
    }

    /// Opacidad del velo negro para que el fondo baje a `lumObjetivo` (como en Android).
    static func opacidadVelo(lum: CGFloat, recargado: CGFloat) -> CGFloat {
        let ef = min(1, lum + recargado * 0.5)
        let a: CGFloat = ef <= lumObjetivo ? 0 : 1 - pow(lumObjetivo / ef, 1 / 2.2)
        return min(maxVelo, max(0, a))
    }

    // MARK: Disposición y dibujo

    private struct Preparada {
        let texto: String
        let fuente: UIFont
        let ancho: CGFloat
        var alto: CGFloat { fuente.ascender - fuente.descender }
        var interlinea: CGFloat { fuente.pointSize * 0.18 }
    }

    private static func fuente(_ l: LineaSello, unidad: CGFloat) -> UIFont {
        UIFont.systemFont(ofSize: max(4, l.tam * unidad), weight: l.negrita ? .bold : .medium)
    }

    private static func ancho(_ s: String, _ f: UIFont) -> CGFloat {
        ceil((s as NSString).size(withAttributes: [.font: f]).width)
    }

    private static func cortar(_ s: String, _ f: UIFont, _ maxW: CGFloat) -> String {
        guard ancho(s, f) > maxW else { return s }
        var t = s
        while !t.isEmpty && ancho(t + "…", f) > maxW { t.removeLast() }
        return t.trimmingCharacters(in: .whitespaces) + "…"
    }

    private static func preparar(_ lineas: [LineaSello], unidad: CGFloat, maxW: CGFloat) -> [Preparada] {
        var out: [Preparada] = []
        for l in lineas {
            var f = fuente(l, unidad: unidad)
            if l.maxLineas <= 1 {
                let w = ancho(l.texto, f)
                if w > maxW { f = f.withSize(max(f.pointSize * 0.75, f.pointSize * maxW / w)) }
                let t = cortar(l.texto, f, maxW)
                out.append(Preparada(texto: t, fuente: f, ancho: ancho(t, f)))
            } else {
                var renglones: [String] = []
                var actual = ""
                let palabras = l.texto.split(separator: " ").map(String.init)
                var i = 0
                while i < palabras.count {
                    let cand = actual.isEmpty ? palabras[i] : actual + " " + palabras[i]
                    if ancho(cand, f) <= maxW || actual.isEmpty {
                        actual = cand; i += 1
                    } else {
                        renglones.append(actual); actual = ""
                        if renglones.count == l.maxLineas - 1 { break }
                    }
                }
                let resto = ([actual] + palabras[i...]).filter { !$0.isEmpty }.joined(separator: " ")
                if !resto.isEmpty { renglones.append(cortar(resto, f, maxW)) }
                for r in renglones.prefix(l.maxLineas) { out.append(Preparada(texto: r, fuente: f, ancho: ancho(r, f))) }
            }
        }
        return out
    }

    private static func tamanoLogos(_ logos: [CGImage], unidad: CGFloat, anchoFoto: CGFloat) -> CGSize? {
        guard !logos.isEmpty else { return nil }
        let aspecto = logos.reduce(CGFloat(0)) { $0 + CGFloat($1.width) / CGFloat(max(1, $1.height)) } + 0.15 * CGFloat(logos.count - 1)
        var lh = logoU * unidad
        var lw = lh * aspecto
        if lw > anchoFoto * 0.28 { lw = anchoFoto * 0.28; lh = lw / aspecto }
        return CGSize(width: max(1, lw.rounded()), height: max(1, lh.rounded()))
    }

    /// Calcula dónde va cada parte del sello.
    static func disposicion(tamano t: CGSize, foto: FotoGeo, recursos: RecursosSello) -> DisposicionSello {
        let base = min(t.width, t.height) / 100
        let u = base
        let margen = (margenU * base).rounded()
        let hueco = (huecoU * u).rounded()
        var mapa: CGSize?
        if recursos.mapa != nil && foto.tieneGPS {
            let mh = min((mapaU * base).rounded(), (t.height / 3).rounded())
            mapa = CGSize(width: min((mh * 1.3).rounded(), (t.width / 3).rounded()), height: mh)
        }
        let maxW = max(t.width * 0.25, t.width - 2 * margen - (mapa.map { $0.width + hueco } ?? 0))
        let prep = preparar(lineas(foto), unidad: u, maxW: maxW)
        let tw = ceil(prep.map(\.ancho).max() ?? 0)
        let th = (prep.reduce(CGFloat(0)) { $0 + $1.alto + $1.interlinea } - (prep.last?.interlinea ?? 0)).rounded()
        let bloque = max(th, mapa?.height ?? 0)
        let arriba = t.height - margen - bloque
        var x = margen
        var rMapa: CGRect?
        if let m = mapa {
            rMapa = CGRect(x: x, y: arriba + bloque - m.height, width: m.width, height: m.height)
            x += m.width + hueco
        }
        let rTexto = CGRect(x: x, y: arriba + bloque - th, width: tw, height: th)
        let rLogos = tamanoLogos(recursos.logos, unidad: u, anchoFoto: t.width).map {
            CGRect(x: t.width - margen - $0.width, y: margen, width: $0.width, height: $0.height)
        }
        return DisposicionSello(texto: rTexto, mapa: rMapa, logos: rLogos, unidad: u)
    }

    /// Devuelve una imagen NUEVA del mismo tamaño que `img` con el sello encima.
    static func dibujar(sobre img: CGImage, foto: FotoGeo, recursos: RecursosSello) -> CGImage? {
        let t = CGSize(width: img.width, height: img.height)
        let d = disposicion(tamano: t, foto: foto, recursos: recursos)
        let u = d.unidad
        let base = min(t.width, t.height) / 100
        let margen = (margenU * base).rounded()
        let hueco = (huecoU * u).rounded()
        let maxW = max(t.width * 0.25, t.width - 2 * margen - (d.mapa.map { $0.width + hueco } ?? 0))
        let prep = preparar(lineas(foto), unidad: u, maxW: maxW)

        let pad = (1.2 * u).rounded()
        let rVelo = d.texto.insetBy(dx: -pad, dy: -pad).intersection(CGRect(origin: .zero, size: t))
        let fondo = medirFondo(img, rect: rVelo)
        let velo = opacidadVelo(lum: fondo.lum, recargado: fondo.recargado)
        let fuerte = velo > 0 || fondo.recargado > 0.12 || fondo.lum > 0.3

        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 1
        formato.opaque = true
        let salida = UIGraphicsImageRenderer(size: t, format: formato).image { r in
            let ctx = r.cgContext
            UIImage(cgImage: img).draw(in: CGRect(origin: .zero, size: t))

            if velo > 0 {
                let capas = 14
                let difuso = 2.4 * u
                let a1 = 1 - pow(1 - velo, 1 / CGFloat(capas))
                UIColor(white: 0, alpha: a1).setFill()
                for i in 0..<capas {
                    let crece = difuso * (1 - CGFloat(i) / CGFloat(capas - 1))
                    UIBezierPath(roundedRect: rVelo.insetBy(dx: -crece, dy: -crece), cornerRadius: u * 1.5 + crece).fill()
                }
            }

            if let rm = d.mapa, let mapa = recursos.mapa {
                let radio = 1.2 * u
                UIColor(white: 0, alpha: 0.35).setFill()
                UIBezierPath(roundedRect: rm.offsetBy(dx: 0, dy: 0.25 * u), cornerRadius: radio).fill()
                ctx.saveGState()
                UIBezierPath(roundedRect: rm, cornerRadius: radio).addClip()
                UIImage(cgImage: mapa).draw(in: GeoSello.llenar(CGSize(width: mapa.width, height: mapa.height), en: rm))
                ctx.restoreGState()
                let grosor = max(1, 0.22 * u)
                UIColor(white: 1, alpha: 0.9).setStroke()
                let borde = UIBezierPath(roundedRect: rm.insetBy(dx: grosor / 2, dy: grosor / 2), cornerRadius: radio)
                borde.lineWidth = grosor
                borde.stroke()
            }

            if let rl = d.logos, !recursos.logos.isEmpty {
                let p = 0.6 * u
                UIColor(white: 1, alpha: 0.85).setFill()
                UIBezierPath(roundedRect: rl.insetBy(dx: -p, dy: -p), cornerRadius: u).fill()
                let total = recursos.logos.reduce(CGFloat(0)) { $0 + CGFloat($1.width) / CGFloat(max(1, $1.height)) }
                    + 0.15 * CGFloat(recursos.logos.count - 1)
                let hh = min(rl.height, rl.width / total)
                var x = rl.minX + (rl.width - hh * total) / 2
                let y = rl.minY + (rl.height - hh) / 2
                for l in recursos.logos {
                    let lw = hh * CGFloat(l.width) / CGFloat(max(1, l.height))
                    UIImage(cgImage: l).draw(in: CGRect(x: x, y: y, width: lw, height: hh))
                    x += lw + 0.15 * hh
                }
            }

            var y = d.texto.minY
            for l in prep {
                let sombra = NSShadow()
                sombra.shadowColor = UIColor(white: 0, alpha: 0.6)
                sombra.shadowBlurRadius = max(1, l.fuente.pointSize * 0.12)
                sombra.shadowOffset = CGSize(width: 0, height: l.fuente.pointSize * 0.04)
                let punto = CGPoint(x: d.texto.minX, y: y)
                let contorno: [NSAttributedString.Key: Any] = [
                    .font: l.fuente, .strokeWidth: fuerte ? 17 : 11,
                    .strokeColor: UIColor(white: 0, alpha: fuerte ? 0.9 : 0.65), .shadow: sombra,
                ]
                (l.texto as NSString).draw(at: punto, withAttributes: contorno)
                (l.texto as NSString).draw(at: punto, withAttributes: [.font: l.fuente, .foregroundColor: UIColor.white])
                y += l.alto + l.interlinea
            }
        }
        return salida.cgImage
    }

    static func llenar(_ tam: CGSize, en marco: CGRect) -> CGRect {
        guard tam.width > 0, tam.height > 0 else { return marco }
        let e = max(marco.width / tam.width, marco.height / tam.height)
        let w = tam.width * e, h = tam.height * e
        return CGRect(x: marco.midX - w / 2, y: marco.midY - h / 2, width: w, height: h)
    }

    // MARK: Minimapa

    /// Dibuja la chincheta (y la dirección de la cámara si se conoce) sobre un mapa ya renderizado.
    static func dibujarChincheta(en punto: CGPoint, escala: CGFloat, rumbo: Double?) {
        let r = 7 * escala
        if let rumbo {
            let ang = CGFloat(rumbo) * .pi / 180
            let cono = UIBezierPath()
            cono.move(to: punto)
            cono.addArc(withCenter: punto, radius: r * 3.2, startAngle: ang - .pi / 2 - 0.45, endAngle: ang - .pi / 2 + 0.45, clockwise: true)
            cono.close()
            UIColor(red: 0.9, green: 0.15, blue: 0.15, alpha: 0.28).setFill()
            cono.fill()
        }
        let c = UIBezierPath(ovalIn: CGRect(x: punto.x - r, y: punto.y - r, width: 2 * r, height: 2 * r))
        UIColor(red: 0.9, green: 0.15, blue: 0.15, alpha: 1).setFill()
        c.fill()
        UIColor.white.setStroke()
        c.lineWidth = 2.5 * escala
        c.stroke()
    }

    /// Minimapa sintético (solo modo demo y pruebas): calles, manzana verde y chincheta. Nunca datos reales.
    static func mapaSintetico(semilla: Int, rumbo: Double?) -> Data? {
        let t = CGSize(width: 520, height: 400)
        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 1
        formato.opaque = true
        return UIGraphicsImageRenderer(size: t, format: formato).pngData { r in
            UIColor(red: 0.96, green: 0.94, blue: 0.89, alpha: 1).setFill()
            r.fill(CGRect(origin: .zero, size: t))
            UIColor(red: 0.75, green: 0.88, blue: 0.62, alpha: 1).setFill()
            r.fill(CGRect(x: 40 + CGFloat(semilla % 5) * 30, y: 40, width: 140, height: 100))
            UIColor(red: 0.62, green: 0.80, blue: 0.95, alpha: 1).setStroke()
            let rio = UIBezierPath()
            rio.move(to: CGPoint(x: 0, y: 340))
            rio.addCurve(to: CGPoint(x: 520, y: 300), controlPoint1: CGPoint(x: 180, y: 260), controlPoint2: CGPoint(x: 340, y: 390))
            rio.lineWidth = 22
            rio.stroke()
            UIColor.white.setStroke()
            for i in 0..<4 {
                let v = UIBezierPath()
                let x = CGFloat(70 + i * 130 + (semilla * 17) % 40)
                v.move(to: CGPoint(x: x, y: 0)); v.addLine(to: CGPoint(x: x - 60, y: 400))
                v.lineWidth = i == 1 ? 26 : 14
                v.stroke()
                let h = UIBezierPath()
                let y = CGFloat(60 + i * 100)
                h.move(to: CGPoint(x: 0, y: y)); h.addLine(to: CGPoint(x: 520, y: y + 30))
                h.lineWidth = i == 2 ? 24 : 12
                h.stroke()
            }
            dibujarChincheta(en: CGPoint(x: t.width / 2, y: t.height / 2), escala: 3.2, rumbo: rumbo)
        }
    }

    /// Logo sintético para el modo demo (forma + letras; ninguna marca real).
    static func logoSintetico(_ letras: String, color: UIColor, circular: Bool) -> Data? {
        let t = CGSize(width: circular ? 300 : 420, height: 300)
        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 1
        formato.opaque = false
        return UIGraphicsImageRenderer(size: t, format: formato).pngData { _ in
            color.setFill()
            let forma = circular ? UIBezierPath(ovalIn: CGRect(origin: .zero, size: t).insetBy(dx: 10, dy: 10))
                : UIBezierPath(roundedRect: CGRect(origin: .zero, size: t).insetBy(dx: 10, dy: 10), cornerRadius: 50)
            forma.fill()
            let attrs: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 130, weight: .heavy), .foregroundColor: UIColor.white]
            let s = (letras as NSString).size(withAttributes: attrs)
            (letras as NSString).draw(at: CGPoint(x: (t.width - s.width) / 2, y: (t.height - s.height) / 2), withAttributes: attrs)
        }
    }
}
