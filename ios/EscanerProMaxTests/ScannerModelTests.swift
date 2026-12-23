import XCTest
@testable import EscanerProMax

@MainActor
final class ScannerModelTests: XCTestCase {
    private func raizTemporal() -> URL {
        FileManager.default.temporaryDirectory.appending(path: "pruebas-docs-\(UUID().uuidString)")
    }

    private func imagen(_ t: String = "PRUEBA") -> UIImage {
        Demo.imagenDocumento(titulo: t, lineas: 4, tamano: CGSize(width: 300, height: 420))
    }

    func testGuardarYLeerIndice() {
        let raiz = raizTemporal()
        let s = DocumentStore(raiz: raiz)
        let d = s.crear(nombre: "Prueba", imagenes: [imagen(), imagen("B")], filtro: .byn,
                        recortes: [.margen(0.1)], textos: ["hola mundo"])
        XCTAssertEqual(d.paginas.count, 2)
        XCTAssertTrue(FileManager.default.fileExists(atPath: s.urlOriginal(d.id, d.paginas[0]).path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: s.urlIndice.path))

        let s2 = DocumentStore(raiz: raiz)
        XCTAssertEqual(s2.documentos.count, 1)
        let l = s2.documentos[0]
        XCTAssertEqual(l.id, d.id)
        XCTAssertEqual(l.nombre, "Prueba")
        XCTAssertEqual(l.paginas.map(\.id), d.paginas.map(\.id))
        XCTAssertEqual(l.paginas[0].filtro, .byn)
        XCTAssertEqual(l.paginas[0].recorte, .margen(0.1))
        XCTAssertNil(l.paginas[1].recorte)
        XCTAssertEqual(l.paginas[0].textoOCR, "hola mundo")
        let indice = FileStore.leerJSON(IndiceDocumentos.self, de: s.urlIndice)
        XCTAssertEqual(indice?.version, IndiceDocumentos.versionActual)
    }

    func testMigracionDesdeV0() throws {
        let raiz = raizTemporal()
        try FileManager.default.createDirectory(at: raiz, withIntermediateDirectories: true)
        let id = UUID()
        // v0: array suelto, sin versión y con campos que faltan o desconocidos.
        let json = """
        [{"id":"\(id.uuidString)","nombre":"Viejo","paginas":[{"archivo":"a.jpg","filtro":"inexistente"},{"archivo":"b.jpg","rotacion":-90}]}]
        """
        try json.data(using: .utf8)!.write(to: DocumentStore.urlIndice(en: raiz))
        let s = DocumentStore(raiz: raiz)
        XCTAssertEqual(s.documentos.count, 1)
        let d = try XCTUnwrap(s.documentos.first)
        XCTAssertEqual(d.id, id)
        XCTAssertEqual(d.paginas.count, 2)
        XCTAssertEqual(d.paginas[0].filtro, .auto)
        XCTAssertEqual(d.paginas[0].contraste, 1)
        XCTAssertEqual(d.paginas[1].rotacion, 270)
        XCTAssertFalse(d.favorito)
        // Tras migrar, el índice queda en el formato nuevo.
        let indice = FileStore.leerJSON(IndiceDocumentos.self, de: s.urlIndice)
        XCTAssertEqual(indice?.version, IndiceDocumentos.versionActual)
        XCTAssertEqual(indice?.documentos.first?.nombre, "Viejo")
    }

    func testBusquedaIncluyeOCR() {
        var d = Documento(nombre: "Escaneo 1")
        d.etiquetas = ["Hogar"]
        d.paginas = [Pagina(archivo: "x.jpg", textoOCR: "Factura de la luz, total 84,30 €")]
        XCTAssertTrue(d.coincide("luz"))
        XCTAssertTrue(d.coincide("LUZ"))
        XCTAssertTrue(d.coincide("hogar"))
        XCTAssertTrue(d.coincide(""))
        XCTAssertFalse(d.coincide("gas"))
    }

    func testReordenarUnirYBorrar() {
        let s = DocumentStore(raiz: raizTemporal())
        let a = s.crear(nombre: "A", imagenes: [imagen("1"), imagen("2"), imagen("3")])
        let ids = a.paginas.map(\.id)
        s.mover(pagina: ids[2], antesDe: ids[0], en: a.id)
        XCTAssertEqual(s.documento(a.id)?.paginas.map(\.id), [ids[2], ids[0], ids[1]])
        s.moverPaginas(en: a.id, desde: [0], hasta: 3)
        XCTAssertEqual(s.documento(a.id)?.paginas.map(\.id), [ids[0], ids[1], ids[2]])

        let b = s.crear(nombre: "B", imagenes: [imagen("4")])
        let u = s.unir([a.id, b.id], nombre: "Unido")
        XCTAssertEqual(u?.paginas.count, 4)
        XCTAssertEqual(s.documentos.count, 3)
        if let u, let p = u.paginas.last {
            XCTAssertTrue(FileManager.default.fileExists(atPath: s.urlOriginal(u.id, p).path))
        }

        s.eliminarPagina(ids[1], de: a.id)
        XCTAssertEqual(s.documento(a.id)?.paginas.count, 2)
        s.eliminar([a.id])
        XCTAssertNil(s.documento(a.id))
        XCTAssertFalse(FileManager.default.fileExists(atPath: s.raiz.appending(path: a.id.uuidString).path))
    }

