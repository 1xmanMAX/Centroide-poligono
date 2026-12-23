import Foundation
import ImageIO
import UIKit

/// Capa de archivos de Foto GPS (sin estado; usable desde cualquier hilo y en las pruebas).
/// Estructura: FotoGPS/<id proyecto>/indice.json (+ indice.anterior.json) y FotoGPS/<id proyecto>/fotos/<id foto>.jpg
enum GeoArchivo {
    static let nombreIndice = "indice.json"
    static let nombreRespaldo = "indice.anterior.json"
    static let extensiones: Set<String> = ["jpg", "jpeg", "heic", "heif", "png"]

    static func carpetaFotos(_ dir: URL) -> URL { FileStore.dir(dir.appending(path: "fotos")) }

    /// Escribe el índice de forma atómica conservando una copia del anterior válido.
    static func guardar(_ indice: IndiceGeo, en dir: URL) throws {
        FileStore.dir(dir)
        let principal = dir.appending(path: nombreIndice)
        let respaldo = dir.appending(path: nombreRespaldo)
        if FileStore.leerJSON(IndiceGeo.self, de: principal) != nil {
            try? FileStore.fm.removeItem(at: respaldo)
            try? FileStore.fm.copyItem(at: principal, to: respaldo)
        }
        try FileStore.guardarJSON(indice, en: principal)
    }

    /// Lee el índice; si está dañado usa la copia anterior y, en todo caso, recupera las fotos que estén
    /// en disco pero no en el índice (p. ej. si la app se cerró justo después de guardar la imagen).
    static func cargar(dir: URL) -> IndiceGeo? {
        let principal = dir.appending(path: nombreIndice)
        let respaldo = dir.appending(path: nombreRespaldo)
        var indice = FileStore.leerJSON(IndiceGeo.self, de: principal) ?? FileStore.leerJSON(IndiceGeo.self, de: respaldo)
        let fotosDir = dir.appending(path: "fotos")
        let enDisco = ((try? FileStore.fm.contentsOfDirectory(at: fotosDir, includingPropertiesForKeys: nil)) ?? [])
            .filter { extensiones.contains($0.pathExtension.lowercased()) }
        if indice == nil {
            guard !enDisco.isEmpty || FileStore.fm.fileExists(atPath: principal.path) else { return nil }
            let id = UUID(uuidString: dir.lastPathComponent) ?? UUID()
            indice = IndiceGeo(proyecto: ProyectoGeo(id: id, nombre: "Proyecto recuperado"))
        }
        guard var ind = indice else { return nil }
        let conocidos = Set(ind.fotos.map(\.archivo))
        // Fotos cuyo archivo ya no existe: fuera del índice.
        let nombresDisco = Set(enDisco.map(\.lastPathComponent))
        let antes = ind.fotos.count
        ind.fotos.removeAll { !nombresDisco.contains($0.archivo) }
        var cambiado = ind.fotos.count != antes
        for url in enDisco where !conocidos.contains(url.lastPathComponent) {
            ind.fotos.append(fotoDesdeArchivo(url))
            cambiado = true
        }
        if cambiado { try? guardar(ind, en: dir) }
        return ind
    }

    /// Reconstruye los datos de una foto a partir de su EXIF.
    static func fotoDesdeArchivo(_ url: URL) -> FotoGeo {
        let id = UUID(uuidString: url.deletingPathExtension().lastPathComponent) ?? UUID()
        var f = FotoGeo(id: id, archivo: url.lastPathComponent, fechaCaptura: Date())
        if let src = CGImageSourceCreateWithURL(url as CFURL, nil) {
            let fechaArchivo = (try? url.resourceValues(forKeys: [.creationDateKey]).creationDate) ?? Date()
            f.fechaCaptura = GeoMetadata.leerFecha(src) ?? fechaArchivo
            if let g = GeoMetadata.leerGPS(src) {
                f.lat = g.lat; f.lon = g.lon; f.altitud = g.altitud; f.precision = g.precision; f.rumbo = g.rumbo
            }
            let t = GeoMetadata.tamanoOrientado(src)
            f.ancho = Int(t.width); f.alto = Int(t.height)
            f.orientacion = OrientacionGeo(tamano: t)
        }
        return f
    }

