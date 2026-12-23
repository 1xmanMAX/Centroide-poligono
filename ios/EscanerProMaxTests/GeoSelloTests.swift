import XCTest
import ImageIO
@testable import EscanerProMax

final class GeoSelloTests: XCTestCase {
    private var dir: URL!

    override func setUpWithError() throws {
        dir = FileManager.default.temporaryDirectory.appending(path: "GeoSelloTests-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    }

    override func tearDownWithError() throws {
        try? FileManager.default.removeItem(at: dir)
    }

    private func jpeg(_ w: Int, _ h: Int, claro: Bool = false) -> Data {
        let f = UIGraphicsImageRendererFormat()
        f.scale = 1
        f.opaque = true
        return UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: f).jpegData(withCompressionQuality: 0.9) { ctx in
            (claro ? UIColor(white: 0.97, alpha: 1) : UIColor.darkGray).setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
        }
    }

    private func tamano(_ url: URL) -> CGSize {
        guard let src = CGImageSourceCreateWithURL(url as CFURL, nil) else { return .zero }
        return GeoMetadata.tamanoOrientado(src)
    }

    // MARK: UTM

    func testUTMLima() {
        let u = UTM.desde(lat: -12.046822, lon: -77.042755)
        XCTAssertEqual(u.zona, 18)
        XCTAssertTrue(u.sur)
        XCTAssertEqual(u.banda, "L")
        XCTAssertEqual(u.zonaHemisferio, "18 Sur")
        XCTAssertEqual(u.este, 277_622.70, accuracy: 0.05)
        XCTAssertEqual(u.norte, 8_667_441.24, accuracy: 0.05)
        XCTAssertEqual(u.lineaSello, "UTM 18 Sur  E 277 623  N 8 667 441")
    }

    func testUTMHemisferioNorte() {
        // Ejemplo clásico de la bibliografía UTM: 33.3° N, 44.4° E → 38S 444 140.54 E, 3 684 706.36 N.
        let b = UTM.desde(lat: 33.3, lon: 44.4)
        XCTAssertEqual(b.zona, 38)
        XCTAssertFalse(b.sur)
        XCTAssertEqual(b.banda, "S")
        XCTAssertEqual(b.este, 444_140.54, accuracy: 0.05)
        XCTAssertEqual(b.norte, 3_684_706.36, accuracy: 0.05)
        // Madrid
        let m = UTM.desde(lat: 40.416775, lon: -3.70379)
        XCTAssertEqual(m.zona, 30)
        XCTAssertEqual(m.etiquetaZona, "30T")
        XCTAssertEqual(m.este, 440_291.28, accuracy: 0.05)
        XCTAssertEqual(m.norte, 4_474_254.60, accuracy: 0.05)
    }

    func testUTMMeridianoCentralYEcuador() {
        let c = UTM.desde(lat: -12, lon: -75)  // meridiano central de la zona 18
        XCTAssertEqual(c.zona, 18)
        XCTAssertEqual(c.este, 500_000, accuracy: 0.001)
        // Arco de meridiano WGS84 hasta 12° (integración numérica) × k0, restado del falso norte.
        XCTAssertEqual(c.norte, 8_673_446.36, accuracy: 0.05)
        let e = UTM.desde(lat: 0.000001, lon: 3)
        XCTAssertEqual(e.zona, 31)
        XCTAssertEqual(e.este, 500_000, accuracy: 0.001)
        XCTAssertEqual(e.norte, 0.11, accuracy: 0.01)
    }

    func testUTMZonasEspeciales() {
        XCTAssertEqual(UTM.zona(lat: -16.4, lon: -71.5), 19)   // Arequipa
        XCTAssertEqual(UTM.zona(lat: -13.5, lon: -71.97), 19)  // Cusco
        XCTAssertEqual(UTM.zona(lat: -3.7, lon: -80.5), 17)    // Tumbes
        XCTAssertEqual(UTM.zona(lat: 60.39, lon: 5.32), 32)    // Bergen (Noruega 32V)
        XCTAssertEqual(UTM.zona(lat: 60.39, lon: 2.5), 31)
        XCTAssertEqual(UTM.zona(lat: 78.2, lon: 15.6), 33)     // Svalbard
        XCTAssertEqual(UTM.zona(lat: 78.2, lon: 8), 31)
        XCTAssertEqual(UTM.zona(lat: 78.2, lon: 25), 35)
        XCTAssertEqual(UTM.zona(lat: 78.2, lon: 40), 37)
        XCTAssertEqual(UTM.zona(lat: 10, lon: 179.9), 60)
        XCTAssertEqual(UTM.zona(lat: 10, lon: -180), 1)
        XCTAssertEqual(UTM.banda(lat: 78.2), "X")
        XCTAssertEqual(UTM.banda(lat: 84.5), "?")
    }

    func testUTMIdaYVuelta() {
        for (lat, lon) in [(-12.046822, -77.042755), (-16.398866, -71.536961), (51.5, -0.12), (-33.86, 151.21), (64.1, -21.9)] {
            let u = UTM.desde(lat: lat, lon: lon)
            let r = UTM.aLatLon(zona: u.zona, sur: u.sur, este: u.este, norte: u.norte)
            XCTAssertEqual(r.lat, lat, accuracy: 1e-8)
            XCTAssertEqual(r.lon, lon, accuracy: 1e-8)
        }
    }

    func testMiles() {
        XCTAssertEqual(UTMGeo.miles(8667441), "8 667 441")
        XCTAssertEqual(UTMGeo.miles(500000), "500 000")
        XCTAssertEqual(UTMGeo.miles(999), "999")
    }

    // MARK: Texto

    func testTextoDelSello() {
        var f = FotoGeo(archivo: "a.jpg", fechaCaptura: Date(timeIntervalSince1970: 1_798_000_000))
        f.lat = -12.046822; f.lon = -77.042755; f.precision = 4.2
        f.direccion = "Av. Central 1234, Lima"
        f.descripcion = "Excavación tramo A"
        let lima = TimeZone(identifier: "America/Lima")!
        let l = GeoSello.lineas(f, zona: lima).map(\.texto)
        XCTAssertEqual(l.count, 4, "Solo fecha y hora, UTM, coordenadas y lugar")
        XCTAssertTrue(l[0].hasSuffix("(UTC−05:00)"), l[0])
        XCTAssertTrue(l[1].hasPrefix("UTM 18 Sur  E 277 623  N 8 667 441"))
        XCTAssertTrue(l[1].hasSuffix("WGS84"))
        XCTAssertTrue(l[2].contains("-12.046822, -77.042755"))
        XCTAssertTrue(l[2].contains("12°02'48.6\"S"))
        XCTAssertEqual(l[3], "Av. Central 1234, Lima")
        XCTAssertFalse(l.joined().contains("Excavación"), "La descripción no va en el sello")

        var sin = FotoGeo(archivo: "b.jpg", fechaCaptura: Date())
        sin.fechaEditada = Date(timeIntervalSince1970: 0)
        let ls = GeoSello.lineas(sin, zona: TimeZone(identifier: "UTC")!).map(\.texto)
        XCTAssertEqual(ls, ["01/01/1970 00:00:00 (UTC+00:00)", "Sin ubicación GPS"], "Usa la fecha editada")
    }

    // MARK: Derivado sellado

    private func fotoEnDisco(_ w: Int, _ h: Int, aspecto: GeoAspect = .r43, claro: Bool = false) throws -> (FotoGeo, URL) {
        let gps = DatosGPS(lat: -12.046822, lon: -77.042755, altitud: 150, precision: 4, rumbo: 90)
        let f = try GeoArchivo.escribirFoto(datos: jpeg(w, h, claro: claro), dir: dir, fecha: Date(), gps: gps, aspecto: aspecto, origen: "test")
        return (f, dir.appending(path: "fotos").appending(path: f.archivo))
    }

    func testSelladaMideLoMismoQueElRecorte() throws {
        for (w, h, a) in [(1600, 1200, GeoAspect.r43), (1200, 1600, .r43), (1600, 1200, .r169), (1000, 1000, .r11)] {
            let (f, original) = try fotoEnDisco(w, h, aspecto: a)
            let esperado = GeoImagen.tamanoSalida(original: CGSize(width: w, height: h), recorte: f.recorte, ladoLargo: 2560)
            let u = try XCTUnwrap(GeoSello.derivado(f, original: original))
            XCTAssertEqual(tamano(u), esperado, "\(w)×\(h) \(a)")
            XCTAssertNotEqual(u, original)
        }
    }

    func testOriginalIntacto() throws {
        let (f, original) = try fotoEnDisco(1600, 1200)
        let antes = try Data(contentsOf: original)
        _ = GeoSello.derivado(f, original: original)
        XCTAssertEqual(try Data(contentsOf: original), antes)
    }

    func testCacheSeRegeneraAlEditarLaFecha() throws {
        var (f, original) = try fotoEnDisco(1600, 1200)
        let a = try XCTUnwrap(GeoSello.derivado(f, original: original))
        XCTAssertEqual(GeoSello.derivado(f, original: original), a, "Misma clave → misma caché")
        f.fechaEditada = f.fechaCaptura.addingTimeInterval(-3600)
        let b = try XCTUnwrap(GeoSello.derivado(f, original: original))
        XCTAssertNotEqual(a, b)
        XCTAssertFalse(FileManager.default.fileExists(atPath: a.path), "La versión vieja se borra")
        XCTAssertTrue(FileManager.default.fileExists(atPath: b.path))
        // Un logo nuevo también cambia la clave.
        let logo = GeoSello.urlLogo(dir: dir, tipo: .obra)
        try FileManager.default.createDirectory(at: logo.deletingLastPathComponent(), withIntermediateDirectories: true)
        try XCTUnwrap(GeoSello.logoSintetico("AB", color: .orange, circular: false)).write(to: logo)
        XCTAssertNotEqual(GeoSello.derivado(f, original: original), b)
    }

    func testSelloCambiaLaZonaInferiorYNoElCentro() throws {
        let (f, original) = try fotoEnDisco(1600, 1200)
        let mapa = GeoSello.urlMapa(dir: dir, foto: f.id)
        try FileManager.default.createDirectory(at: mapa.deletingLastPathComponent(), withIntermediateDirectories: true)
        try XCTUnwrap(GeoSello.mapaSintetico(semilla: 1, rumbo: 45)).write(to: mapa)
        let r = GeoSello.recursos(original: original, foto: f)
        XCTAssertNotNil(r.mapa)
        let img = try XCTUnwrap(GeoImagen.recortada(original, recorte: f.recorte, ladoLargo: nil))
        let d = GeoSello.disposicion(tamano: CGSize(width: img.width, height: img.height), foto: f, recursos: r)
        let m = try XCTUnwrap(d.mapa)
        XCTAssertLessThan(m.minX, d.texto.minX, "Mapa a la izquierda del texto")
        XCTAssertEqual(m.maxY, CGFloat(img.height) - (GeoSello.margenU * CGFloat(min(img.width, img.height)) / 100).rounded(), accuracy: 1)
        XCTAssertGreaterThan(d.texto.minY, CGFloat(img.height) * 0.6, "El sello es compacto, abajo")
        XCTAssertLessThan(d.texto.maxX, CGFloat(img.width))
        XCTAssertNil(d.logos)
    }

    func testVeloSoloSobreFondoClaro() {
        XCTAssertEqual(GeoSello.opacidadVelo(lum: 0.05, recargado: 0), 0)
        let a = GeoSello.opacidadVelo(lum: 0.9, recargado: 0)
        XCTAssertGreaterThan(a, 0.3)
        XCTAssertLessThanOrEqual(a, GeoSello.maxVelo)
        XCTAssertGreaterThan(GeoSello.contraste(1, 0.16), 4.5)
    }

    func testExportarConSelloMantieneTamano() throws {
        let (f, original) = try fotoEnDisco(1600, 1200, claro: true)
        let con = try XCTUnwrap(GeoImagen.exportar(original, foto: f, calidad: .maxima, sello: true))
        let sin = try XCTUnwrap(GeoImagen.exportar(original, foto: f, calidad: .maxima, sello: false))
        let src1 = try XCTUnwrap(CGImageSourceCreateWithData(con as CFData, nil))
        let src2 = try XCTUnwrap(CGImageSourceCreateWithData(sin as CFData, nil))
        XCTAssertEqual(GeoMetadata.tamanoOrientado(src1), GeoMetadata.tamanoOrientado(src2))
        XCTAssertNotNil(GeoMetadata.leerGPS(con), "La exportación sellada conserva el GPS")
    }
}
