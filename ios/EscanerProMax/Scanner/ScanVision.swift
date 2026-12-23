import UIKit
import Vision

struct ResultadoOCR {
    var texto: String
    var lineas: [LineaOCR]
    var codigos: [CodigoDetectado]
}

/// Vision: detección del documento, OCR y códigos. Todo en el dispositivo.
enum ScanVision {
    /// Propuesta de recorte. Primero la segmentación de documentos (red neuronal) y, si falla, rectángulos.
    static func detectarDocumento(en cg: CGImage) -> Cuadrilatero? {
        let handler = VNImageRequestHandler(cgImage: cg, orientation: .up, options: [:])
        let seg = VNDetectDocumentSegmentationRequest()
        if (try? handler.perform([seg])) != nil, let o = seg.results?.first, o.confidence > 0.5,
           let q = valido(convertir(o)) {
            return q
        }
        let rect = VNDetectRectanglesRequest()
        rect.minimumConfidence = 0.6
        rect.minimumAspectRatio = 0.2
        rect.maximumAspectRatio = 1
        rect.minimumSize = 0.25
        rect.quadratureTolerance = 30
        rect.maximumObservations = 1
        if (try? handler.perform([rect])) != nil, let o = rect.results?.first {
            return valido(convertir(o))
        }
        return nil
    }

    /// Vision usa origen abajo-izquierda; el modelo, arriba-izquierda.
    static func convertir(_ o: VNRectangleObservation) -> Cuadrilatero {
        func p(_ v: CGPoint) -> PuntoN { PuntoN(x: Double(v.x), y: Double(1 - v.y)) }
        return Cuadrilatero(supIzq: p(o.topLeft), supDer: p(o.topRight), infDer: p(o.bottomRight), infIzq: p(o.bottomLeft))
    }

    /// Descarta detecciones diminutas o que ya son la imagen entera.
    static func valido(_ q: Cuadrilatero) -> Cuadrilatero? {
        if q.area < 0.08 { return nil }
        if q.esCompleto || q.area > 0.985 { return nil }
        return q
    }

    /// OCR (precisión alta, español + inglés) y códigos QR / de barras.
    static func analizar(_ cg: CGImage) -> ResultadoOCR {
        let handler = VNImageRequestHandler(cgImage: cg, orientation: .up, options: [:])
        let texto = VNRecognizeTextRequest()
        texto.recognitionLevel = .accurate
        texto.recognitionLanguages = ["es-ES", "en-US"]
        texto.usesLanguageCorrection = true
        let codigos = VNDetectBarcodesRequest()
        try? handler.perform([texto])
        try? handler.perform([codigos])

        let obs = (texto.results ?? []).sorted {
            // De arriba abajo y de izquierda a derecha.
            abs($0.boundingBox.midY - $1.boundingBox.midY) > 0.01 ? $0.boundingBox.midY > $1.boundingBox.midY
                : $0.boundingBox.minX < $1.boundingBox.minX
        }
        let lineas: [LineaOCR] = obs.compactMap { o in
            guard let c = o.topCandidates(1).first else { return nil }
            let b = o.boundingBox
            return LineaOCR(texto: c.string, x: Double(b.minX), y: Double(1 - b.maxY), w: Double(b.width), h: Double(b.height))
        }
        var vistos = Set<String>()
        let cods: [CodigoDetectado] = (codigos.results ?? []).compactMap { o in
            guard let v = o.payloadStringValue, !v.isEmpty, vistos.insert(v).inserted else { return nil }
            return CodigoDetectado(tipo: o.symbology.rawValue, valor: v)
        }
        return ResultadoOCR(texto: lineas.map(\.texto).joined(separator: "\n"), lineas: lineas, codigos: cods)
    }
}

