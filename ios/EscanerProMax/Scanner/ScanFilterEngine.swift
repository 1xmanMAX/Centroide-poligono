import UIKit
import CoreImage
import CoreImage.CIFilterBuiltins
import ImageIO

extension ScanFilter {
    var icono: String {
        switch self {
        case .original: "photo"
        case .auto: "wand.and.stars"
        case .documento: "doc.text"
        case .byn: "circle.lefthalf.filled"
        case .grises: "square.fill.on.square"
        case .color: "paintpalette"
        case .sinSombras: "sun.max"
        case .tinta: "pencil.tip"
        case .ahorro: "drop"
        case .pizarra: "rectangle.on.rectangle"
        case .recibo: "receipt"
        case .foto: "camera"
        }
    }

    var descripcion: String {
        switch self {
        case .original: "Sin cambios"
        case .auto: "Mejora automática de iOS"
        case .documento: "Fondo blanco y texto nítido, conserva el color"
        case .byn: "Blanco y negro puro (umbral Otsu)"
        case .grises: "Escala de grises limpia"
        case .color: "Colores intensos para folletos y dibujos"
        case .sinSombras: "Elimina sombras y manchas de luz"
        case .tinta: "Oscurece los trazos de bolígrafo azul y negro"
        case .ahorro: "Fondo blanco puro y trazos grises: gasta menos tinta"
        case .pizarra: "Pizarras y notas adhesivas"
        case .recibo: "Recupera tickets de papel térmico desvaído"
        case .foto: "Fotos: viveza suave y nitidez"
        }
    }
}

/// Procesado de imagen con Core Image. Todas las funciones conservan el tamaño (extent) de la entrada.
enum ScanFilterEngine {
    static let contexto = CIContext(options: [.cacheIntermediates: false])

    // MARK: Geometría

    /// Corrige perspectiva con el cuadrilátero normalizado (origen arriba-izquierda) y deja el origen en (0,0).
    static func recortar(_ img: CIImage, _ q: Cuadrilatero?) -> CIImage {
        guard let q, !q.esCompleto else { return img }
        let e = img.extent
        func pt(_ p: PuntoN) -> CGPoint {
            CGPoint(x: e.minX + CGFloat(p.x) * e.width, y: e.minY + (1 - CGFloat(p.y)) * e.height)
        }
        let f = CIFilter.perspectiveCorrection()
        f.inputImage = img
        f.topLeft = pt(q.supIzq)
        f.topRight = pt(q.supDer)
        f.bottomRight = pt(q.infDer)
        f.bottomLeft = pt(q.infIzq)
        f.crop = true
        guard let out = f.outputImage, out.extent.width >= 2, out.extent.height >= 2, out.extent.width.isFinite else { return img }
        return alOrigen(out)
    }

    /// Rotación en sentido horario (múltiplos de 90°).
    static func rotar(_ img: CIImage, _ grados: Int) -> CIImage {
        let o: CGImagePropertyOrientation
        switch ((grados % 360) + 360) % 360 {
        case 90: o = .right
        case 180: o = .down
        case 270: o = .left
        default: return img
        }
        return alOrigen(img.oriented(o))
    }

    static func escalar(_ img: CIImage, maxLado: CGFloat?) -> CIImage {
        guard let maxLado else { return img }
        let lado = max(img.extent.width, img.extent.height)
        guard lado > maxLado, lado > 0 else { return img }
        let s = maxLado / lado
        let f = CIFilter.lanczosScaleTransform()
        f.inputImage = img
        f.scale = Float(s)
        f.aspectRatio = 1
        return alOrigen(f.outputImage ?? img.transformed(by: CGAffineTransform(scaleX: s, y: s)))
    }

    static func alOrigen(_ img: CIImage) -> CIImage {
        let e = img.extent
        let r = img.transformed(by: CGAffineTransform(translationX: -e.minX, y: -e.minY))
        return r.cropped(to: CGRect(x: 0, y: 0, width: e.width.rounded(), height: e.height.rounded()))
    }

    // MARK: Filtros