    /// Guarda el original (ya con EXIF/GPS) y devuelve la foto lista para el índice.
    /// La imagen se escribe ANTES que el índice: si algo falla después, `cargar` la recupera.
    static func escribirFoto(datos: Data, dir: URL, fecha: Date, gps: DatosGPS?, aspecto: GeoAspect,
                             origen: String, id: UUID = UUID()) throws -> FotoGeo {
        let conMeta = GeoMetadata.conMetadatos(datos, gps: gps, fecha: fecha)
        var ext = "jpg"
        if let src = CGImageSourceCreateWithData(conMeta as CFData, nil), let t = CGImageSourceGetType(src) {
            let tipo = t as String
            if tipo.contains("heic") || tipo.contains("heif") { ext = "heic" } else if tipo.contains("png") { ext = "png" }
        }
        let nombre = "\(id.uuidString).\(ext)"
        let url = carpetaFotos(dir).appending(path: nombre)
        try conMeta.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        var f = FotoGeo(id: id, archivo: nombre, fechaCaptura: fecha)
        if let g = gps { f.lat = g.lat; f.lon = g.lon; f.altitud = g.altitud; f.precision = g.precision; f.rumbo = g.rumbo }
        if let src = CGImageSourceCreateWithData(conMeta as CFData, nil) {
            let t = GeoMetadata.tamanoOrientado(src)
            f.ancho = Int(t.width); f.alto = Int(t.height)
            f.orientacion = OrientacionGeo(tamano: t)
            f.recorte = RecorteGeo.centrado(tamano: t, aspecto: aspecto)
        }
        f.origen = origen
        return f
    }
}

/// Estado de Foto GPS para la interfaz.
@MainActor
final class GeoStore: ObservableObject {
    static let shared = GeoStore()

    @Published private(set) var indices: [IndiceGeo] = []
    /// Sube cuando cambia algo del sello que no está en el índice (minimapas, logos, preferencia).
    @Published var versionSello = 0
    let raiz: URL

    init(raiz: URL = FileStore.proyectosGeo) {
        self.raiz = raiz
        cargar()
    }

    func cargar() {
        let dirs = (try? FileStore.fm.contentsOfDirectory(at: raiz, includingPropertiesForKeys: [.isDirectoryKey])) ?? []
        indices = dirs.compactMap { GeoArchivo.cargar(dir: $0) }
        ordenar()
    }

    private func ordenar() {
        indices.sort { ($0.ultimaFecha ?? $0.proyecto.fecha) > ($1.ultimaFecha ?? $1.proyecto.fecha) }
    }

    func dir(_ id: UUID) -> URL { raiz.appending(path: id.uuidString) }

    func indice(_ id: UUID) -> IndiceGeo? { indices.first { $0.id == id } }

    func url(_ foto: FotoGeo, proyecto: UUID) -> URL {
        dir(proyecto).appending(path: "fotos").appending(path: foto.archivo)
    }

    private func guardar(_ ind: IndiceGeo) {
        if let i = indices.firstIndex(where: { $0.id == ind.id }) { indices[i] = ind } else { indices.append(ind) }
        try? GeoArchivo.guardar(ind, en: dir(ind.id))
    }

    private func modificar(_ id: UUID, _ cambio: (inout IndiceGeo) -> Void) {
        guard var ind = indice(id) else { return }
        cambio(&ind)
        guardar(ind)
    }

    // MARK: Proyectos

    @discardableResult
    func crearProyecto(_ nombre: String) -> ProyectoGeo {
        let limpio = nombre.trimmingCharacters(in: .whitespacesAndNewlines)
        let p = ProyectoGeo(nombre: limpio.isEmpty ? "Proyecto sin nombre" : limpio)
        guardar(IndiceGeo(proyecto: p))
        ordenar()
        return p
    }

    func renombrar(_ id: UUID, a nombre: String) {
        let limpio = nombre.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !limpio.isEmpty else { return }
        modificar(id) { $0.proyecto.nombre = limpio }
    }

    func borrarProyecto(_ id: UUID) {
        try? FileStore.fm.removeItem(at: dir(id))
        indices.removeAll { $0.id == id }
    }

    // MARK: Etiquetas

