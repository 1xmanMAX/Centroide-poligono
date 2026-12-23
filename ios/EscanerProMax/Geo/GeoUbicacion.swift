import Foundation
import CoreLocation

/// Ubicación para Foto GPS: CoreLocation «cuando se usa», máxima precisión, rumbo y dirección (CLGeocoder de Apple).
@MainActor
final class GeoUbicacion: NSObject, ObservableObject, CLLocationManagerDelegate {
    static let shared = GeoUbicacion()

    @Published private(set) var ultima: CLLocation?
    @Published private(set) var rumbo: Double?
    @Published private(set) var autorizacion: CLAuthorizationStatus = .notDetermined
    @Published private(set) var direccionActual: String?

    private let manager = CLLocationManager()
    private let geocoder = CLGeocoder()
    private var cache: [String: String] = [:]
    private var usuarios = 0

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
        manager.distanceFilter = kCLDistanceFilterNone
        manager.headingFilter = 2
        autorizacion = manager.authorizationStatus
        if Demo.activo {
            // Las capturas no deben pedir permisos: ubicación de ejemplo.
            ultima = CLLocation(coordinate: CLLocationCoordinate2D(latitude: -12.046374, longitude: -77.042793),
                                altitude: 154, horizontalAccuracy: 4, verticalAccuracy: 6, timestamp: Date())
            autorizacion = .authorizedWhenInUse
            direccionActual = "Av. Central 1234, Cercado de Lima"
        }
    }

    var sinPermiso: Bool { autorizacion == .denied || autorizacion == .restricted }

    /// Precisión de la última posición si es reciente (≤ 2 min).
    var precisionActual: Double? {
        guard let u = ultima, abs(u.timestamp.timeIntervalSinceNow) < 120, u.horizontalAccuracy >= 0 else { return nil }
        return u.horizontalAccuracy
    }

    /// Datos para guardar en la foto (nil si no hay posición reciente).
    var datosActuales: DatosGPS? {
        guard let u = ultima, precisionActual != nil else { return nil }
        return DatosGPS(lat: u.coordinate.latitude, lon: u.coordinate.longitude,
                        altitud: u.verticalAccuracy >= 0 ? u.altitude : nil,
                        precision: u.horizontalAccuracy, rumbo: rumbo)
    }

    func iniciar() {
        usuarios += 1
        guard !Demo.activo else { return }
        if manager.authorizationStatus == .notDetermined { manager.requestWhenInUseAuthorization() }
        manager.startUpdatingLocation()
        if CLLocationManager.headingAvailable() { manager.startUpdatingHeading() }
    }

    func detener() {
        usuarios = max(0, usuarios - 1)
        guard usuarios == 0, !Demo.activo else { return }
        manager.stopUpdatingLocation()
        manager.stopUpdatingHeading()
    }

    // MARK: Dirección

    static func claveCache(lat: Double, lon: Double) -> String {
        String(format: "%.4f,%.4f", lat, lon) // ~11 m
    }

    func direccion(lat: Double, lon: Double) async -> String? {
        let clave = Self.claveCache(lat: lat, lon: lon)
        if let c = cache[clave] { return c }
        guard !Demo.activo else { return nil }
        guard let p = try? await geocoder.reverseGeocodeLocation(CLLocation(latitude: lat, longitude: lon),
                                                                 preferredLocale: Locale(identifier: "es_ES")).first else { return nil }
        let texto = Self.texto(p)
        if let texto { cache[clave] = texto }
        return texto
    }

    static func texto(_ p: CLPlacemark) -> String? {
        var calle = [p.thoroughfare, p.subThoroughfare].compactMap { $0 }.joined(separator: " ")
        if calle.isEmpty, let n = p.name { calle = n }
        var partes = [calle, p.subLocality, p.locality, p.administrativeArea].compactMap { $0 }.filter { !$0.isEmpty }
        var vistos = Set<String>()
        partes = partes.filter { vistos.insert($0).inserted }
        return partes.isEmpty ? nil : partes.joined(separator: ", ")
    }

    private func recibir(_ l: CLLocation) {
        guard l.horizontalAccuracy >= 0 else { return }
        // Nos quedamos con la mejor posición reciente.
        if let u = ultima, abs(u.timestamp.timeIntervalSince(l.timestamp)) < 5, u.horizontalAccuracy < l.horizontalAccuracy { return }
        let anterior = ultima
        ultima = l
        if anterior == nil || anterior!.distance(from: l) > 15 {
            Task { direccionActual = await direccion(lat: l.coordinate.latitude, lon: l.coordinate.longitude) }
        }
    }

    // MARK: CLLocationManagerDelegate

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let l = locations.last else { return }
        Task { @MainActor in self.recibir(l) }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        let r = newHeading.trueHeading >= 0 ? newHeading.trueHeading : newHeading.magneticHeading
        Task { @MainActor in self.rumbo = r }
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let s = manager.authorizationStatus
        Task { @MainActor in
            guard !Demo.activo else { return }
            self.autorizacion = s
            if (s == .authorizedWhenInUse || s == .authorizedAlways) && self.usuarios > 0 {
                self.manager.startUpdatingLocation()
            }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {}
}
