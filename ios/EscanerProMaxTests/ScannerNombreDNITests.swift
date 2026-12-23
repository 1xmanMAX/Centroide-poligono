import XCTest
@testable import EscanerProMax

final class ScannerNombreTests: XCTestCase {
    private func dia(_ d: Date?) -> [Int]? {
        guard let d else { return nil }
        let c = Calendar(identifier: .gregorian).dateComponents([.day, .month, .year], from: d)
        return [c.day ?? 0, c.month ?? 0, c.year ?? 0]
    }

    func testTipoDetectado() {
        XCTAssertEqual(NombreAutomatico.tipo(de: "FACTURA Nº 2026-118\nTotal 84,30 €"), "Factura")
        XCTAssertEqual(NombreAutomatico.tipo(de: "Documento Nacional de Identidad"), "DNI")
        XCTAssertEqual(NombreAutomatico.tipo(de: "TICKET\nSUPERMERCADO\nTOTAL 23,45"), "Recibo")
        XCTAssertEqual(NombreAutomatico.tipo(de: "CONTRATO DE ARRENDAMIENTO\nCláusulas"), "Contrato")
        XCTAssertEqual(NombreAutomatico.tipo(de: "Nómina de noviembre"), "Nómina")
        XCTAssertEqual(NombreAutomatico.tipo(de: "Estimada Sra.:\n…\nAtentamente"), "Carta")
        XCTAssertNil(NombreAutomatico.tipo(de: "hola mundo"))
        XCTAssertNil(NombreAutomatico.tipo(de: ""))
        // «dni» como palabra, no dentro de otra.
        XCTAssertNil(NombreAutomatico.tipo(de: "condnimento"))
    }

    func testFechaEncontrada() {
        XCTAssertEqual(dia(NombreAutomatico.fecha(en: "Fecha: 12/03/2026")), [12, 3, 2026])
        XCTAssertEqual(dia(NombreAutomatico.fecha(en: "Madrid, a 3 de marzo de 2025")), [3, 3, 2025])
        XCTAssertEqual(dia(NombreAutomatico.fecha(en: "emitida 2026-01-05")), [5, 1, 2026])
        XCTAssertEqual(dia(NombreAutomatico.fecha(en: "vence 7-8-26")), [7, 8, 2026])
        XCTAssertEqual(dia(NombreAutomatico.fecha(en: "1 de Septiembre del 2024")), [1, 9, 2024])
        XCTAssertNil(NombreAutomatico.fecha(en: "31/02/2026"))
        XCTAssertNil(NombreAutomatico.fecha(en: "Total 12,50"))
        // Gana la primera que aparece.
        XCTAssertEqual(dia(NombreAutomatico.fecha(en: "01/02/2020 y luego 05/06/2021")), [1, 2, 2020])
    }

    func testNombreSugerido() {
        let escaneo = DateComponents(calendar: Calendar(identifier: .gregorian), year: 2026, month: 12, day: 23, hour: 10, minute: 32).date!
        XCTAssertEqual(NombreAutomatico.sugerir(texto: "FACTURA\nFecha 12/03/2026", fechaEscaneo: escaneo), "Factura 12-03-2026")
        XCTAssertEqual(NombreAutomatico.sugerir(texto: "Contrato de alquiler", fechaEscaneo: escaneo), "Contrato 23-12-2026")
        XCTAssertEqual(NombreAutomatico.sugerir(texto: "reunión 4/5/2026", fechaEscaneo: escaneo), "Documento 04-05-2026")
        XCTAssertEqual(NombreAutomatico.sugerir(texto: "", fechaEscaneo: escaneo), "Escaneo 23-12-2026 10.32")
    }

    func testCategoriaBoveda() {
        XCTAssertEqual(ScannerDemo.categoriaBoveda(Documento(nombre: "DNI (copia)")), .identidad)
        XCTAssertEqual(ScannerDemo.categoriaBoveda(Documento(nombre: "Factura luz")), .hogar)
        XCTAssertEqual(ScannerDemo.categoriaBoveda(Documento(nombre: "Algo")), .otros)
    }

    func testCodigoDetectado() {
        XCTAssertEqual(CodigoDetectado(tipo: "VNBarcodeSymbologyQR", valor: "https://example.com").url?.host(), "example.com")
        XCTAssertNil(CodigoDetectado(tipo: "VNBarcodeSymbologyEAN13", valor: "8412345678905").url)
        XCTAssertEqual(CodigoDetectado(tipo: "VNBarcodeSymbologyQR", valor: "x").nombreTipo, "Código QR")
    }
}

final class ScannerDNITests: XCTestCase {
    func testTamanoRealID1() {
        let t = IDCardLayout.tamanoTarjeta(dpi: 300)
        XCTAssertEqual(t.width, 1011.02, accuracy: 0.05)
        XCTAssertEqual(t.height, 637.80, accuracy: 0.05)
        XCTAssertEqual(IDCardLayout.tamanoPagina(dpi: 300), CGSize(width: 2480, height: 3508))
        // En puntos PDF (72 ppp): 85,6 mm = 242,65 pt.
        XCTAssertEqual(IDCardLayout.tamanoTarjeta(dpi: 72).width, 242.65, accuracy: 0.01)
    }

    func testDisposicion() {
        let pagina = IDCardLayout.tamanoPagina(dpi: 300)
        let (a, r) = IDCardLayout.rects(dpi: 300)
        let total = CGRect(origin: .zero, size: pagina)
        XCTAssertTrue(total.contains(a))
        XCTAssertTrue(total.contains(r))
        XCTAssertFalse(a.intersects(r))
        XCTAssertGreaterThan(r.minY, a.maxY)
        XCTAssertEqual(a.minX, pagina.width - a.maxX, accuracy: 0.5, "centrada")
        XCTAssertEqual(a.size, r.size)
    }

    func testComponerA4() throws {
        let tarjeta = ScannerDemo.tarjeta("EJEMPLO", ejemplo: "FICTICIO")
        let img = IDCardLayout.componer(anverso: tarjeta, reverso: tarjeta, marca: IDCardLayout.textoMarca(finalidad: "pruebas"), dpi: 150)
        let cg = try XCTUnwrap(img.cgImage)
        XCTAssertEqual(cg.width, 1240)
        XCTAssertEqual(cg.height, 1754)
        // Exportado a PDF en tamaño «Original», la página es A4 y la tarjeta mide 85,6 mm.
        let pag = ScanPDF.rectPagina(.original, imagen: CGSize(width: cg.width, height: cg.height))
        XCTAssertEqual(pag.width, 595, accuracy: 1)
        XCTAssertEqual(pag.height, 842, accuracy: 0.5)
        let anchoTarjetaPt = IDCardLayout.rects(dpi: 150).anverso.width * pag.width / CGFloat(cg.width)
        XCTAssertEqual(anchoTarjetaPt, 242.65, accuracy: 1.5)
    }

    func testMarcaDeAgua() {
        let f = DateComponents(calendar: Calendar(identifier: .gregorian), year: 2026, month: 12, day: 23, hour: 12).date!
        XCTAssertEqual(IDCardLayout.textoMarca(finalidad: "alquiler de vivienda", fecha: f), "Copia solo para alquiler de vivienda · 23-12-2026")
        XCTAssertTrue(IDCardLayout.textoMarca(finalidad: "  ", fecha: f).hasPrefix("Copia solo para el trámite indicado"))
    }
}
