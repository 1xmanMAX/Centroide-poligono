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

    /// En oscuro solo unas pocas pantallas clave (cada lanzamiento cuesta ~10 s en CI).
    static let oscuras = ["docs", "docs.editor", "geo.proyecto", "geo.visor", "boveda.abierta", "ajustes.apariencia"]

    func testCapturas() {
        let env = ProcessInfo.processInfo.environment
        let pantallas = (env["CAPTURAS"].map { $0.split(separator: ",").map(String.init) }) ?? Self.porDefecto
        let dispositivo = UIDevice.current.userInterfaceIdiom == .pad ? "ipad" : "iphone"
        var tareas = pantallas.map { ($0, "claro") }
        tareas += Self.oscuras.filter(pantallas.contains).map { ($0, "oscuro") }
        for (p, esquema) in tareas {
            XCUIDevice.shared.orientation = .portrait
            let app = XCUIApplication()
            app.launchArguments = ["-demo", "-pantalla", p, "-" + esquema]
            app.launch()
            sleep(2)
            guardar("\(dispositivo)_\(p)_v_\(esquema)")
            if esquema == "claro" {
                XCUIDevice.shared.orientation = .landscapeLeft
                sleep(2)
                guardar("\(dispositivo)_\(p)_h_\(esquema)")
            }
            app.terminate()
        }
        XCUIDevice.shared.orientation = .portrait
    }

    private func guardar(_ nombre: String) {
        let att = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        att.name = nombre
        att.lifetime = .keepAlways
        add(att)
    }
}
