import SwiftUI
import UIKit
import PDFKit

// MARK: - Modelo

/// Punto normalizado (0…1). Origen arriba a la izquierda, como UIKit.
struct PuntoN: Codable, Hashable {
    var x: Double
    var y: Double
    var cg: CGPoint { CGPoint(x: x, y: y) }
    init(x: Double, y: Double) { self.x = x; self.y = y }
    init(_ p: CGPoint) { x = Double(p.x); y = Double(p.y) }
}

/// Cuadrilátero de recorte normalizado sobre el ORIGINAL (sin rotar).
struct Cuadrilatero: Codable, Hashable {
    var supIzq: PuntoN
    var supDer: PuntoN
    var infDer: PuntoN
    var infIzq: PuntoN

    static let completo = margen(0)

    static func margen(_ m: Double) -> Cuadrilatero {
        Cuadrilatero(supIzq: PuntoN(x: m, y: m), supDer: PuntoN(x: 1 - m, y: m),
                     infDer: PuntoN(x: 1 - m, y: 1 - m), infIzq: PuntoN(x: m, y: 1 - m))
    }

    /// Orden: sup-izq, sup-der, inf-der, inf-izq.
    var puntos: [PuntoN] {
        get { [supIzq, supDer, infDer, infIzq] }
        set { supIzq = newValue[0]; supDer = newValue[1]; infDer = newValue[2]; infIzq = newValue[3] }
    }

    /// Prácticamente toda la imagen: no hace falta recortar.
    var esCompleto: Bool {
        zip(puntos, Cuadrilatero.completo.puntos).allSatisfy { abs($0.x - $1.x) < 0.004 && abs($0.y - $1.y) < 0.004 }
    }

    /// Área relativa (fórmula del polígono) para descartar detecciones diminutas.
    var area: Double {
        let p = puntos
        var s = 0.0
        for i in 0..<4 { let a = p[i], b = p[(i + 1) % 4]; s += a.x * b.y - b.x * a.y }
        return abs(s) / 2
    }
}

/// Línea reconocida por OCR. Caja normalizada respecto a la página YA renderizada (origen arriba-izquierda).
struct LineaOCR: Codable, Hashable {
    var texto: String
    var x: Double
    var y: Double
    var w: Double
    var h: Double
}

/// Código QR o de barras detectado en una página.
struct CodigoDetectado: Codable, Hashable, Identifiable {
    var id = UUID()
    var tipo: String
    var valor: String

    var url: URL? {
        guard let u = URL(string: valor.trimmingCharacters(in: .whitespacesAndNewlines)),
              let s = u.scheme?.lowercased(), ["http", "https", "mailto", "tel"].contains(s) else { return nil }
        return u
    }
    var nombreTipo: String {
        let t = tipo.lowercased()
        if t.contains("qr") { return "Código QR" }
        if t.contains("ean") || t.contains("upc") { return "Código de barras (producto)" }
        if t.contains("pdf417") { return "PDF417" }
        if t.contains("aztec") { return "Aztec" }
        return "Código de barras"
    }
}

/// Firma colocada sobre una página (PNG transparente guardado en la carpeta del documento).
struct FirmaColocada: Codable, Hashable, Identifiable {
    var id = UUID()
    var archivo: String
    var centroX: Double     // normalizado sobre la página renderizada
    var centroY: Double
    var ancho: Double       // fracción del ancho de la página
}

struct Pagina: Codable, Identifiable, Hashable {
    var id = UUID()
    var archivo: String                 // original (JPEG) dentro de la carpeta del documento
    var filtro: ScanFilter = .auto
    var rotacion = 0                    // grados en sentido horario: 0, 90, 180, 270
    var recorte: Cuadrilatero?          // sobre el original; nil = sin recorte
    var brillo = 0.0                    // -1…1
    var contraste = 1.0                 // 0,5…1,8
    var textoOCR: String?
    var lineasOCR: [LineaOCR] = []
    var codigos: [CodigoDetectado] = []
    var capa: String?                   // PNG transparente con anotaciones (PencilKit)
    var dibujo: String?                 // PKDrawing serializado, para volver a editar
    var lienzoAncho: Double?            // ancho del lienzo cuando se dibujó (puntos)
    var lienzoAlto: Double?
    var firmas: [FirmaColocada] = []

    enum CodingKeys: String, CodingKey {
        case id, archivo, filtro, rotacion, recorte, brillo, contraste, textoOCR, lineasOCR, codigos, capa, dibujo
        case lienzoAncho, lienzoAlto, firmas
    }

