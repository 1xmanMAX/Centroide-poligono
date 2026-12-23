import SwiftUI
import MapKit
import ImageIO

/// Genera las versiones selladas (una a la vez, fuera del hilo principal) y las cachea en disco.
actor GeoSellado {
    static let shared = GeoSellado()

    /// URL para MOSTRAR la foto: la versión sellada si el sello está activo; si no, el original.
    func url(_ f: FotoGeo, original: URL) -> URL {
        guard GeoSellado.selloActivo else { return original }
        return GeoSello.derivado(f, original: original) ?? original
    }

    static var selloActivo: Bool {
        UserDefaults.standard.object(forKey: Pref.geoSello) as? Bool ?? true
    }
}

/// Minimapas por foto (MKMapSnapshotter de Apple), guardados en el proyecto para que funcionen sin red.
@MainActor
enum GeoMapas {
    private static var enCurso: Set<UUID> = []

    /// Minimapa con chincheta (y cono de dirección) centrado en la foto. nil si no hay red o falla.
    static func generar(lat: Double, lon: Double, rumbo: Double?) async -> Data? {
        let op = MKMapSnapshotter.Options()
        let centro = CLLocationCoordinate2D(latitude: lat, longitude: lon)
        op.region = MKCoordinateRegion(center: centro, latitudinalMeters: 320, longitudinalMeters: 420)
        op.size = CGSize(width: 260, height: 200)
        op.scale = 2
        op.mapType = .standard
        op.pointOfInterestFilter = .excludingAll
        op.traitCollection = UITraitCollection(userInterfaceStyle: .light)
        guard let snap = try? await MKMapSnapshotter(options: op).start() else { return nil }
        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 2
        formato.opaque = true
        return UIGraphicsImageRenderer(size: op.size, format: formato).pngData { _ in
            snap.image.draw(at: .zero)
            GeoSello.dibujarChincheta(en: snap.point(for: centro), escala: 1.6, rumbo: rumbo)
        }
    }

    /// Genera los minimapas que falten en un proyecto (al capturar sin red se reintenta al volver a abrirlo).
    static func completar(_ id: UUID, store: GeoStore = .shared) async {
        guard let ind = store.indice(id) else { return }
        let dir = store.dir(id)
        var nuevos = false
        for f in ind.fotos where f.tieneGPS && !enCurso.contains(f.id) {
            let destino = GeoSello.urlMapa(dir: dir, foto: f.id)
            guard !FileStore.fm.fileExists(atPath: destino.path), let lat = f.lat, let lon = f.lon else { continue }
            enCurso.insert(f.id)
            defer { enCurso.remove(f.id) }
            let datos: Data?
            if Demo.activo {
                datos = GeoSello.mapaSintetico(semilla: Int(f.id.uuid.15), rumbo: f.rumbo)
            } else {
                datos = await generar(lat: lat, lon: lon, rumbo: f.rumbo)
            }
            guard let datos else { break }   // sin red: se reintenta más tarde
            _ = FileStore.dir(destino.deletingLastPathComponent())
            if (try? datos.write(to: destino, options: .atomic)) != nil { nuevos = true }
        }
        if nuevos { store.selloCambiado() }
    }
}

extension GeoStore {
    // MARK: Logos del proyecto

    func urlLogo(_ tipo: TipoLogo, proyecto: UUID) -> URL? {
        let u = GeoSello.urlLogo(dir: dir(proyecto), tipo: tipo)
        return FileStore.fm.fileExists(atPath: u.path) ? u : nil
    }

    /// Guarda un logo (normalizado a PNG, lado largo ≤ 800 px, con transparencia).
    @discardableResult
    func guardarLogo(_ datos: Data, tipo: TipoLogo, proyecto: UUID) -> Bool {
        guard let src = CGImageSourceCreateWithData(datos as CFData, nil),
              let img = GeoImagen.cargar(src, maximo: 800) else { return false }
        let formato = UIGraphicsImageRendererFormat()
        formato.scale = 1
        formato.opaque = false
        let t = CGSize(width: img.width, height: img.height)
        let png = UIGraphicsImageRenderer(size: t, format: formato).pngData { _ in
            UIImage(cgImage: img).draw(in: CGRect(origin: .zero, size: t))
        }
        let u = GeoSello.urlLogo(dir: dir(proyecto), tipo: tipo)
        _ = FileStore.dir(u.deletingLastPathComponent())
        guard (try? png.write(to: u, options: .atomic)) != nil else { return false }
        selloCambiado()
        return true
    }

    func quitarLogo(_ tipo: TipoLogo, proyecto: UUID) {
        try? FileStore.fm.removeItem(at: GeoSello.urlLogo(dir: dir(proyecto), tipo: tipo))
        selloCambiado()
    }

    /// Algo de lo que se ve en el sello cambió fuera del índice (minimapa, logo, preferencia): las vistas recargan.
    func selloCambiado() {
        versionSello += 1
        Task { await GeoMiniaturas.shared.olvidar() }
    }
}
