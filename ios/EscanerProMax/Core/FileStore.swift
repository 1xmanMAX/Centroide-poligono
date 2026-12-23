import Foundation

/// Carpetas de la app. Todo se guarda en local; nada sale del dispositivo sin que el usuario exporte.
enum FileStore {
    static let fm = FileManager.default

    /// Documents/ es visible desde la app Archivos (UIFileSharingEnabled): ahí van solo las exportaciones.
    static var exportaciones: URL { dir(fm.urls(for: .documentDirectory, in: .userDomainMask)[0].appending(path: "Exportados")) }

    /// Datos internos (no visibles en Archivos).
    static var soporte: URL { dir(fm.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]) }

    /// Documentos escaneados: un directorio por documento.
    static var documentos: URL { dir(soporte.appending(path: "Documentos")) }

    /// Proyectos de Foto GPS: un directorio por proyecto.
    static var proyectosGeo: URL { dir(soporte.appending(path: "FotoGPS")) }

    /// Bóveda: protección completa (solo legible con el dispositivo desbloqueado) y fuera de copias de iCloud.
    static var boveda: URL {
        let url = dir(soporte.appending(path: "Boveda"), proteccion: .complete)
        excluirDeCopia(url)
        return url
    }

    static var temporal: URL { dir(fm.temporaryDirectory.appending(path: "EscanerProMax")) }

    @discardableResult
    static func dir(_ url: URL, proteccion: FileProtectionType = .completeUntilFirstUserAuthentication) -> URL {
        if !fm.fileExists(atPath: url.path) {
            try? fm.createDirectory(at: url, withIntermediateDirectories: true,
                                    attributes: [.protectionKey: proteccion])
        }
        return url
    }

    static func excluirDeCopia(_ url: URL) {
        var u = url
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? u.setResourceValues(values)
    }

    /// Escritura atómica de JSON (el archivo nunca queda a medias si la app se cierra).
    static func guardarJSON<T: Encodable>(_ value: T, en url: URL, proteccion: Data.WritingOptions = .completeFileProtectionUntilFirstUserAuthentication) throws {
        let enc = JSONEncoder()
        enc.outputFormatting = [.prettyPrinted, .sortedKeys]
        enc.dateEncodingStrategy = .iso8601
        try enc.encode(value).write(to: url, options: [.atomic, proteccion])
    }

    static func leerJSON<T: Decodable>(_ type: T.Type, de url: URL) -> T? {
        guard let data = try? Data(contentsOf: url) else { return nil }
        let dec = JSONDecoder()
        dec.dateDecodingStrategy = .iso8601
        return try? dec.decode(T.self, from: data)
    }

    /// Nombre de archivo seguro (sin / : ni caracteres de control).
    static func nombreSeguro(_ s: String, porDefecto: String = "Documento") -> String {
        let prohibidos = CharacterSet(charactersIn: "/\\:?%*|\"<>").union(.controlCharacters)
        let limpio = s.components(separatedBy: prohibidos).joined(separator: "-")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return limpio.isEmpty ? porDefecto : String(limpio.prefix(80))
    }

    /// Tamaño legible en español: «1,2 MB».
    static func tamanoLegible(_ bytes: Int64) -> String {
        let f = ByteCountFormatter()
        f.countStyle = .file
        f.locale = Locale(identifier: "es_ES")
        return f.string(fromByteCount: bytes)
    }

    static func tamano(de url: URL) -> Int64 {
        if let v = try? url.resourceValues(forKeys: [.isDirectoryKey, .fileSizeKey]), v.isDirectory != true {
            return Int64(v.fileSize ?? 0)
        }
        let e = fm.enumerator(at: url, includingPropertiesForKeys: [.fileSizeKey])
        var total: Int64 = 0
        while let f = e?.nextObject() as? URL {
            total += Int64((try? f.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
        }
        return total
    }
}