    func testRenombrarYFavorito() {
        let s = DocumentStore(raiz: raizTemporal())
        let a = s.crear(nombre: "A", imagenes: [imagen()])
        s.renombrar(a.id, a: "  Nuevo  ")
        XCTAssertEqual(s.documento(a.id)?.nombre, "Nuevo")
        XCTAssertEqual(s.documento(a.id)?.nombreAutomatico, false)
        s.alternarFavorito(a.id)
        XCTAssertEqual(s.documento(a.id)?.favorito, true)
        s.rotar(pagina: a.paginas[0].id, en: a.id)
        s.rotar(pagina: a.paginas[0].id, en: a.id, grados: -180)
        XCTAssertEqual(s.documento(a.id)?.paginas[0].rotacion, 270)
    }

    func testAplicarATodas() {
        let s = DocumentStore(raiz: raizTemporal())
        let a = s.crear(nombre: "A", imagenes: [imagen(), imagen()], recortes: [.margen(0.2)])
        var m = a.paginas[1]
        m.filtro = .tinta
        m.brillo = 0.3
        s.aplicarATodas(m, en: a.id)
        let d = s.documento(a.id)!
        XCTAssertEqual(d.paginas.map(\.filtro), [.tinta, .tinta])
        XCTAssertEqual(d.paginas[0].brillo, 0.3)
        XCTAssertEqual(d.paginas[0].recorte, .margen(0.2), "el recorte de cada página se conserva")
    }

    func testRenderNoDestructivoConCache() {
        let s = DocumentStore(raiz: raizTemporal())
        let a = s.crear(nombre: "A", imagenes: [imagen()], filtro: .original)
        var p = a.paginas[0]
        let dir = s.carpeta(a.id)
        let img1 = ScanRender.imagen(pagina: p, carpeta: dir, maxLado: 200)
        XCTAssertNotNil(img1)
        XCTAssertTrue(FileManager.default.fileExists(atPath: ScanRender.urlCache(p, carpeta: dir, maxLado: 200).path))
        let k1 = ScanRender.clave(p)
        p.filtro = .byn
        XCTAssertNotEqual(ScanRender.clave(p), k1)
        XCTAssertEqual(ScanRender.clave(p), ScanRender.clave(p), "la clave es estable")
        _ = ScanRender.imagen(pagina: p, carpeta: dir, maxLado: 200)
        // El original no se toca nunca.
        XCTAssertTrue(FileManager.default.fileExists(atPath: s.urlOriginal(a.id, p).path))
        // Solo queda en caché la versión vigente.
        let cache = (try? FileManager.default.contentsOfDirectory(atPath: ScanRender.carpetaCache(dir).path)) ?? []
        XCTAssertEqual(cache.filter { $0.hasPrefix(p.id.uuidString) }.count, 1)
    }

    func testMapeoDeRotacionDelRecorte() {
        let p = PuntoN(x: 0.2, y: 0.1)
        for r in [0, 90, 180, 270] {
            let ida = RecorteView.aPantalla(p, rotacion: r)
            let vuelta = RecorteView.aOriginal(ida, rotacion: r)
            XCTAssertEqual(vuelta.x, p.x, accuracy: 1e-9)
            XCTAssertEqual(vuelta.y, p.y, accuracy: 1e-9)
        }
        // Girando 90° a la derecha, la esquina superior izquierda pasa a la superior derecha.
        let e = RecorteView.aPantalla(PuntoN(x: 0, y: 0), rotacion: 90)
        XCTAssertEqual(e.x, 1)
        XCTAssertEqual(e.y, 0)
    }

    func testCuadrilatero() {
        XCTAssertTrue(Cuadrilatero.completo.esCompleto)
        XCTAssertFalse(Cuadrilatero.margen(0.1).esCompleto)
        XCTAssertEqual(Cuadrilatero.completo.area, 1, accuracy: 1e-9)
        XCTAssertEqual(Cuadrilatero.margen(0.25).area, 0.25, accuracy: 1e-9)
        XCTAssertNil(ScanVision.valido(.completo))
        XCTAssertNil(ScanVision.valido(.margen(0.4)))
        XCTAssertNotNil(ScanVision.valido(.margen(0.1)))
    }
}
