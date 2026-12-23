import XCTest
@testable import EscanerProMax

final class CoreTests: XCTestCase {
    func testNombreSeguro() {
        XCTAssertEqual(FileStore.nombreSeguro("Factura: enero/2026"), "Factura- enero-2026")
        XCTAssertEqual(FileStore.nombreSeguro("   "), "Documento")
    }

    func testPaginaRespetaProporcion() {
        let r = PDFBuilder.paginaPara(CGSize(width: 1000, height: 2000))
        XCTAssertEqual(r.height, 842)
        XCTAssertEqual(r.width, 421)
        let h = PDFBuilder.paginaPara(CGSize(width: 2000, height: 1000))
        XCTAssertEqual(h.width, 842)
    }

    func testJSONAtomico() throws {
        let url = FileStore.temporal.appending(path: "t.json")
        try FileStore.guardarJSON(["a": 1], en: url)
        XCTAssertEqual(FileStore.leerJSON([String: Int].self, de: url)?["a"], 1)
    }

    func testCalidadesGeo() {
        XCTAssertEqual(GeoExportQuality.hd.parametros.ladoLargo, 2560)
        XCTAssertNil(GeoExportQuality.maxima.parametros.ladoLargo)
        XCTAssertEqual(GeoAspect.r43.valor!, 4.0 / 3.0, accuracy: 1e-9)
    }
}
