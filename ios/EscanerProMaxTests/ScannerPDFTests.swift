import XCTest
import PDFKit
import CoreImage
@testable import EscanerProMax

final class ScannerPDFTests: XCTestCase {
    private func destino(_ n: String = "prueba") -> URL {
        FileManager.default.temporaryDirectory.appending(path: "\(n)-\(UUID().uuidString).pdf")
    }

    private func paginas(_ n: Int) -> [PaginaPDF] {
        (0..<n).map { i in
            PaginaPDF(imagen: Demo.imagenDocumento(titulo: "PAGINA \(i + 1)", lineas: 6, tamano: CGSize(width: 620, height: 877)),
                      lineas: [LineaOCR(texto: "FACTURA ELECTRICA \(i + 1)", x: 0.08, y: 0.06, w: 0.6, h: 0.04),
                               LineaOCR(texto: "Total 84,30 euros", x: 0.08, y: 0.2, w: 0.4, h: 0.03)])
        }
    }

    private func textoPDF(metodo: MetodoTextoPDF) throws -> String {
        let url = destino()
        var o = OpcionesPDF()
        o.metodoTexto = metodo
        try ScanPDF.crear(paginas: paginas(3), opciones: o, destino: url)
        let pdf = try XCTUnwrap(PDFDocument(url: url))
        XCTAssertEqual(pdf.pageCount, 3)
        return pdf.string ?? ""
    }

    func testPDFConNPaginasYTextoBuscableGlifos() throws {
        let t = try textoPDF(metodo: .glifos)
        print("TEXTO_PDF glifos: \(t.prefix(120).debugDescription)")
        XCTAssertTrue(t.contains("FACTURA"), "texto extraído: \(t.prefix(200))")
        XCTAssertTrue(t.contains("84,30"))
    }

    func testTextoBuscableCoreText() throws {
        let t = try textoPDF(metodo: .coreText)
        print("TEXTO_PDF coreText: \(t.prefix(120).debugDescription)")
        XCTAssertTrue(t.contains("FACTURA"), "texto extraído: \(t.prefix(200))")
    }

    func testTextoBuscableTransparente() throws {
        let t = try textoPDF(metodo: .transparente)
        print("TEXTO_PDF transparente: \(t.prefix(120).debugDescription)")
        XCTAssertTrue(t.contains("FACTURA"), "texto extraído: \(t.prefix(200))")
    }

    func testSinTextoBuscable() throws {
        let url = destino()
        var o = OpcionesPDF()
        o.textoBuscable = false
        try ScanPDF.crear(paginas: paginas(2), opciones: o, destino: url)
        let pdf = try XCTUnwrap(PDFDocument(url: url))
        XCTAssertEqual(pdf.pageCount, 2)
        XCTAssertFalse((pdf.string ?? "").contains("FACTURA"))
    }

    /// Imagen con ruido (como una foto): el tamaño del JPEG depende mucho de la calidad.
    private func imagenRuido() -> UIImage {
        let ruido = CIFilter(name: "CIRandomGenerator")!.outputImage!.cropped(to: CGRect(x: 0, y: 0, width: 2400, height: 3000))
        let suave = ruido.applyingGaussianBlur(sigma: 1.2).cropped(to: ruido.extent)
        let cg = CIContext().createCGImage(suave, from: ruido.extent)!
        return UIImage(cgImage: cg)
    }

    func testCalidadesOrdenadasPorTamano() throws {
        let img = imagenRuido()
        var tamanos: [Int64] = []
        for c in CalidadPDF.allCases {
            let url = destino(c.nombre)
            var o = OpcionesPDF()
            o.calidad = c
            try ScanPDF.crear(paginas: [PaginaPDF(imagen: img)], opciones: o, destino: url)
            tamanos.append(FileStore.tamano(de: url))
        }
        print("TAMANOS_PDF \(tamanos)")
        XCTAssertLessThan(tamanos[0], tamanos[1])
        XCTAssertLessThan(tamanos[1], tamanos[2])
    }