    @discardableResult
    func crearEtiqueta(_ texto: String, en id: UUID) -> String? {
        guard let e = EtiquetaGeo.normalizar(texto) else { return nil }
        var resultado = e
        modificar(id) { ind in
            if let existente = (ind.proyecto.etiquetas + ind.proyecto.etiquetasArchivadas).first(where: { EtiquetaGeo.iguales($0, e) }) {
                resultado = existente
                ind.proyecto.etiquetasArchivadas.removeAll { $0 == existente }
                if !ind.proyecto.etiquetas.contains(existente) { ind.proyecto.etiquetas.append(existente) }
            } else {
                ind.proyecto.etiquetas.append(e)
            }
        }
        return resultado
    }

    func archivarEtiqueta(_ e: String, en id: UUID) {
        modificar(id) { ind in
            ind.proyecto.etiquetas.removeAll { $0 == e }
            if !ind.proyecto.etiquetasArchivadas.contains(e) { ind.proyecto.etiquetasArchivadas.append(e) }
        }
    }

    func restaurarEtiqueta(_ e: String, en id: UUID) {
        modificar(id) { ind in
            ind.proyecto.etiquetasArchivadas.removeAll { $0 == e }
            if !ind.proyecto.etiquetas.contains(e) { ind.proyecto.etiquetas.append(e) }
        }
    }

    func renombrarEtiqueta(_ e: String, a nuevo: String, en id: UUID) {
        guard let n = EtiquetaGeo.normalizar(nuevo), n != e else { return }
        modificar(id) { ind in
            ind.proyecto.etiquetas = ind.proyecto.etiquetas.map { $0 == e ? n : $0 }
            for i in ind.fotos.indices where ind.fotos[i].etiqueta == e { ind.fotos[i].etiqueta = n }
        }
    }

    func etiquetar(_ fotos: Set<UUID>, con e: String?, en id: UUID) {
        modificar(id) { ind in
            for i in ind.fotos.indices where fotos.contains(ind.fotos[i].id) { ind.fotos[i].etiqueta = e }
        }
    }

    // MARK: Fotos

    func actualizar(_ foto: FotoGeo, en id: UUID) {
        modificar(id) { ind in
            if let i = ind.fotos.firstIndex(where: { $0.id == foto.id }) { ind.fotos[i] = foto }
        }
    }

    func borrar(_ fotos: Set<UUID>, en id: UUID) {
        guard let ind = indice(id) else { return }
        for f in ind.fotos where fotos.contains(f.id) {
            try? FileStore.fm.removeItem(at: url(f, proyecto: id))
            try? FileStore.fm.removeItem(at: GeoSello.urlMapa(dir: dir(id), foto: f.id))
            GeoSello.borrarDerivados(f.id, dir: dir(id))
        }
        modificar(id) { $0.fotos.removeAll { fotos.contains($0.id) } }
    }

    /// Guarda una foto nueva a calidad máxima con su GPS. Devuelve la foto añadida.
    @discardableResult
    func agregar(datos: Data, en id: UUID, fecha: Date = Date(), gps: DatosGPS?, direccion: String? = nil,
                 etiqueta: String? = nil, origen: String = "app") async -> FotoGeo? {
        let carpeta = dir(id)
        let aspecto = GeoAspect(rawValue: UserDefaults.standard.string(forKey: Pref.geoProporcion) ?? "") ?? .r43
        let resultado = await Task.detached(priority: .userInitiated) {
            try? GeoArchivo.escribirFoto(datos: datos, dir: carpeta, fecha: fecha, gps: gps, aspecto: aspecto, origen: origen)
        }.value
        guard var f = resultado else { return nil }
        f.direccion = direccion
        f.etiqueta = etiqueta
        let nueva = f
        modificar(id) { $0.fotos.append(nueva) }
        ordenar()
        if nueva.tieneGPS { Task { await GeoMapas.completar(id, store: self) } }
        return nueva
    }

    /// Rellena la dirección (geocodificación inversa de Apple) de las fotos que no la tienen.
    func completarDirecciones(_ id: UUID) async {
        guard !Demo.activo, let ind = indice(id) else { return }
        for f in ind.fotos where f.tieneGPS && (f.direccion ?? "").isEmpty {
            guard let lat = f.lat, let lon = f.lon else { continue }
            if let d = await GeoUbicacion.shared.direccion(lat: lat, lon: lon) {
                if var actual = indice(id)?.fotos.first(where: { $0.id == f.id }) {
                    actual.direccion = d
                    actualizar(actual, en: id)
                }
            }
        }
    }
}