    static func aplicar(_ filtro: ScanFilter, a img: CIImage) -> CIImage {
        let e = img.extent
        let out: CIImage
        switch filtro {
        case .original:
            return img
        case .auto:
            let f = CIFilter.documentEnhancer()
            f.inputImage = img
            f.amount = 1
            out = f.outputImage ?? documento(img)
        case .documento:
            out = documento(img)
        case .byn:
            let f = CIFilter.colorThresholdOtsu()
            f.inputImage = controles(normalizarFondo(img), saturacion: 0, contraste: 1.1)
            out = f.outputImage ?? controles(normalizarFondo(img), saturacion: 0, contraste: 2)
        case .grises:
            out = controles(normalizarFondo(img), saturacion: 0, contraste: 1.15)
        case .color:
            let v = CIFilter.vibrance()
            v.inputImage = img
            v.amount = 0.6
            out = controles(v.outputImage ?? img, saturacion: 1.3, contraste: 1.12)
        case .sinSombras:
            out = normalizarFondo(img)
        case .tinta:
            out = controles(gamma(normalizarFondo(img), 1.8), saturacion: 1.45, contraste: 1.08)
        case .ahorro:
            let mono = controles(normalizarFondo(img), saturacion: 0, contraste: 1)
            let t = CIFilter.toneCurve()
            t.inputImage = mono
            t.point0 = CGPoint(x: 0, y: 0.28)
            t.point1 = CGPoint(x: 0.3, y: 0.38)
            t.point2 = CGPoint(x: 0.6, y: 0.72)
            t.point3 = CGPoint(x: 0.82, y: 1)
            t.point4 = CGPoint(x: 1, y: 1)
            out = t.outputImage ?? mono
        case .pizarra:
            out = enfocar(controles(normalizarFondo(img), saturacion: 1.6, contraste: 1.25), 0.5)
        case .recibo:
            let base = normalizarFondo(controles(img, saturacion: 0, contraste: 1))
            out = enfocar(controles(gamma(base, 1.9), saturacion: 0, contraste: 1.35), 0.6)
        case .foto:
            let v = CIFilter.vibrance()
            v.inputImage = img
            v.amount = 0.35
            out = controles(enfocar(v.outputImage ?? img, 0.25), saturacion: 1, contraste: 1.04)
        }
        return out.cropped(to: e)
    }

    /// Brillo (-1…1) y contraste (0,5…1,8) del usuario.
    static func ajustar(_ img: CIImage, brillo: Double, contraste: Double) -> CIImage {
        guard abs(brillo) > 0.001 || abs(contraste - 1) > 0.001 else { return img }
        let f = CIFilter.colorControls()
        f.inputImage = img
        f.brightness = Float(brillo * 0.35)
        f.contrast = Float(contraste)
        f.saturation = 1
        return (f.outputImage ?? img).cropped(to: img.extent)
    }

    /// Normalización del fondo: estima la iluminación del papel (máximo morfológico + desenfoque a baja resolución)
    /// y divide la imagen por ella. Quita sombras y deja el papel blanco sin tocar el texto.
    static func normalizarFondo(_ img: CIImage) -> CIImage {
        let e = img.extent
        let lado = max(e.width, e.height)
        guard lado > 8 else { return img }
        let s = min(1, 256 / lado)
        let peq = img.transformed(by: CGAffineTransform(scaleX: s, y: s))
        let m = CIFilter.morphologyMaximum()
        m.inputImage = peq.clampedToExtent()
        m.radius = 5
        let b = CIFilter.gaussianBlur()
        b.inputImage = m.outputImage
        b.radius = 7
        guard let fondoPeq = b.outputImage else { return img }
        let fondo = fondoPeq.transformed(by: CGAffineTransform(scaleX: 1 / s, y: 1 / s)).cropped(to: e)
        // CIDivideBlendMode = fondo(background) / entrada(input): imagen / iluminación.
        let d = CIFilter.divideBlendMode()
        d.inputImage = fondo
        d.backgroundImage = img
        guard let div = d.outputImage else { return img }
        return div.applyingFilter("CIColorClamp").cropped(to: e)
    }

    static func documento(_ img: CIImage) -> CIImage {
        enfocar(controles(normalizarFondo(img), saturacion: 1.05, contraste: 1.2, brillo: 0.02), 0.4)
    }