    var tieneAjustes: Bool { abs(brillo) > 0.001 || abs(contraste - 1) > 0.001 }
}

extension Pagina {
    /// Decodificación tolerante: los campos nuevos tienen valor por defecto (migración sin pérdidas).
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = (try? c.decodeIfPresent(UUID.self, forKey: .id)) ?? UUID()
        archivo = try c.decode(String.self, forKey: .archivo)
        filtro = ((try? c.decodeIfPresent(String.self, forKey: .filtro)) ?? nil).flatMap(ScanFilter.init(rawValue:)) ?? .auto
        let r = ((try? c.decodeIfPresent(Int.self, forKey: .rotacion)) ?? nil) ?? 0
        rotacion = ((r % 360) + 360) % 360
        recorte = (try? c.decodeIfPresent(Cuadrilatero.self, forKey: .recorte)) ?? nil
        brillo = ((try? c.decodeIfPresent(Double.self, forKey: .brillo)) ?? nil) ?? 0
        contraste = ((try? c.decodeIfPresent(Double.self, forKey: .contraste)) ?? nil) ?? 1
        textoOCR = (try? c.decodeIfPresent(String.self, forKey: .textoOCR)) ?? nil
        lineasOCR = ((try? c.decodeIfPresent([LineaOCR].self, forKey: .lineasOCR)) ?? nil) ?? []
        codigos = ((try? c.decodeIfPresent([CodigoDetectado].self, forKey: .codigos)) ?? nil) ?? []
        capa = (try? c.decodeIfPresent(String.self, forKey: .capa)) ?? nil
        dibujo = (try? c.decodeIfPresent(String.self, forKey: .dibujo)) ?? nil
        lienzoAncho = (try? c.decodeIfPresent(Double.self, forKey: .lienzoAncho)) ?? nil
        lienzoAlto = (try? c.decodeIfPresent(Double.self, forKey: .lienzoAlto)) ?? nil
        firmas = ((try? c.decodeIfPresent([FirmaColocada].self, forKey: .firmas)) ?? nil) ?? []
    }
}

struct Documento: Codable, Identifiable, Hashable {
    var id = UUID()
    var nombre: String
    var fecha = Date()
    var modificado = Date()
    var etiquetas: [String] = []
    var favorito = false
    var nombreAutomatico = true         // se puede renombrar solo tras el OCR mientras el usuario no lo cambie
    var paginas: [Pagina] = []

    enum CodingKeys: String, CodingKey {
        case id, nombre, fecha, modificado, etiquetas, favorito, nombreAutomatico, paginas
    }

    /// Texto OCR de todas las páginas (para buscar y exportar TXT).
    var textoCompleto: String {
        paginas.compactMap(\.textoOCR).filter { !$0.isEmpty }.joined(separator: "\n\n")
    }

    func coincide(_ q: String) -> Bool {
        let q = q.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { return true }
        return nombre.localizedStandardContains(q)
            || etiquetas.contains { $0.localizedStandardContains(q) }
            || paginas.contains { ($0.textoOCR ?? "").localizedStandardContains(q) }
    }
}

extension Documento {
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = (try? c.decodeIfPresent(UUID.self, forKey: .id)) ?? UUID()
        nombre = ((try? c.decodeIfPresent(String.self, forKey: .nombre)) ?? nil) ?? "Documento"
        fecha = ((try? c.decodeIfPresent(Date.self, forKey: .fecha)) ?? nil) ?? Date()
        modificado = ((try? c.decodeIfPresent(Date.self, forKey: .modificado)) ?? nil) ?? fecha
        etiquetas = ((try? c.decodeIfPresent([String].self, forKey: .etiquetas)) ?? nil) ?? []
        favorito = ((try? c.decodeIfPresent(Bool.self, forKey: .favorito)) ?? nil) ?? false
        nombreAutomatico = ((try? c.decodeIfPresent(Bool.self, forKey: .nombreAutomatico)) ?? nil) ?? false
        paginas = ((try? c.decodeIfPresent([Pagina].self, forKey: .paginas)) ?? nil) ?? []
    }
}

/// Índice en disco. v0 era un array suelto de documentos; v1 añade la versión.
struct IndiceDocumentos: Codable {
    static let versionActual = 1
    var version = IndiceDocumentos.versionActual
    var documentos: [Documento]
}

enum OrdenDocs: String, CaseIterable, Identifiable {
    case fecha, nombre, paginas
    var id: String { rawValue }
    var nombre: String {
        switch self {
        case .fecha: "Fecha"
        case .nombre: "Nombre"
        case .paginas: "Nº de páginas"
        }
    }
}

