import UIKit
import PDFKit
import CoreText

enum TamanoPagina: String, CaseIterable, Identifiable {
    case original, a4, carta
    var id: String { rawValue }
    var nombre: String {
        switch self {
        case .original: "Original"
        case .a4: "A4"
        case .carta: "Carta"
        }
    }
    /// Tamaño vertical en puntos (72 ppp).
    var puntos: CGSize? {
        switch self {
        case .original: nil
        case .a4: CGSize(width: 595.28, height: 841.89)
        case .carta: CGSize(width: 612, height: 792)
        }
    }
}

/// Las mismas tres calidades que `Pref.calidadPDF` (0, 1, 2).
enum CalidadPDF: Int, CaseIterable, Identifiable {
    case pequeno = 0, equilibrado = 1, maxima = 2
    var id: Int { rawValue }
    var nombre: String {
        switch self {
        case .pequeno: "Pequeño"
        case .equilibrado: "Equilibrado"
        case .maxima: "Máxima"
        }
    }
    var detalle: String {
        switch self {
        case .pequeno: "Ideal para correo y WhatsApp"
        case .equilibrado: "Buena lectura y tamaño contenido"
        case .maxima: "Resolución completa"
        }
    }
    /// Lado largo máximo en píxeles (nil = sin reducir) y calidad JPEG.
    var ladoMax: CGFloat? {
        switch self {
        case .pequeno: 1240
        case .equilibrado: 2000
        case .maxima: nil
        }
    }
    var jpeg: CGFloat {
        switch self {
        case .pequeno: 0.5
        case .equilibrado: 0.72
        case .maxima: 0.92
        }
    }
    static var porDefecto: CalidadPDF {
        CalidadPDF(rawValue: UserDefaults.standard.object(forKey: Pref.calidadPDF) as? Int ?? 1) ?? .equilibrado
    }
}

enum FormatoExport: String, CaseIterable, Identifiable {
    case pdf, jpg, png, txt
    var id: String { rawValue }
    var nombre: String { rawValue.uppercased() }
    var icono: String {
        switch self {
        case .pdf: "doc.richtext"
        case .jpg: "photo"
        case .png: "photo.on.rectangle"
        case .txt: "text.alignleft"
        }
    }
}

/// Cómo se escribe la capa de texto invisible del OCR.
enum MetodoTextoPDF {
    case glifos         // CGContext.showGlyphs en modo .invisible (por defecto)
    case coreText       // CTLineDraw con modo .invisible
    case transparente   // NSAttributedString con color transparente
}

struct OpcionesPDF {
    var tamano: TamanoPagina = .original
    var calidad: CalidadPDF = .equilibrado
    var textoBuscable = true
    var contrasena: String?
    var metodoTexto: MetodoTextoPDF = .glifos
}

/// Una página lista para el PDF: imagen ya renderizada y líneas OCR (normalizadas sobre esa imagen).
struct PaginaPDF {
    var imagen: UIImage
    var lineas: [LineaOCR] = []
}

enum ScanPDF {
    /// Rectángulo de página en puntos. Original: proporción de la imagen con el lado largo de un A4.
    /// A4/Carta: en horizontal si la imagen es apaisada.
    static func rectPagina(_ t: TamanoPagina, imagen: CGSize) -> CGRect {
        guard let p = t.puntos else { return PDFBuilder.paginaPara(imagen) }
        let apaisada = imagen.width > imagen.height
        return CGRect(origin: .zero, size: apaisada ? CGSize(width: p.height, height: p.width) : p)
    }

    /// Dónde se dibuja la imagen dentro de la página (encajada y centrada).
    static func rectImagen(pagina: CGRect, imagen: CGSize, tamano: TamanoPagina) -> CGRect {
        if tamano == .original || imagen.width <= 0 || imagen.height <= 0 { return pagina }
        let s = min(pagina.width / imagen.width, pagina.height / imagen.height)
        let w = imagen.width * s, h = imagen.height * s
        return CGRect(x: pagina.midX - w / 2, y: pagina.midY - h / 2, width: w, height: h)
    }