    static func controles(_ img: CIImage, saturacion: Float, contraste: Float, brillo: Float = 0) -> CIImage {
        let f = CIFilter.colorControls()
        f.inputImage = img
        f.saturation = saturacion
        f.contrast = contraste
        f.brightness = brillo
        return f.outputImage ?? img
    }

    static func gamma(_ img: CIImage, _ p: Float) -> CIImage {
        let f = CIFilter.gammaAdjust()
        f.inputImage = img
        f.power = p
        return f.outputImage ?? img
    }

    static func enfocar(_ img: CIImage, _ nitidez: Float) -> CIImage {
        let f = CIFilter.sharpenLuminance()
        f.inputImage = img
        f.sharpness = nitidez
        return (f.outputImage ?? img).cropped(to: img.extent)
    }

    /// Pipeline completo sobre un CIImage (sin anotaciones): recorte → rotación → filtro → ajustes.
    static func procesar(_ base: CIImage, pagina p: Pagina, filtro: ScanFilter? = nil) -> CIImage {
        var ci = recortar(base, p.recorte)
        ci = rotar(ci, p.rotacion)
        ci = aplicar(filtro ?? p.filtro, a: ci)
        return ajustar(ci, brillo: p.brillo, contraste: p.contraste)
    }

    static func uiImage(_ ci: CIImage) -> UIImage? {
        let r = ci.extent.integral
        guard r.width > 0, r.height > 0, r.width.isFinite,
              let cg = contexto.createCGImage(ci, from: r) else { return nil }
        return UIImage(cgImage: cg)
    }

    static func cargar(_ url: URL) -> CIImage? {
        CIImage(contentsOf: url, options: [.applyOrientationProperty: true]).map(alOrigen)
    }
}

// MARK: - Render con caché

/// Renderiza el resultado de una página a partir del original (edición no destructiva) con caché en disco y memoria.
enum ScanRender {
    private static let memoria: NSCache<NSString, UIImage> = {
        let c = NSCache<NSString, UIImage>()
        c.totalCostLimit = 160 * 1024 * 1024
        return c
    }()

    static func vaciarMemoria() { memoria.removeAllObjects() }

    /// Un único tamaño para miniaturas (rejilla, tira, exportar): se renderiza una vez y se reutiliza.
    static let ladoMiniatura: CGFloat = 420
    /// Tamaño de la página grande en revisión.
    static let ladoGrande: CGFloat = 1800

    /// Imagen ya renderizada en memoria o en disco, sin renderizar (para mostrar algo al instante).
    static func enCache(pagina p: Pagina, carpeta: URL, maxLado: CGFloat?) -> UIImage? {
        let url = urlCache(p, carpeta: carpeta, maxLado: maxLado)
        if let m = memoria.object(forKey: url.path as NSString) { return m }
        guard let data = try? Data(contentsOf: url) else { return nil }
        return UIImage(data: data)
    }

    /// Tamaño en píxeles del original sin decodificarlo.
    static func tamanoOriginal(_ url: URL) -> CGSize? {
        guard let src = CGImageSourceCreateWithURL(url as CFURL, nil),
              let props = CGImageSourceCopyPropertiesAtIndex(src, 0, nil) as? [CFString: Any],
              let w = props[kCGImagePropertyPixelWidth] as? Int, let h = props[kCGImagePropertyPixelHeight] as? Int else { return nil }
        return CGSize(width: w, height: h)
    }

    /// Clave estable de los parámetros que afectan al resultado (FNV-1a de 64 bits).
    static func clave(_ p: Pagina) -> String {
        var partes = [p.archivo, p.filtro.rawValue, "\(p.rotacion)", String(format: "%.3f|%.3f", p.brillo, p.contraste)]
        if let q = p.recorte { partes.append(q.puntos.map { String(format: "%.4f,%.4f", $0.x, $0.y) }.joined(separator: ";")) }
        partes.append(p.capa ?? "-")
        partes.append(p.firmas.map { "\($0.archivo)@\(String(format: "%.4f,%.4f,%.4f", $0.centroX, $0.centroY, $0.ancho))" }.joined(separator: ";"))
        var h: UInt64 = 0xcbf29ce484222325
        for b in partes.joined(separator: "|").utf8 { h = (h ^ UInt64(b)) &* 0x100000001b3 }
        return String(h, radix: 16)
    }