// MARK: - Almacén

/// Un directorio por documento dentro de `FileStore.documentos` (originales + caché de render) y un índice JSON atómico.
@MainActor
final class DocumentStore: ObservableObject {
    static let shared = DocumentStore()

    @Published private(set) var documentos: [Documento] = []
    /// Documentos con OCR en curso.
    @Published private(set) var procesando: Set<UUID> = []

    let raiz: URL

    init(raiz: URL? = nil) {
        self.raiz = raiz ?? FileStore.documentos
        cargar()
    }

    nonisolated static func urlIndice(en raiz: URL) -> URL { raiz.appending(path: "indice.json") }
    var urlIndice: URL { Self.urlIndice(en: raiz) }

    /// Firmas guardadas para reutilizar (PNG transparentes).
    var carpetaFirmas: URL { FileStore.dir(raiz.appending(path: "_Firmas")) }

    func carpeta(_ id: UUID) -> URL { FileStore.dir(raiz.appending(path: id.uuidString)) }

    func documento(_ id: UUID) -> Documento? { documentos.first { $0.id == id } }

    func urlOriginal(_ doc: UUID, _ p: Pagina) -> URL { carpeta(doc).appending(path: p.archivo) }

    // MARK: Índice

    func cargar() {
        FileStore.dir(raiz)
        if let indice = FileStore.leerJSON(IndiceDocumentos.self, de: urlIndice) {
            documentos = indice.documentos
            if indice.version < IndiceDocumentos.versionActual { guardar() }
        } else if let antiguo = FileStore.leerJSON([Documento].self, de: urlIndice) {
            // Migración v0 → v1.
            documentos = antiguo
            guardar()
        } else {
            documentos = []
        }
    }

    func guardar() {
        try? FileStore.guardarJSON(IndiceDocumentos(documentos: documentos), en: urlIndice)
    }

    /// Para el modo demo: deja el almacén vacío.
    func reiniciar() {
        try? FileStore.fm.removeItem(at: raiz)
        FileStore.dir(raiz)
        documentos = []
        procesando = []
        ScanRender.vaciarMemoria()
    }

    // MARK: Altas

    /// Inserta un documento ya preparado (sus archivos deben estar en `carpeta(doc.id)`).
    @discardableResult
    func insertar(_ doc: Documento) -> Documento {
        documentos.insert(doc, at: 0)
        guardar()
        return doc
    }

    /// Crea un documento a partir de imágenes (escritura síncrona: úsalo con pocas imágenes o en pruebas).
    @discardableResult
    func crear(nombre: String, imagenes: [UIImage], filtro: ScanFilter = .auto, recortes: [Cuadrilatero?] = [],
               textos: [String?] = []) -> Documento {
        var doc = Documento(nombre: nombre)
        let dir = carpeta(doc.id)
        for (i, img) in imagenes.enumerated() {
            guard let archivo = Importador.escribirOriginal(img, en: dir) else { continue }
            var p = Pagina(archivo: archivo, filtro: filtro)
            if i < recortes.count { p.recorte = recortes[i] }
            if i < textos.count { p.textoOCR = textos[i] }
            doc.paginas.append(p)
        }
        return insertar(doc)
    }

    func anadir(paginas: [Pagina], a id: UUID, en posicion: Int? = nil) {
        modificar(id) { d in
            let i = min(max(posicion ?? d.paginas.count, 0), d.paginas.count)
            d.paginas.insert(contentsOf: paginas, at: i)
        }
    }

    // MARK: Cambios

    func modificar(_ id: UUID, _ cambio: (inout Documento) -> Void) {
        guard let i = documentos.firstIndex(where: { $0.id == id }) else { return }
        cambio(&documentos[i])
        documentos[i].modificado = Date()
        guardar()
    }

    func actualizar(_ doc: Documento) {
        modificar(doc.id) { $0 = doc }
    }

    func actualizarPagina(_ p: Pagina, en docId: UUID) {
        modificar(docId) { d in
            if let i = d.paginas.firstIndex(where: { $0.id == p.id }) { d.paginas[i] = p }
        }
    }

    func renombrar(_ id: UUID, a nombre: String) {
        let n = nombre.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !n.isEmpty else { return }
        modificar(id) { $0.nombre = n; $0.nombreAutomatico = false }
    }

    func alternarFavorito(_ id: UUID) {
        modificar(id) { $0.favorito.toggle() }
    }