    func testContrasena() throws {
        let url = destino()
        var o = OpcionesPDF()
        o.contrasena = "1234"
        try ScanPDF.crear(paginas: paginas(1), opciones: o, destino: url)
        let pdf = try XCTUnwrap(PDFDocument(url: url))
        XCTAssertTrue(pdf.isEncrypted)
        XCTAssertTrue(pdf.isLocked)
        XCTAssertFalse(pdf.unlock(withPassword: "mal"))
        XCTAssertTrue(pdf.unlock(withPassword: "1234"))
        XCTAssertEqual(pdf.pageCount, 1)
    }

    func testTamanosDePagina() throws {
        let vertical = CGSize(width: 1000, height: 1300)
        let a4 = ScanPDF.rectPagina(.a4, imagen: vertical)
        XCTAssertEqual(a4.width, 595.28, accuracy: 0.01)
        XCTAssertEqual(a4.height, 841.89, accuracy: 0.01)
        let carta = ScanPDF.rectPagina(.carta, imagen: CGSize(width: 1300, height: 1000))
        XCTAssertEqual(carta.width, 792)
        XCTAssertEqual(carta.height, 612)
        let orig = ScanPDF.rectPagina(.original, imagen: vertical)
        XCTAssertEqual(orig.height, 842)
        // La imagen se encaja centrada sin deformarse.
        let r = ScanPDF.rectImagen(pagina: a4, imagen: CGSize(width: 1000, height: 1000), tamano: .a4)
        XCTAssertEqual(r.width, r.height, accuracy: 0.01)
        XCTAssertEqual(r.midY, a4.midY, accuracy: 0.01)

        let url = destino()
        var o = OpcionesPDF()
        o.tamano = .a4
        try ScanPDF.crear(paginas: paginas(1), opciones: o, destino: url)
        let caja = try XCTUnwrap(PDFDocument(url: url)?.page(at: 0)).bounds(for: .mediaBox)
        XCTAssertEqual(caja.width, 595.28, accuracy: 0.5)
        XCTAssertEqual(caja.height, 841.89, accuracy: 0.5)
    }

    @MainActor
    func testExportarDocumentoCompleto() async throws {
        let s = DocumentStore(raiz: FileManager.default.temporaryDirectory.appending(path: "pruebas-exp-\(UUID().uuidString)"))
        var d = s.crear(nombre: "Factura: luz/enero", imagenes: [Demo.imagenDocumento(tamano: CGSize(width: 400, height: 560)),
                                                                Demo.imagenDocumento(tamano: CGSize(width: 400, height: 560))],
                        filtro: .documento, textos: ["Hola", "Adiós"])
        d.paginas[0].lineasOCR = [LineaOCR(texto: "BUSCABLE", x: 0.1, y: 0.1, w: 0.5, h: 0.05)]
        s.actualizar(d)
        let dir = s.carpeta(d.id)
        let pdf = try await ScanExport.pdf(d, carpeta: dir, opciones: OpcionesPDF())
        XCTAssertEqual(pdf.lastPathComponent, "Factura- luz-enero.pdf")
        XCTAssertEqual(PDFDocument(url: pdf)?.pageCount, 2)
        let jpgs = try await ScanExport.imagenes(d, carpeta: dir, png: false, calidad: .equilibrado)
        XCTAssertEqual(jpgs.count, 2)
        let pngs = try await ScanExport.imagenes(d, carpeta: dir, png: true, calidad: .pequeno)
        XCTAssertEqual(pngs.first?.pathExtension, "png")
        let txt = try ScanExport.texto(d)
        let t = try String(contentsOf: txt, encoding: .utf8)
        XCTAssertTrue(t.contains("Hola"))
        XCTAssertTrue(t.contains("Adiós"))
        let est = await ScanExport.estimarPDF(d, carpeta: dir, calidad: .equilibrado)
        XCTAssertGreaterThan(est, 0)
    }
}