    /// Reduce la imagen y la convierte en un CGImage respaldado por JPEG (el PDF lo incrusta tal cual, DCT).
    static func imagenJPEG(_ img: UIImage, calidad: CalidadPDF) -> (CGImage, Int)? {
        let reducida = reducir(img, ladoMax: calidad.ladoMax)
        guard let data = reducida.jpegData(compressionQuality: calidad.jpeg),
              let prov = CGDataProvider(data: data as CFData),
              let cg = CGImage(jpegDataProviderSource: prov, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
        else { return nil }
        return (cg, data.count)
    }

    static func reducir(_ img: UIImage, ladoMax: CGFloat?) -> UIImage {
        let px = CGSize(width: img.size.width * img.scale, height: img.size.height * img.scale)
        guard let ladoMax, max(px.width, px.height) > ladoMax else { return img }
        let s = ladoMax / max(px.width, px.height)
        let tam = CGSize(width: (px.width * s).rounded(), height: (px.height * s).rounded())
        let f = UIGraphicsImageRendererFormat()
        f.scale = 1
        f.opaque = true
        return UIGraphicsImageRenderer(size: tam, format: f).image { _ in img.draw(in: CGRect(origin: .zero, size: tam)) }
    }

    /// Crea el PDF en `destino`. Si hay contraseña se cifra con PDFKit (usuario y propietario).
    static func crear(paginas: [PaginaPDF], opciones o: OpcionesPDF, destino: URL, titulo: String = "Documento") throws {
        let formato = UIGraphicsPDFRendererFormat()
        formato.documentInfo = [kCGPDFContextCreator as String: "Escáner Pro Max",
                                kCGPDFContextTitle as String: titulo]
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 842), format: formato)
        let cifrar = !(o.contrasena ?? "").isEmpty
        let salida = cifrar ? FileStore.temporal.appending(path: "\(UUID().uuidString).pdf") : destino
        try? FileStore.fm.removeItem(at: salida)
        try renderer.writePDF(to: salida) { ctx in
            for p in paginas {
                let px = CGSize(width: p.imagen.size.width * p.imagen.scale, height: p.imagen.size.height * p.imagen.scale)
                let pagina = rectPagina(o.tamano, imagen: px)
                ctx.beginPage(withBounds: pagina, pageInfo: [:])
                let r = rectImagen(pagina: pagina, imagen: px, tamano: o.tamano)
                if let j = imagenJPEG(p.imagen, calidad: o.calidad) {
                    UIImage(cgImage: j.0).draw(in: r)
                } else {
                    p.imagen.draw(in: r)
                }
                if o.textoBuscable, !p.lineas.isEmpty {
                    textoInvisible(p.lineas, en: r, ctx: ctx.cgContext, metodo: o.metodoTexto)
                }
            }
        }
        if cifrar, let pw = o.contrasena {
            defer { try? FileStore.fm.removeItem(at: salida) }
            guard let doc = PDFDocument(url: salida) else { throw CocoaError(.fileWriteUnknown) }
            try? FileStore.fm.removeItem(at: destino)
            let ok = doc.write(to: destino, withOptions: [.userPasswordOption: pw, .ownerPasswordOption: pw])
            if !ok { throw CocoaError(.fileWriteUnknown) }
        }
    }

    /// Escribe el texto del OCR sobre la imagen sin que se vea: el PDF se puede buscar, seleccionar y copiar.
    static func textoInvisible(_ lineas: [LineaOCR], en r: CGRect, ctx: CGContext, metodo: MetodoTextoPDF) {
        for l in lineas {
            let texto = l.texto.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !texto.isEmpty else { continue }
            let caja = CGRect(x: r.minX + CGFloat(l.x) * r.width, y: r.minY + CGFloat(l.y) * r.height,
                              width: max(1, CGFloat(l.w) * r.width), height: max(1, CGFloat(l.h) * r.height))
            let tam = max(2, caja.height * 0.82)
            let fuente = CTFontCreateWithName("Helvetica" as CFString, tam, nil)
            let base = CGPoint(x: caja.minX, y: caja.maxY - caja.height * 0.18)
            ctx.saveGState()
            switch metodo {
            case .glifos:
                let chars = Array(texto.utf16)
                var glifos = [CGGlyph](repeating: 0, count: chars.count)
                _ = CTFontGetGlyphsForCharacters(fuente, chars, &glifos, chars.count)
                var avances = [CGSize](repeating: .zero, count: glifos.count)
                let ancho = CTFontGetAdvancesForGlyphs(fuente, .horizontal, glifos, &avances, glifos.count)
                let k = ancho > 0 ? caja.width / CGFloat(ancho) : 1
                var x: CGFloat = 0
                var pos: [CGPoint] = []
                for a in avances { pos.append(CGPoint(x: x, y: 0)); x += a.width }
                ctx.setFont(CTFontCopyGraphicsFont(fuente, nil))
                ctx.setFontSize(tam)
                ctx.setTextDrawingMode(.invisible)
                ctx.textMatrix = CGAffineTransform(scaleX: k, y: -1)
                ctx.textPosition = base
                ctx.showGlyphs(glifos, at: pos)
            case .coreText:
                let attr = NSAttributedString(string: texto, attributes: [NSAttributedString.Key(kCTFontAttributeName as String): fuente])
                let linea = CTLineCreateWithAttributedString(attr)
                let ancho = CTLineGetTypographicBounds(linea, nil, nil, nil)
                let k = ancho > 0 ? caja.width / CGFloat(ancho) : 1
                ctx.setTextDrawingMode(.invisible)
                ctx.textMatrix = CGAffineTransform(scaleX: k, y: -1)
                ctx.textPosition = base
                CTLineDraw(linea, ctx)
            case .transparente:
                let fuenteUI = UIFont(name: "Helvetica", size: tam) ?? .systemFont(ofSize: tam)
                let attr = NSAttributedString(string: texto, attributes: [.font: fuenteUI, .foregroundColor: UIColor.clear])
                let w = attr.size().width
                let k = w > 0 ? caja.width / w : 1
                ctx.translateBy(x: caja.minX, y: caja.minY)
                ctx.scaleBy(x: k, y: 1)
                attr.draw(at: .zero)
            }
            ctx.restoreGState()
        }
    }
}

