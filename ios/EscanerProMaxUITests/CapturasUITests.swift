import XCTest

/// Recorre las pantallas en modo demo (datos sintéticos) y guarda capturas como adjuntos del xcresult.
/// La lista de pantallas viene de la variable de entorno CAPTURAS (separadas por comas) o de la lista por defecto.
final class CapturasUITests: XCTestCase {
    static let porDefecto = [
        "docs", "docs.detalle", "docs.editor", "docs.filtros", "docs.exportar", "docs.dni",
        "geo", "geo.proyecto", "geo.visor", "geo.camara", "geo.exportar", "geo.mapa",
        "boveda", "boveda.abierta", "ajustes", "ajustes.apariencia",
    ]

    override func setUp() { continueAfterFailure = true }

    func testCapturas() {
        let env = ProcessInfo.processInfo.environment
        let pantallas = (env["CAPTURAS"].map { $0.split(separator: ",").map(String.init) }) ?? Self.porDefecto
        let esquemas = ["-claro", "-oscuro"]
        let dispositivo = UIDevice.current.userInterfaceIdiom == .pad ? "ipad" : "iphone"
        for esquema in esquemas {
            for p in pantallas {
                for orientacion in [UIDeviceOrientation.portrait, .landscapeLeft] {
                    // En oscuro solo la vertical, para no duplicar demasiado.
                    if esquema == "-oscuro" && orientacion != .portrait { continue }
                    XCUIDevice.shared.orientation = orientacion
                    let app = XCUIApplication()
                    app.launchArguments = ["-demo", "-pantalla", p, esquema]
                    app.launch()
                    sleep(3)
                    let shot = XCUIScreen.main.screenshot()
                    let att = XCTAttachment(screenshot: shot)
                    att.name = "\(dispositivo)_\(p)_\(orientacion == .portrait ? "v" : "h")_\(esquema.dropFirst())"
                    att.lifetime = .keepAlways
                    add(att)
                    app.terminate()
                }
            }
        }
        XCUIDevice.shared.orientation = .portrait
    }
}
