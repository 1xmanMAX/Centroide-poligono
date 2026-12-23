import XCTest
import ImageIO
import PDFKit
@testable import EscanerProMax

final class GeoTests: XCTestCase {
    private var dir: URL!

    override func setUpWithError() throws {
        dir = FileManager.default.temporaryDirectory.appending(path: "GeoTests-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    }

    override func tearDownWithError() throws {
        try? FileManager.default.removeItem(at: dir)
    }

    // MARK: Ayudas

    private func jpeg(_ w: Int, _ h: Int, calidad: CGFloat = 0.9) -> Data {
        let f = UIGraphicsImageRendererFormat()
        f.scale = 1
        f.opaque = true
        let r = UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: f)
        return r.jpegData(withCompressionQuality: calidad) { ctx in
            UIColor.systemTeal.setFill(); ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
            UIColor.brown.setFill(); ctx.fill(CGRect(x: 0, y: h / 2, width: w, height: h / 2))
        }
    }

    private func tamano(_ d: Data) -> CGSize {
        let src = CGImageSourceCreateWithData(d as CFData, nil)!
        return GeoMetadata.tamanoOrientado(src)
    }

    private let lima = DatosGPS(lat: -12.046374, lon: -77.042793, altitud: 154, precision: 4, rumbo: 90)

    private func foto(_ w: Int, _ h: Int, aspecto: GeoAspect = .r43, gps: DatosGPS? = nil) throws -> (FotoGeo, URL) {
        let f = try GeoArchivo.escribirFoto(datos: jpeg(w, h), dir: dir, fecha: Date(timeIntervalSince1970: 1_797_000_000),
                                            gps: gps ?? lima, aspecto: aspecto, origen: "prueba")
        return (f, dir.appending(path: "fotos").appending(path: f.archivo))
    }

    // MARK: EXIF / GPS
    // EXIF guarda los minutos con 4 decimales (≈ 0,2 m): tolerancia 3e-6°. El índice conserva la precisión completa.

    func testEXIFGPSEscritoYLeido() throws {
        let fecha = Date(timeIntervalSince1970: 1_797_000_000)
        let datos = GeoMetadata.conMetadatos(jpeg(800, 600), gps: lima, fecha: fecha)
        let g = try XCTUnwrap(GeoMetadata.leerGPS(datos))
        XCTAssertEqual(g.lat, lima.lat, accuracy: 3e-6)
        XCTAssertEqual(g.lon, lima.lon, accuracy: 3e-6)
        XCTAssertEqual(g.altitud ?? 0, 154, accuracy: 0.01)
        XCTAssertEqual(g.precision ?? 0, 4, accuracy: 0.01)
        XCTAssertEqual(g.rumbo ?? 0, 90, accuracy: 0.01)
        let src = try XCTUnwrap(CGImageSourceCreateWithData(datos as CFData, nil))
        let leida = try XCTUnwrap(GeoMetadata.leerFecha(src))
        XCTAssertEqual(leida.timeIntervalSince1970, fecha.timeIntervalSince1970, accuracy: 1)
        XCTAssertEqual(tamano(datos), CGSize(width: 800, height: 600), "La resolución no cambia")
    }

    func testHemisferioNorteYEste() throws {
        let g0 = DatosGPS(lat: 40.416775, lon: 3.70379, altitud: -5, precision: nil, rumbo: nil)
        let d = GeoMetadata.conMetadatos(jpeg(200, 100), gps: g0, fecha: Date())
        let g = try XCTUnwrap(GeoMetadata.leerGPS(d))
        XCTAssertEqual(g.lat, 40.416775, accuracy: 3e-6)
        XCTAssertEqual(g.lon, 3.70379, accuracy: 3e-6)
        XCTAssertEqual(g.altitud ?? 0, -5, accuracy: 0.01)
    }

    func testOriginalSeGuardaCompletoConGPS() throws {
        let (f, url) = try foto(1600, 1200)
        XCTAssertEqual(f.ancho, 1600)
        XCTAssertEqual(f.alto, 1200)
        XCTAssertEqual(f.orientacion, .horizontal)
        XCTAssertNotNil(GeoMetadata.leerGPS(url: url))
        XCTAssertEqual(tamano(try Data(contentsOf: url)), CGSize(width: 1600, height: 1200))
    }

    // MARK: Recorte y redimensionado

    func testRecorte43HorizontalYVertical() {
        let h = RecorteGeo.centrado(tamano: CGSize(width: 4000, height: 2250), aspecto: .r43)
        XCTAssertEqual(h.ancho, 0.75, accuracy: 1e-9)
        XCTAssertEqual(h.alto, 1, accuracy: 1e-9)
        XCTAssertEqual(h.x, 0.125, accuracy: 1e-9)
        XCTAssertEqual(h.enPixeles(CGSize(width: 4000, height: 2250)).size, CGSize(width: 3000, height: 2250))

        let v = RecorteGeo.centrado(tamano: CGSize(width: 2250, height: 4000), aspecto: .r43)
        XCTAssertEqual(v.ancho, 1, accuracy: 1e-9)
        XCTAssertEqual(v.alto, 0.75, accuracy: 1e-9)
        XCTAssertEqual(v.y, 0.125, accuracy: 1e-9)
        XCTAssertEqual(v.enPixeles(CGSize(width: 2250, height: 4000)).size, CGSize(width: 2250, height: 3000))

        XCTAssertTrue(RecorteGeo.centrado(tamano: CGSize(width: 4000, height: 3000), aspecto: .r43).esCompleto)
        XCTAssertTrue(RecorteGeo.centrado(tamano: CGSize(width: 3000, height: 4000), aspecto: .r43).esCompleto)
        XCTAssertEqual(RecorteGeo.centrado(tamano: CGSize(width: 4000, height: 3000), aspecto: .r11).ancho, 0.75, accuracy: 1e-9)
        XCTAssertTrue(RecorteGeo.centrado(tamano: CGSize(width: 4000, height: 2250), aspecto: .libre).esCompleto)
    }

    func testExportarHDLadoLargo2560() throws {
        let (f, url) = try foto(4000, 3000)
        let d = try XCTUnwrap(GeoImagen.exportar(url, foto: f, calidad: .hd, sello: false))
        XCTAssertEqual(tamano(d), CGSize(width: 2560, height: 1920))
        XCTAssertNotNil(GeoMetadata.leerGPS(d), "La exportación conserva el GPS")
    }

    func testExportarHDConRecorte169() throws {
        let (fh, uh) = try foto(4000, 2250)
        XCTAssertEqual(tamano(try XCTUnwrap(GeoImagen.exportar(uh, foto: fh, calidad: .hd, sello: true))), CGSize(width: 2560, height: 1920))
        let (fv, uv) = try foto(2250, 4000)
        XCTAssertEqual(fv.orientacion, .vertical)
        XCTAssertEqual(tamano(try XCTUnwrap(GeoImagen.exportar(uv, foto: fv, calidad: .hd, sello: false))), CGSize(width: 1920, height: 2560))
        XCTAssertEqual(tamano(try XCTUnwrap(GeoImagen.exportar(uv, foto: fv, calidad: .ligera, sello: false))), CGSize(width: 960, height: 1280))
        XCTAssertEqual(tamano(try XCTUnwrap(GeoImagen.exportar(uv, foto: fv, calidad: .maxima, sello: false))), CGSize(width: 2250, height: 3000))
    }

    func testFotoPequenaNoSeAmplia() throws {
        let (f, url) = try foto(1200, 900)
        XCTAssertEqual(tamano(try XCTUnwrap(GeoImagen.exportar(url, foto: f, calidad: .hd, sello: false))), CGSize(width: 1200, height: 900))
    }

    // MARK: Textos

    func testFormatoGMS() {
        XCTAssertEqual(GeoFormato.gms(-12.046139, esLatitud: true), "12°02'46.1\"S")
        XCTAssertEqual(GeoFormato.gms(-77.042793, esLatitud: false), "077°02'34.1\"W")
        XCTAssertEqual(GeoFormato.gms(40.5, esLatitud: true), "40°30'00.0\"N")
        XCTAssertEqual(GeoFormato.decimal(-12.046374, -77.042793), "-12.046374, -77.042793")
    }

    func testTextoDelSello() {
        var f = FotoGeo(archivo: "a.jpg", fechaCaptura: Date())
        f.lat = -12.046374; f.lon = -77.042793; f.precision = 4.2
        f.direccion = "Av. Central 1234, Lima"
        f.descripcion = "Excavación tramo A"
        let l = GeoFormato.lineasSello(f)
        XCTAssertEqual(l.count, 4)
        XCTAssertEqual(l[0], GeoFormato.fechaHora(f.fecha))
        XCTAssertTrue(l[1].contains("-12.046374, -77.042793"))
        XCTAssertTrue(l[1].contains("12°02'46.9\"S"))
        XCTAssertTrue(l[1].contains("±4 m"))
        XCTAssertEqual(l[2], "Av. Central 1234, Lima")
        XCTAssertEqual(l[3], "Excavación tramo A")

        var sin = FotoGeo(archivo: "b.jpg", fechaCaptura: Date())
        sin.fechaEditada = Date(timeIntervalSince1970: 0)
        let ls = GeoFormato.lineasSello(sin)
        XCTAssertEqual(ls, [GeoFormato.fechaHora(Date(timeIntervalSince1970: 0)), "Sin ubicación GPS"], "Usa la fecha editada")
    }

    func testEtiquetasDeUnaPalabra() {
        XCTAssertEqual(EtiquetaGeo.normalizar("  Nivelación final "), "nivelación")
        XCTAssertEqual(EtiquetaGeo.normalizar("#Drenaje!"), "drenaje")
        XCTAssertNil(EtiquetaGeo.normalizar("   "))
        XCTAssertTrue(EtiquetaGeo.iguales("Nivelacion", "nivelación"))
    }

    // MARK: KML / GPX / CSV

    private func muestras() -> [FotoGeo] {
        var a = FotoGeo(archivo: "a.jpg", fechaCaptura: Date(timeIntervalSince1970: 1_797_000_000))
        a.lat = -12.046374; a.lon = -77.042793; a.altitud = 154
        a.descripcion = "Zanja \"A\", tramo <1> & más"
        a.etiqueta = "tierras"
        var b = FotoGeo(archivo: "b.jpg", fechaCaptura: Date(timeIntervalSince1970: 1_797_003_600))
        b.lat = -12.0465; b.lon = -77.0426
        b.direccion = "Av. Central, Lima"
        let c = FotoGeo(archivo: "c.jpg", fechaCaptura: Date(timeIntervalSince1970: 1_797_007_200)) // sin GPS
        return [a, b, c]
    }

    private final class Contador: NSObject, XMLParserDelegate {
        var elementos: [String: Int] = [:]
        var textos: [String: [String]] = [:]
        private var actual = ""
        private var buffer = ""
        func parser(_ parser: XMLParser, didStartElement e: String, namespaceURI: String?, qualifiedName: String?, attributes: [String: String] = [:]) {
            elementos[e, default: 0] += 1
            actual = e; buffer = ""
        }
        func parser(_ parser: XMLParser, foundCharacters string: String) { buffer += string }
        func parser(_ parser: XMLParser, didEndElement e: String, namespaceURI: String?, qualifiedName: String?) {
            textos[e, default: []].append(buffer.trimmingCharacters(in: .whitespacesAndNewlines))
            buffer = ""
        }
    }

    private func analizar(_ s: String) throws -> Contador {
        let p = XMLParser(data: Data(s.utf8))
        let c = Contador()
        p.delegate = c
        XCTAssertTrue(p.parse(), "XML válido: \(p.parserError?.localizedDescription ?? "")")
        return c
    }

    func testKMLValido() throws {
        let c = try analizar(GeoExport.kml(muestras(), proyecto: "Obra & Co"))
        XCTAssertEqual(c.elementos["kml"], 1)
        XCTAssertEqual(c.elementos["Placemark"], 2, "Las fotos sin GPS no salen")
        XCTAssertEqual(c.textos["coordinates"]?.first, "-77.0427930,-12.0463740,154.0")
        XCTAssertEqual(c.textos["name"]?.first, "Obra & Co")
        XCTAssertTrue(c.textos["description"]?.first?.contains("Zanja \"A\", tramo <1> & más") == true)
    }

    func testGPXValido() throws {
        let s = GeoExport.gpx(muestras(), proyecto: "Obra")
        let c = try analizar(s)
        XCTAssertEqual(c.elementos["gpx"], 1)
        XCTAssertEqual(c.elementos["wpt"], 2)
        XCTAssertEqual(c.elementos["ele"], 1)
        XCTAssertTrue(s.contains("lat=\"-12.0463740\" lon=\"-77.0427930\""))
    }

    func testCSVValido() {
        let s = GeoExport.csv(muestras())
        XCTAssertTrue(s.hasPrefix("\u{FEFF}"))
        let filas = s.dropFirst().components(separatedBy: "\r\n").filter { !$0.isEmpty }
        XCTAssertEqual(filas.count, 4)
        XCTAssertEqual(filas[0].split(separator: ",").count, GeoExport.cabeceraCSV.count)
        XCTAssertTrue(filas[1].contains("\"Zanja \"\"A\"\", tramo <1> & más\""), "Comillas y comas escapadas")
        XCTAssertTrue(filas[1].contains("-12.0463740,-77.0427930"))
        XCTAssertTrue(filas[3].hasPrefix("3,"))
        XCTAssertTrue(filas[3].contains(",,,"), "Sin GPS: coordenadas vacías")
    }

    // MARK: Índice

    func testIndiceRecuperaFotoNoIndexada() throws {
        let p = ProyectoGeo(nombre: "Obra")
        let (f1, _) = try foto(400, 300)
        try GeoArchivo.guardar(IndiceGeo(proyecto: p, fotos: [f1]), en: dir)
        // La app se cerró justo después de escribir la segunda imagen y antes de actualizar el índice.
        let (f2, _) = try foto(300, 400)
        let ind = try XCTUnwrap(GeoArchivo.cargar(dir: dir))
        XCTAssertEqual(ind.proyecto.nombre, "Obra")
        XCTAssertEqual(Set(ind.fotos.map(\.id)), [f1.id, f2.id])
        let rec = try XCTUnwrap(ind.fotos.first { $0.id == f2.id })
        XCTAssertEqual(rec.lat ?? 0, lima.lat, accuracy: 3e-6, "Se reconstruye desde el EXIF")
        XCTAssertEqual(rec.orientacion, .vertical)
    }

    func testIndiceDanadoUsaRespaldo() throws {
        var ind = IndiceGeo(proyecto: ProyectoGeo(nombre: "Lote 4", etiquetas: ["tierras"]))
        try GeoArchivo.guardar(ind, en: dir)
        let (f, _) = try foto(400, 300)
        ind.fotos = [f]
        try GeoArchivo.guardar(ind, en: dir)
        try Data("{ esto no es JSON".utf8).write(to: dir.appending(path: GeoArchivo.nombreIndice))
        let r = try XCTUnwrap(GeoArchivo.cargar(dir: dir))
        XCTAssertEqual(r.proyecto.nombre, "Lote 4")
        XCTAssertEqual(r.proyecto.etiquetas, ["tierras"])
        XCTAssertEqual(r.fotos.map(\.id), [f.id], "La última foto no se pierde")
    }

    func testIndiceTolerante() throws {
        let json = """
        {"proyecto":{"id":"00000000-0000-4000-8000-000000000009","nombre":"Viejo"},
         "fotos":[{"archivo":"x.jpg","lat":-12.5},{"sin":"archivo"},{"archivo":"y.jpg","recorte":"roto"}]}
        """
        let ind = try JSONDecoder().decode(IndiceGeo.self, from: Data(json.utf8))
        XCTAssertEqual(ind.proyecto.nombre, "Viejo")
        XCTAssertEqual(ind.fotos.map(\.archivo), ["x.jpg", "y.jpg"])
        XCTAssertEqual(ind.fotos[0].lat, -12.5)
        XCTAssertEqual(ind.fotos[1].recorte, RecorteGeo())
    }

    // MARK: PDF y ZIP

    func testPDFPanelNumeroDePaginas() throws {
        var pares: [(FotoGeo, URL)] = []
        for i in 0..<5 { pares.append(try foto(i % 2 == 0 ? 800 : 600, i % 2 == 0 ? 600 : 800)) }
        XCTAssertEqual(GeoExport.paginasPanel(fotos: 5, porPagina: 2), 3)
        XCTAssertEqual(GeoExport.paginasPanel(fotos: 5, porPagina: 4), 2)
        XCTAssertEqual(GeoExport.paginasPanel(fotos: 4, porPagina: 4), 1)
        for (porPagina, esperadas) in [(2, 3), (4, 2)] {
            let u = dir.appending(path: "panel\(porPagina).pdf")
            try GeoExport.pdfPanel(fotos: pares, proyecto: "Obra Av. Central", porPagina: porPagina, sello: true, destino: u)
            let doc = try XCTUnwrap(PDFDocument(url: u))
            XCTAssertEqual(doc.pageCount, esperadas)
            XCTAssertTrue(doc.page(at: 0)?.string?.contains("Obra Av. Central") == true)
            XCTAssertTrue(doc.page(at: 0)?.string?.contains("Foto 1") == true)
        }
    }

    func testZipYCRC() throws {
        XCTAssertEqual(ZipGeo.crc32(Data("123456789".utf8)), 0xCBF43926)
        let u = dir.appending(path: "a.zip")
        var z = try ZipGeo(destino: u)
        try z.agregar("Obra/001.jpg", datos: jpeg(50, 50))
        try z.agregar("Obra/puntos.csv", datos: Data("a,b\r\n".utf8))
        try z.cerrar()
        let d = try Data(contentsOf: u)
        XCTAssertEqual(Array(d.prefix(4)), [0x50, 0x4b, 0x03, 0x04])
        XCTAssertEqual(ZipGeo.numeroEntradas(d), 2)
    }

    func testAgruparMapa() {
        let m = muestras()
        XCTAssertEqual(GeoAgrupar.grupos(m, celda: 0.01).count, 1)
        XCTAssertEqual(GeoAgrupar.grupos(m, celda: 0.00001).count, 2)
        XCTAssertNotNil(GeoAgrupar.region(m))
    }
}