/// Exportación de documentos completos (renderiza cada página con la calidad pedida).
enum ScanExport {
    static func nombreArchivo(_ doc: Documento) -> String { FileStore.nombreSeguro(doc.nombre) }

    static func carpetaSalida() -> URL {
        FileStore.dir(FileStore.temporal.appending(path: "export-\(UUID().uuidString.prefix(8))"))
    }

    static func paginasPDF(_ doc: Documento, carpeta: URL, calidad: CalidadPDF) async -> [PaginaPDF] {
        await Task.detached(priority: .userInitiated) {
            doc.paginas.compactMap { p in
                ScanRender.imagen(pagina: p, carpeta: carpeta, maxLado: calidad.ladoMax).map { PaginaPDF(imagen: $0, lineas: p.lineasOCR) }
            }
        }.value
    }

    static func pdf(_ doc: Documento, carpeta: URL, opciones: OpcionesPDF) async throws -> URL {
        let paginas = await paginasPDF(doc, carpeta: carpeta, calidad: opciones.calidad)
        let destino = carpetaSalida().appending(path: "\(nombreArchivo(doc)).pdf")
        try await Task.detached(priority: .userInitiated) {
            try ScanPDF.crear(paginas: paginas, opciones: opciones, destino: destino, titulo: doc.nombre)
        }.value
        return destino
    }

    static func imagenes(_ doc: Documento, carpeta: URL, png: Bool, calidad: CalidadPDF) async throws -> [URL] {
        let dir = carpetaSalida()
        let base = nombreArchivo(doc)
        return try await Task.detached(priority: .userInitiated) {
            var urls: [URL] = []
            for (i, p) in doc.paginas.enumerated() {
                guard let img = ScanRender.imagen(pagina: p, carpeta: carpeta, maxLado: calidad.ladoMax) else { continue }
                let sufijo = doc.paginas.count > 1 ? " (\(i + 1))" : ""
                let url = dir.appending(path: "\(base)\(sufijo).\(png ? "png" : "jpg")")
                guard let data = png ? img.pngData() : img.jpegData(compressionQuality: max(calidad.jpeg, 0.8)) else { continue }
                try data.write(to: url, options: .atomic)
                urls.append(url)
            }
            return urls
        }.value
    }

    static func texto(_ doc: Documento) throws -> URL {
        let url = carpetaSalida().appending(path: "\(nombreArchivo(doc)).txt")
        let partes = doc.paginas.enumerated().map { i, p in
            (doc.paginas.count > 1 ? "— Página \(i + 1) —\n" : "") + (p.textoOCR ?? "")
        }
        try partes.joined(separator: "\n\n").write(to: url, atomically: true, encoding: .utf8)
        return url
    }

    /// Estimación rápida: comprime la miniatura (ya en caché) con la calidad pedida y la extrapola a la resolución
    /// final de cada página según el tamaño del original. Sin renderizar a tamaño completo.
    static func estimarPDF(_ doc: Documento, carpeta: URL, calidad: CalidadPDF) async -> Int64 {
        guard let p = doc.paginas.first else { return 0 }
        return await Task.detached(priority: .utility) {
            guard let img = ScanRender.imagen(pagina: p, carpeta: carpeta, maxLado: ScanRender.ladoMiniatura),
                  let j = ScanPDF.imagenJPEG(img, calidad: calidad) else { return 0 }
            let ladoPeq = max(img.size.width * img.scale, img.size.height * img.scale, 1)
            let orig = ScanRender.tamanoOriginal(carpeta.appending(path: p.archivo)) ?? CGSize(width: ladoPeq, height: ladoPeq)
            let ladoOrig = max(orig.width, orig.height, ladoPeq)
            let ladoFinal = min(calidad.ladoMax ?? ladoOrig, ladoOrig)
            let factor = pow(ladoFinal / ladoPeq, 2) * 0.7    // el JPEG crece algo menos que el número de píxeles
            let porPagina = Double(j.1) * Double(max(factor, 1))
            return Int64(porPagina * Double(doc.paginas.count)) + 6_000
        }.value
    }

    /// Exporta según el formato elegido y devuelve las URLs a compartir.
    static func exportar(_ doc: Documento, carpeta: URL, formato: FormatoExport, opciones: OpcionesPDF) async throws -> [URL] {
        switch formato {
        case .pdf: return [try await pdf(doc, carpeta: carpeta, opciones: opciones)]
        case .jpg: return try await imagenes(doc, carpeta: carpeta, png: false, calidad: opciones.calidad)
        case .png: return try await imagenes(doc, carpeta: carpeta, png: true, calidad: opciones.calidad)
        case .txt: return [try texto(doc)]
        }
    }
}
