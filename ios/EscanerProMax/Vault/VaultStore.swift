import SwiftUI
import LocalAuthentication
import UniformTypeIdentifiers

enum VaultCategoria: String, Codable, CaseIterable, Identifiable {
    case identidad, viaje, conducir, salud, banco, hogar, estudios, otros
    var id: String { rawValue }
    var nombre: String {
        switch self {
        case .identidad: "Identidad"
        case .viaje: "Pasaporte y viaje"
        case .conducir: "Carné de conducir"
        case .salud: "Salud"
        case .banco: "Banco y tarjetas"
        case .hogar: "Hogar y contratos"
        case .estudios: "Estudios y trabajo"
        case .otros: "Otros"
        }
    }
    var icono: String {
        switch self {
        case .identidad: "person.text.rectangle"
        case .viaje: "airplane"
        case .conducir: "car"
        case .salud: "cross.case"
        case .banco: "creditcard"
        case .hogar: "house"
        case .estudios: "graduationcap"
        case .otros: "folder"
        }
    }
}

struct VaultItem: Codable, Identifiable, Hashable {
    var id = UUID()
    var nombre: String
    var categoria: VaultCategoria
    var fecha = Date()
    var archivo: String          // nombre del archivo dentro de la Bóveda
    var caduca: Date?            // p. ej. DNI o pasaporte: aviso antes de que caduque
    var nota: String = ""

    var esPDF: Bool { archivo.lowercased().hasSuffix(".pdf") }
}

/// Bóveda: archivos con protección completa de iOS, fuera de copias de iCloud y tras Face ID / Touch ID / código.
@MainActor
final class VaultStore: ObservableObject {
    static let shared = VaultStore()

    @Published private(set) var items: [VaultItem] = []
    @Published private(set) var desbloqueada = false
    @Published var error: String?

    private var indice: URL { FileStore.boveda.appending(path: "indice.json") }

    func url(de item: VaultItem) -> URL { FileStore.boveda.appending(path: item.archivo) }

    var tipoBiometria: String {
        let ctx = LAContext()
        _ = ctx.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: nil)
        switch ctx.biometryType {
        case .faceID: return "Face ID"
        case .touchID: return "Touch ID"
        case .opticID: return "Optic ID"
        default: return "código del iPhone"
        }
    }

    func desbloquear() async {
        if Demo.saltarAutenticacion { abrir(); return }
        let ctx = LAContext()
        ctx.localizedCancelTitle = "Cancelar"
        var err: NSError?
        // .deviceOwnerAuthentication: biometría y, si falla, el código del dispositivo.
        guard ctx.canEvaluatePolicy(.deviceOwnerAuthentication, error: &err) else {
            error = "Configura un código o Face ID en el iPhone para usar la Bóveda."
            return
        }
        do {
            let ok = try await ctx.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: "Abrir la Bóveda")
            if ok { abrir() }
        } catch {
            // Cancelado por el usuario: sin mensaje.
        }
    }

    private func abrir() {
        items = FileStore.leerJSON([VaultItem].self, de: indice) ?? []
        desbloqueada = true
    }

    func bloquear() {
        guard desbloqueada else { return }
        desbloqueada = false
        items = []
    }

    private func guardarIndice() {
        try? FileStore.guardarJSON(items, en: indice, proteccion: .completeFileProtection)
    }

    /// Copia (o mueve) un archivo a la Bóveda.
    @discardableResult
    func importar(url origen: URL, nombre: String? = nil, categoria: VaultCategoria = .otros, mover: Bool = false) -> VaultItem? {
        let acceso = origen.startAccessingSecurityScopedResource()
        defer { if acceso { origen.stopAccessingSecurityScopedResource() } }
        let ext = origen.pathExtension.isEmpty ? "dat" : origen.pathExtension.lowercased()
        let item = VaultItem(nombre: nombre ?? origen.deletingPathExtension().lastPathComponent,
                             categoria: categoria, archivo: "\(UUID().uuidString).\(ext)")
        do {
            let destino = url(de: item)
            if mover { try FileStore.fm.moveItem(at: origen, to: destino) } else { try FileStore.fm.copyItem(at: origen, to: destino) }
            try FileStore.fm.setAttributes([.protectionKey: FileProtectionType.complete], ofItemAtPath: destino.path)
            if !desbloqueada { abrir() }
            items.insert(item, at: 0)
            guardarIndice()
            return item
        } catch {
            self.error = "No se pudo guardar en la Bóveda: \(error.localizedDescription)"
            return nil
        }
    }

    @discardableResult
    func importar(imagen: UIImage, nombre: String, categoria: VaultCategoria) -> VaultItem? {
        guard let data = imagen.jpegData(compressionQuality: 0.92) else { return nil }
        let tmp = FileStore.temporal.appending(path: "\(UUID().uuidString).jpg")
        do { try data.write(to: tmp) } catch { return nil }
        return importar(url: tmp, nombre: nombre, categoria: categoria, mover: true)
    }

    func actualizar(_ item: VaultItem) {
        guard let i = items.firstIndex(where: { $0.id == item.id }) else { return }
        items[i] = item
        guardarIndice()
    }

    func eliminar(_ item: VaultItem) {
        try? FileStore.fm.removeItem(at: url(de: item))
        items.removeAll { $0.id == item.id }
        guardarIndice()
    }

    /// Copia temporal para compartir; se borra al cerrar la hoja de compartir.
    func copiaParaCompartir(_ item: VaultItem) -> URL? {
        let ext = (item.archivo as NSString).pathExtension
        let destino = FileStore.temporal.appending(path: "\(FileStore.nombreSeguro(item.nombre)).\(ext)")
        try? FileStore.fm.removeItem(at: destino)
        do { try FileStore.fm.copyItem(at: url(de: item), to: destino); return destino } catch { return nil }
    }

    /// Documentos que caducan en los próximos 60 días.
    var proximosACaducar: [VaultItem] {
        let limite = Calendar.current.date(byAdding: .day, value: 60, to: .now) ?? .now
        return items.filter { ($0.caduca ?? .distantFuture) < limite }.sorted { ($0.caduca ?? .now) < ($1.caduca ?? .now) }
    }

    nonisolated static func sembrarDemo() {
        MainActor.assumeIsolated {
            let s = VaultStore.shared
            s.abrir()
            s.importar(imagen: Demo.imagenDocumento(titulo: "DOCUMENTO DE IDENTIDAD (EJEMPLO)", lineas: 6,
                                                    color: UIColor(red: 0.86, green: 0.92, blue: 1, alpha: 1),
                                                    tamano: CGSize(width: 1012, height: 638)),
                       nombre: "DNI (ejemplo)", categoria: .identidad)
            if var dni = s.items.first {
                dni.caduca = Calendar.current.date(byAdding: .day, value: 40, to: .now)
                s.actualizar(dni)
            }
            s.importar(imagen: Demo.imagenDocumento(titulo: "PASAPORTE (EJEMPLO)", lineas: 8), nombre: "Pasaporte", categoria: .viaje)
            s.importar(imagen: Demo.imagenDocumento(titulo: "TARJETA SANITARIA", lineas: 5), nombre: "Tarjeta sanitaria", categoria: .salud)
            s.importar(imagen: Demo.imagenDocumento(titulo: "CONTRATO ALQUILER", lineas: 18), nombre: "Contrato de alquiler", categoria: .hogar)
            s.bloquear()
        }
    }
}
