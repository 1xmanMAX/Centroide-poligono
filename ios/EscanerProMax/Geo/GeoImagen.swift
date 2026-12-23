import SwiftUI
import ImageIO
import UniformTypeIdentifiers

/// Imágenes de Foto GPS: carga reducida, recorte, sello y compresión al exportar. El original nunca se toca.
enum GeoImagen {
    /// Imagen orientada con el lado largo ≤ `maximo` (decodificación reducida de ImageIO).
    static func cargar(_ url: URL, maximo: CGFloat) -> CGImage? {
        guard let src = CGImageSourceCreateWithURL(url as CFURL, [kCGImageSourceShouldCache: false] as CFDictionary) else { return nil }
        return cargar(src, maximo: maximo)
    }

    static func cargar(_ src: CGImageSource, maximo: CGFloat) -> CGImage? {
        let opciones: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: max(1, Int(maximo.rounded(.up))),
        ]
        return CGImageSourceCreateThumbnailAtIndex(src, 0, opciones as CFDictionary)
    }

    /// Tamaño final de la exportación: recorte escalado para que su lado largo no pase de `ladoLargo`.
    static func tamanoSalida(original: CGSize, recorte: RecorteGeo, ladoLargo: CGFloat?) -> CGSize {
        let r = recorte.enPixeles(original)
        guard r.width > 0, r.height > 0 else { return .zero }
        let escala = ladoLargo.map { min(1, $0 / max(r.width, r.height)) } ?? 1
        return CGSize(width: max(1, (r.width * escala).rounded()), height: max(1, (r.height * escala).rounded()))
    }

    /// Imagen recortada (y reducida) para mostrar o exportar.
    static func recortada(_ url: URL, recorte: RecorteGeo, ladoLargo: CGFloat?) -> CGImage? {
        guard let src = CGImageSourceCreateWithURL(url as CFURL, [kCGImageSourceShouldCache: false] as CFDictionary) else { return nil }
        let original = GeoMetadata.tamanoOrientado(src)
        guard original.width > 0 else { return nil }
        let salida = tamanoSalida(original: original, recorte: recorte, ladoLargo: ladoLargo)
        let escala = salida.width / max(1, recorte.enPixeles(original).width)
        // Decodificar solo la resolución necesaria.
        let maximo = min(max(original.width, original.height), (max(original.width, original.height) * escala).rounded(.up) + 2)
        guard let img = cargar(src, maximo: maximo) else { return nil }
        let tam = CGSize(width: img.width, height: img.height)
        let r = recorte.enPixeles(tam)
        let cortada = recorte.esCompleto ? img : (img.cropping(to: r) ?? img)
        if cortada.width == Int(salida.width) && cortada.height == Int(salida.height) { return cortada }
        return redibujar(cortada, tamano: salida)
    }

    static func redibujar(_ img: CGImage, tamano: CGSize, dibujo: ((CGContext, CGSize) -> Void)? = nil) -> CGImage? {
        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 1
        formato.opaque = true
        let r = UIGraphicsImageRenderer(size: tamano, format: formato)
        let ui = r.image { ctx in
            UIImage(cgImage: img).draw(in: CGRect(origin: .zero, size: tamano))
            dibujo?(ctx.cgContext, tamano)
        }
        return ui.cgImage
    }

    /// JPG listo para salir del dispositivo: recorte + sello opcional + compresión elegida, con EXIF/GPS.
    static func exportar(_ url: URL, foto: FotoGeo, calidad: GeoExportQuality, sello: Bool) -> Data? {
        let p = calidad.parametros
        guard var img = recortada(url, recorte: foto.recorte, ladoLargo: p.ladoLargo) else { return nil }
        if sello {
            img = GeoSello.dibujar(sobre: img, foto: foto, recursos: GeoSello.recursos(original: url, foto: foto)) ?? img
        }
        let gps = foto.tieneGPS ? DatosGPS(lat: foto.lat!, lon: foto.lon!, altitud: foto.altitud, precision: foto.precision, rumbo: foto.rumbo) : nil
        return GeoMetadata.codificar(img, calidad: p.calidad, gps: gps, fecha: foto.fecha,
                                     descripcion: foto.descripcion.isEmpty ? nil : foto.descripcion)
    }
}

/// Caché de miniaturas cuadradas de la galería.
actor GeoMiniaturas {
    static let shared = GeoMiniaturas()
    private let cache = NSCache<NSString, UIImage>()

    init() { cache.countLimit = 600 }

    func miniatura(_ url: URL, lado: CGFloat) -> UIImage? {
        let clave = "\(url.path)#\(Int(lado))" as NSString
        if let c = cache.object(forKey: clave) { return c }
        guard let img = GeoImagen.cargar(url, maximo: lado) else { return nil }
        let ui = UIImage(cgImage: img)
        cache.setObject(ui, forKey: clave)
        return ui
    }

    func olvidar(_ url: URL) {
        cache.removeAllObjects()
    }

    func olvidar() {
        cache.removeAllObjects()
    }
}

struct GeoMiniatura: View {
    let url: URL
    var lado: CGFloat = 360
    /// Si se da la foto, se muestra su versión con el sello (si está activo).
    var foto: FotoGeo? = nil
    @State private var imagen: UIImage?
    @ObservedObject private var store = GeoStore.shared
    @AppStorage(Pref.geoSello) private var sello = true

    private struct Clave: Equatable { let url: URL; let foto: FotoGeo?; let version: Int; let sello: Bool }

    var body: some View {
        Rectangle()
            .fill(Color(.tertiarySystemFill))
            // La versión sellada se alinea abajo a la izquierda para que el sello se vea en el cuadrado.
            .overlay(alignment: foto == nil ? .center : .bottomLeading) {
                if let imagen {
                    Image(uiImage: imagen).resizable().scaledToFill()
                }
            }
            .clipped()
            .task(id: Clave(url: url, foto: foto, version: store.versionSello, sello: sello)) {
                var u = url
                if let foto { u = await GeoSellado.shared.url(foto, original: url) }
                imagen = await GeoMiniaturas.shared.miniatura(u, lado: lado)
            }
    }
}
