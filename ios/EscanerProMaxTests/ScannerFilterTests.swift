import XCTest
import CoreImage
@testable import EscanerProMax

final class ScannerFilterTests: XCTestCase {
    /// Imagen de prueba a escala 1: fondo gris con degradado (sombra) y barras negras de «texto».
    static func imagenSombra(_ tam: CGSize = CGSize(width: 600, height: 800)) -> CGImage {
        let f = UIGraphicsImageRendererFormat()
        f.scale = 1
        f.opaque = true
        return UIGraphicsImageRenderer(size: tam, format: f).image { ctx in
            for y in stride(from: 0, to: Int(tam.height), by: 4) {
                let g = 0.82 - 0.3 * CGFloat(y) / tam.height     // de 0,82 arriba a 0,52 abajo
                UIColor(white: g, alpha: 1).setFill()
                ctx.fill(CGRect(x: 0, y: CGFloat(y), width: tam.width, height: 4))
            }
            UIColor(white: 0.05, alpha: 1).setFill()
            for i in 0..<8 { ctx.fill(CGRect(x: 60, y: 80 + CGFloat(i) * 80, width: 420, height: 14)) }
            UIColor.red.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 40, height: 40))
        }.cgImage!
    }

    /// RGB (0…255) de un píxel (origen arriba-izquierda).
    static func pixel(_ cg: CGImage, _ x: Int, _ y: Int) -> (Int, Int, Int) {
        var datos = [UInt8](repeating: 0, count: 4)
        let ctx = CGContext(data: &datos, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4,
                            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        ctx.draw(cg, in: CGRect(x: -x, y: y - cg.height + 1, width: cg.width, height: cg.height))
        return (Int(datos[0]), Int(datos[1]), Int(datos[2]))
    }

    func testCadaFiltroConservaElTamano() throws {
        let cg = Self.imagenSombra()
        let ci = CIImage(cgImage: cg)
        for f in ScanFilter.allCases {
            let out = try XCTUnwrap(ScanFilterEngine.uiImage(ScanFilterEngine.aplicar(f, a: ci))?.cgImage, f.nombre)
            XCTAssertEqual(out.width, cg.width, f.nombre)
            XCTAssertEqual(out.height, cg.height, f.nombre)
        }
    }

    func testTodosLosFiltrosTienenNombreEIcono() {
        XCTAssertEqual(ScanFilter.allCases.count, 12)
        for f in ScanFilter.allCases {
            XCTAssertFalse(f.nombre.isEmpty)
            XCTAssertNotNil(UIImage(systemName: f.icono), f.icono)
            XCTAssertFalse(f.descripcion.isEmpty)
        }
    }

    func testSinSombrasBlanqueaFondoYConservaTexto() throws {
        let cg = Self.imagenSombra()
        let out = try XCTUnwrap(ScanFilterEngine.uiImage(ScanFilterEngine.aplicar(.sinSombras, a: CIImage(cgImage: cg)))?.cgImage)
        let fondoAbajo = Self.pixel(out, 550, 760)       // zona más oscura del original (≈ 0,53)
        let texto = Self.pixel(out, 200, 87)
        XCTAssertLessThan(Self.pixel(cg, 550, 760).0, 150, "el original tiene sombra")
        XCTAssertGreaterThan(fondoAbajo.0, 225, "el fondo en sombra queda casi blanco")
        XCTAssertLessThan(texto.0, 90, "el texto sigue oscuro")
    }

    func testByNEsBinario() throws {
        let cg = Self.imagenSombra()
        let out = try XCTUnwrap(ScanFilterEngine.uiImage(ScanFilterEngine.aplicar(.byn, a: CIImage(cgImage: cg)))?.cgImage)
        for (x, y) in [(550, 760), (300, 30), (200, 87), (100, 167)] {
            let p = Self.pixel(out, x, y)
            XCTAssertTrue(p.0 < 30 || p.0 > 225, "B/N en (\(x),\(y)) = \(p.0)")
        }
        XCTAssertGreaterThan(Self.pixel(out, 550, 760).0, 225)
        XCTAssertLessThan(Self.pixel(out, 200, 87).0, 30)
    }

    func testRotacionHoraria() throws {
        let cg = Self.imagenSombra()
        let r = ScanFilterEngine.rotar(CIImage(cgImage: cg), 90)
        let out = try XCTUnwrap(ScanFilterEngine.uiImage(r)?.cgImage)
        XCTAssertEqual(out.width, 800)
        XCTAssertEqual(out.height, 600)
        // El cuadrado rojo (arriba-izquierda) acaba arriba-derecha.
        let p = Self.pixel(out, 780, 20)
        XCTAssertGreaterThan(p.0, 200)
        XCTAssertLessThan(p.1, 60)
    }

    func testRecortePerspectiva() throws {
        let cg = Self.imagenSombra()
        let r = ScanFilterEngine.recortar(CIImage(cgImage: cg), .margen(0.25))
        let out = try XCTUnwrap(ScanFilterEngine.uiImage(r)?.cgImage)
        XCTAssertEqual(Double(out.width), 300, accuracy: 3)
        XCTAssertEqual(Double(out.height), 400, accuracy: 3)
    }

    func testPipelineCompleto() throws {
        let cg = Self.imagenSombra()
        var p = Pagina(archivo: "x.jpg", filtro: .documento, rotacion: 270)
        p.recorte = .margen(0.1)
        p.brillo = 0.2
        p.contraste = 1.3
        let out = try XCTUnwrap(ScanFilterEngine.uiImage(ScanFilterEngine.procesar(CIImage(cgImage: cg), pagina: p))?.cgImage)
        XCTAssertEqual(Double(out.width), 640, accuracy: 3)
        XCTAssertEqual(Double(out.height), 480, accuracy: 3)
    }

    func testEscalarLimitaElLadoLargo() {
        let ci = CIImage(cgImage: Self.imagenSombra())
        let e = ScanFilterEngine.escalar(ci, maxLado: 200).extent
        XCTAssertEqual(Double(max(e.width, e.height)), 200, accuracy: 1)
        XCTAssertEqual(ScanFilterEngine.escalar(ci, maxLado: 2000).extent, ci.extent)
    }
}