    func rotar(pagina: UUID, en docId: UUID, grados: Int = 90) {
        modificar(docId) { d in
            if let i = d.paginas.firstIndex(where: { $0.id == pagina }) {
                d.paginas[i].rotacion = (((d.paginas[i].rotacion + grados) % 360) + 360) % 360
                // El OCR y la capa dependen de la orientación.
                d.paginas[i].lineasOCR = []
            }
        }
    }

    func moverPaginas(en docId: UUID, desde: IndexSet, hasta: Int) {
        modificar(docId) { $0.paginas.move(fromOffsets: desde, toOffset: hasta) }
    }

    /// Mueve la página `id` justo antes de `destino` (o al final si destino es nil). Para arrastrar y soltar.
    func mover(pagina id: UUID, antesDe destino: UUID?, en docId: UUID) {
        modificar(docId) { d in
            guard let i = d.paginas.firstIndex(where: { $0.id == id }) else { return }
            let p = d.paginas.remove(at: i)
            if let destino, let j = d.paginas.firstIndex(where: { $0.id == destino }) {
                d.paginas.insert(p, at: j)
            } else {
                d.paginas.append(p)
            }
        }
    }

    func eliminarPagina(_ id: UUID, de docId: UUID) {
        guard let doc = documento(docId), let p = doc.paginas.first(where: { $0.id == id }) else { return }
        if doc.paginas.count == 1 { eliminar([docId]); return }
        let dir = carpeta(docId)
        for f in [p.archivo, p.capa, p.dibujo].compactMap({ $0 }) + p.firmas.map(\.archivo) {
            try? FileStore.fm.removeItem(at: dir.appending(path: f))
        }
        ScanRender.limpiarCache(de: p.id, en: dir, salvo: nil)
        modificar(docId) { $0.paginas.removeAll { $0.id == id } }
    }

    func eliminar(_ ids: Set<UUID>) {
        for id in ids { try? FileStore.fm.removeItem(at: raiz.appending(path: id.uuidString)) }
        documentos.removeAll { ids.contains($0.id) }
        guardar()
    }

    /// Aplica filtro y ajustes de `modelo` a todas las páginas del documento.
    func aplicarATodas(_ modelo: Pagina, en docId: UUID) {
        modificar(docId) { d in
            for i in d.paginas.indices {
                d.paginas[i].filtro = modelo.filtro
                d.paginas[i].brillo = modelo.brillo
                d.paginas[i].contraste = modelo.contraste
            }
        }
    }

    /// Une varios documentos en uno nuevo (copia las páginas; los originales no se tocan).
    @discardableResult
    func unir(_ ids: [UUID], nombre: String? = nil) -> Documento? {
        let docs = ids.compactMap(documento)
        guard docs.count >= 2 else { return nil }
        var nuevo = Documento(nombre: nombre ?? "Unido · \(docs[0].nombre)")
        nuevo.nombreAutomatico = false
        nuevo.etiquetas = Array(Set(docs.flatMap(\.etiquetas))).sorted()
        let destino = carpeta(nuevo.id)
        for d in docs {
            let origen = carpeta(d.id)
            for p in d.paginas {
                var q = p
                q.id = UUID()
                q.archivo = Self.copiar(p.archivo, de: origen, a: destino) ?? p.archivo
                q.capa = p.capa.flatMap { Self.copiar($0, de: origen, a: destino) }
                q.dibujo = p.dibujo.flatMap { Self.copiar($0, de: origen, a: destino) }
                q.firmas = p.firmas.map { f in
                    var g = f
                    g.archivo = Self.copiar(f.archivo, de: origen, a: destino) ?? f.archivo
                    return g
                }
                nuevo.paginas.append(q)
            }
        }
        return insertar(nuevo)
    }

    private static func copiar(_ archivo: String, de origen: URL, a destino: URL) -> String? {
        let ext = (archivo as NSString).pathExtension
        let nuevo = "\(UUID().uuidString).\(ext.isEmpty ? "dat" : ext)"
        do {
            try FileStore.fm.copyItem(at: origen.appending(path: archivo), to: destino.appending(path: nuevo))
            return nuevo
        } catch { return nil }
    }

    // MARK: OCR en segundo plano

    var ocrAutomatico: Bool { UserDefaults.standard.object(forKey: Pref.ocrAutomatico) as? Bool ?? true }

    static var filtroPorDefecto: ScanFilter {
        UserDefaults.standard.string(forKey: Pref.filtroPorDefecto).flatMap(ScanFilter.init(rawValue:)) ?? .auto
    }