/// Nombre automático a partir del texto: «Factura 12-03-2026», «Contrato 01-02-2025», «Escaneo 23-12-2026 10.32»…
enum NombreAutomatico {
    /// Tipos por orden de prioridad (el primero que aparezca gana). Palabras sin tildes y en minúsculas.
    static let tipos: [(String, [String])] = [
        ("DNI", ["documento nacional de identidad", "dni", "nie", "identity card"]),
        ("Pasaporte", ["pasaporte", "passport"]),
        ("Nómina", ["nomina", "salario base", "liquido a percibir"]),
        ("Factura", ["factura", "invoice"]),
        ("Presupuesto", ["presupuesto", "quote"]),
        ("Contrato", ["contrato", "arrendamiento", "clausula", "clausulas"]),
        ("Receta", ["receta medica", "posologia"]),
        ("Certificado", ["certificado", "certifica que", "certificate"]),
        ("Recibo", ["recibo", "ticket", "total", "iva", "efectivo", "cambio", "receipt"]),
        ("Carta", ["estimado", "estimada", "atentamente", "un saludo"]),
    ]

    static func normalizar(_ s: String) -> String {
        s.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "es_ES"))
    }

    static func tipo(de texto: String) -> String? {
        let t = normalizar(texto)
        guard !t.isEmpty else { return nil }
        for (nombre, claves) in tipos {
            for c in claves {
                let patron = "\\b" + NSRegularExpression.escapedPattern(for: c) + "\\b"
                if t.range(of: patron, options: .regularExpression) != nil { return nombre }
            }
        }
        return nil
    }

    static let meses = ["enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto",
                        "septiembre", "octubre", "noviembre", "diciembre"]

    /// Primera fecha válida que aparezca en el texto (dd/mm/aaaa, dd-mm-aa, aaaa-mm-dd, «3 de marzo de 2026»).
    static func fecha(en texto: String) -> Date? {
        let t = normalizar(texto)
        var candidatos: [(Int, DateComponents)] = []
        func buscar(_ patron: String, _ hacer: ([String]) -> DateComponents?) {
            guard let re = try? NSRegularExpression(pattern: patron) else { return }
            let ns = t as NSString
            for m in re.matches(in: t, range: NSRange(location: 0, length: ns.length)) {
                let g = (1..<m.numberOfRanges).map { m.range(at: $0).location == NSNotFound ? "" : ns.substring(with: m.range(at: $0)) }
                if let c = hacer(g) { candidatos.append((m.range.location, c)) }
            }
        }
        buscar("\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b") { g in comp(Int(g[2]), Int(g[1]), Int(g[0])) }
        buscar("\\b(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{2,4})\\b") { g in comp(Int(g[0]), Int(g[1]), Int(g[2])) }
        let ms = meses.joined(separator: "|") + "|setiembre"
        buscar("\\b(\\d{1,2}) de (\(ms)) (?:de |del )?(\\d{4})\\b") { g in
            let mes = g[1] == "setiembre" ? 9 : (meses.firstIndex(of: g[1]).map { $0 + 1 } ?? 0)
            return comp(Int(g[0]), mes, Int(g[2]))
        }
        guard let mejor = candidatos.min(by: { $0.0 < $1.0 }) else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone.current
        return cal.date(from: mejor.1)
    }

    private static func comp(_ d: Int?, _ m: Int?, _ a: Int?) -> DateComponents? {
        guard let d, let m, var a, (1...31).contains(d), (1...12).contains(m) else { return nil }
        if a < 100 { a += 2000 }
        guard (1950...2100).contains(a) else { return nil }
        var c = DateComponents(year: a, month: m, day: d)
        c.hour = 12
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone.current
        guard let f = cal.date(from: c), cal.component(.day, from: f) == d else { return nil }   // 31/02 no vale
        return c
    }

    static func formato(_ d: Date, hora: Bool = false) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "es_ES")
        f.dateFormat = hora ? "dd-MM-yyyy HH.mm" : "dd-MM-yyyy"
        return f.string(from: d)
    }

    static func sugerir(texto: String, fechaEscaneo: Date) -> String {
        let tipo = tipo(de: texto)
        if let tipo {
            return "\(tipo) \(formato(fecha(en: texto) ?? fechaEscaneo))"
        }
        if let f = fecha(en: texto) { return "Documento \(formato(f))" }
        return "Escaneo \(formato(fechaEscaneo, hora: true))"
    }
}