    static func carpetaCache(_ carpeta: URL) -> URL { FileStore.dir(carpeta.appending(path: "cache")) }

    static func urlCache(_ p: Pagina, carpeta: URL, maxLado: CGFloat?) -> URL {
        let t = maxLado.map { "\(Int($0))" } ?? "full"
        return carpetaCache(carpeta).appending(path: "\(p.id.uuidString)-\(clave(p))-\(t).jpg")
    }

    /// Borra las versiones en caché de una página salvo la clave indicada.
    static func limpiarCache(de id: UUID, en carpeta: URL, salvo clave: String?) {
        let dir = carpetaCache(carpeta)
        guard let fs = try? FileStore.fm.contentsOfDirectory(atPath: dir.path) else { return }
        for f in fs where f.hasPrefix(id.uuidString) && (clave == nil || !f.contains(clave!)) {
            try? FileStore.fm.removeItem(at: dir.appending(path: f))
        }
    }

    /// Síncrono (llámalo fuera del hilo principal).
    static func imagen(pagina p: Pagina, carpeta: URL, maxLado: CGFloat?) -> UIImage? {
        let url = urlCache(p, carpeta: carpeta, maxLado: maxLado)
        let k = url.path as NSString
        if let m = memoria.object(forKey: k) { return m }
        if let data = try? Data(contentsOf: url), let img = UIImage(data: data) {
            memoria.setObject(img, forKey: k, cost: coste(img))
            return img
        }
        guard let base = ScanFilterEngine.cargar(carpeta.appending(path: p.archivo)) else { return nil }
        guard let img = renderizar(base: base, pagina: p, carpeta: carpeta, maxLado: maxLado) else { return nil }
        limpiarCache(de: p.id, en: carpeta, salvo: clave(p))
        if let data = img.jpegData(compressionQuality: maxLado == nil ? 0.95 : 0.85) {
            try? data.write(to: url, options: .atomic)
        }
        memoria.setObject(img, forKey: k, cost: coste(img))
        return img
    }

    static func imagenAsync(pagina p: Pagina, carpeta: URL, maxLado: CGFloat?) async -> UIImage? {
        await Task.detached(priority: .userInitiated) { imagen(pagina: p, carpeta: carpeta, maxLado: maxLado) }.value
    }

    /// Renderiza sin caché a partir de un original ya cargado. Incluye anotaciones y firmas si `superponer`.
    static func renderizar(base: CIImage, pagina p: Pagina, carpeta: URL, maxLado: CGFloat?, superponer: Bool = true) -> UIImage? {
        let escalado = ScanFilterEngine.escalar(base, maxLado: maxLado.map { $0 * 1.15 })
        var ci = ScanFilterEngine.procesar(escalado, pagina: p)
        ci = ScanFilterEngine.escalar(ci, maxLado: maxLado)
        guard let img = ScanFilterEngine.uiImage(ci) else { return nil }
        guard superponer, p.capa != nil || !p.firmas.isEmpty else { return img }
        return superponerCapas(img, pagina: p, carpeta: carpeta)
    }

    static func superponerCapas(_ img: UIImage, pagina p: Pagina, carpeta: URL, incluirCapa: Bool = true) -> UIImage {
        let f = UIGraphicsImageRendererFormat()
        f.scale = 1
        f.opaque = true
        let tam = img.size
        return UIGraphicsImageRenderer(size: tam, format: f).image { _ in
            img.draw(at: .zero)
            if incluirCapa, let capa = p.capa, let c = UIImage(contentsOfFile: carpeta.appending(path: capa).path) {
                c.draw(in: CGRect(origin: .zero, size: tam))
            }
            for firma in p.firmas {
                guard let fi = UIImage(contentsOfFile: carpeta.appending(path: firma.archivo).path),
                      fi.size.width > 0 else { continue }
                let w = CGFloat(firma.ancho) * tam.width
                let h = w * fi.size.height / fi.size.width
                fi.draw(in: CGRect(x: CGFloat(firma.centroX) * tam.width - w / 2,
                                   y: CGFloat(firma.centroY) * tam.height - h / 2, width: w, height: h))
            }
        }
    }

    private static func coste(_ img: UIImage) -> Int { Int(img.size.width * img.size.height * img.scale * img.scale * 4) }
}