    /// Reconoce texto y códigos de las páginas indicadas (o las que no tengan OCR) y pone nombre automático.
    func reconocer(_ docId: UUID, paginas ids: Set<UUID>? = nil, forzar: Bool = false) {
        guard let doc = documento(docId), !procesando.contains(docId) else { return }
        let dir = carpeta(docId)
        let pendientes = doc.paginas.filter { p in
            if let ids { return ids.contains(p.id) }
            return forzar || p.textoOCR == nil
        }
        guard !pendientes.isEmpty else { return }
        procesando.insert(docId)
        Task {
            var resultados: [UUID: ResultadoOCR] = [:]
            for p in pendientes {
                if let r = await Task.detached(priority: .utility, operation: { () -> ResultadoOCR? in
                    guard let img = ScanRender.imagen(pagina: p, carpeta: dir, maxLado: 2400), let cg = img.cgImage else { return nil }
                    return ScanVision.analizar(cg)
                }).value {
                    resultados[p.id] = r
                }
            }
            procesando.remove(docId)
            modificar(docId) { d in
                for i in d.paginas.indices {
                    guard let r = resultados[d.paginas[i].id] else { continue }
                    d.paginas[i].textoOCR = r.texto
                    d.paginas[i].lineasOCR = r.lineas
                    d.paginas[i].codigos = r.codigos
                }
                if d.nombreAutomatico {
                    let sugerido = NombreAutomatico.sugerir(texto: d.textoCompleto, fechaEscaneo: d.fecha)
                    d.nombre = sugerido
                    if let tipo = NombreAutomatico.tipo(de: d.textoCompleto), !d.etiquetas.contains(tipo) {
                        d.etiquetas.append(tipo)
                    }
                }
            }
        }
    }
}

// MARK: - Importación

enum Importador {
    /// Guarda el original como JPEG con orientación «arriba». Devuelve el nombre del archivo.
    static func escribirOriginal(_ img: UIImage, en carpeta: URL, calidad: CGFloat = 0.92) -> String? {
        let normal = orientada(img)
        guard let data = normal.jpegData(compressionQuality: calidad) else { return nil }
        let nombre = "\(UUID().uuidString).jpg"
        do {
            try data.write(to: carpeta.appending(path: nombre), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            return nombre
        } catch { return nil }
    }

    /// Redibuja la imagen con orientación .up y escala 1 (los píxeles reales).
    static func orientada(_ img: UIImage) -> UIImage {
        if img.imageOrientation == .up, img.scale == 1 { return img }
        let f = UIGraphicsImageRendererFormat()
        f.scale = 1
        f.opaque = true
        let tam = CGSize(width: img.size.width * img.scale, height: img.size.height * img.scale)
        return UIGraphicsImageRenderer(size: tam, format: f).image { _ in img.draw(in: CGRect(origin: .zero, size: tam)) }
    }

    /// Prepara páginas desde imágenes: escribe el original y, si se pide, detecta el documento con Vision
    /// (el recorte se guarda como propuesta no destructiva).
    static func paginas(de imagenes: [UIImage], carpeta: URL, detectar: Bool, filtro: ScanFilter) async -> [Pagina] {
        await Task.detached(priority: .userInitiated) {
            imagenes.compactMap { img -> Pagina? in
                let normal = orientada(img)
                guard let archivo = escribirOriginal(normal, en: carpeta) else { return nil }
                var p = Pagina(archivo: archivo, filtro: filtro)
                if detectar, let cg = normal.cgImage { p.recorte = ScanVision.detectarDocumento(en: cg) }
                return p
            }
        }.value
    }

    /// Cada página del PDF se convierte en imagen (≈200 ppp). El texto que ya traiga el PDF se aprovecha como OCR.
    static func paginas(dePDF url: URL, carpeta: URL, filtro: ScanFilter) async -> [Pagina] {
        await Task.detached(priority: .userInitiated) {
            guard let pdf = PDFDocument(url: url) else { return [] }
            var res: [Pagina] = []
            for i in 0..<pdf.pageCount {
                guard let page = pdf.page(at: i) else { continue }
                let caja = page.bounds(for: .mediaBox)
                let escala = min(200.0 / 72.0, 3000 / max(caja.width, caja.height, 1))
                let tam = CGSize(width: (caja.width * escala).rounded(), height: (caja.height * escala).rounded())
                let img = page.thumbnail(of: tam, for: .mediaBox)
                guard let archivo = escribirOriginal(img, en: carpeta) else { continue }
                var p = Pagina(archivo: archivo, filtro: filtro)
                let t = page.string?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                if !t.isEmpty { p.textoOCR = t }
                res.append(p)
            }
            return res
        }.value
    }
}
