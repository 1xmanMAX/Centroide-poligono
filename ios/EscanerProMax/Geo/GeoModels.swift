import Foundation
import CoreGraphics

/// Recorte no destructivo: proporción elegida y rectángulo normalizado (0…1) sobre la imagen ya orientada.
struct RecorteGeo: Codable, Hashable {
    var proporcion: String = GeoAspect.r43.rawValue
    var x: Double = 0
    var y: Double = 0
    var ancho: Double = 1
    var alto: Double = 1

    var aspecto: GeoAspect { GeoAspect(rawValue: proporcion) ?? .r43 }
    var rect: CGRect { CGRect(x: x, y: y, width: ancho, height: alto) }
    var esCompleto: Bool { ancho >= 0.999 && alto >= 0.999 }

    static let completo = RecorteGeo(proporcion: GeoAspect.libre.rawValue)

    /// Recorte centrado más grande posible con la proporción dada. La proporción sigue a la foto:
    /// en una foto horizontal 4:3 es ancho:alto; en una vertical, alto:ancho.
    static func centrado(tamano: CGSize, aspecto: GeoAspect) -> RecorteGeo {
        guard let a = aspecto.valor, tamano.width > 0, tamano.height > 0 else {
            return RecorteGeo(proporcion: aspecto.rawValue)
        }
        let horizontal = tamano.width >= tamano.height
        let objetivo = horizontal ? a : 1 / a // ancho / alto deseado
        let actual = tamano.width / tamano.height
        var w = 1.0, h = 1.0
        if actual > objetivo + 1e-9 {
            w = objetivo / actual // sobra ancho
        } else if actual < objetivo - 1e-9 {
            h = actual / objetivo // sobra alto
        }
        return RecorteGeo(proporcion: aspecto.rawValue, x: (1 - w) / 2, y: (1 - h) / 2, ancho: w, alto: h)
    }

    /// Rectángulo en píxeles para una imagen de ese tamaño (redondeado y dentro de los límites).
    func enPixeles(_ tamano: CGSize) -> CGRect {
        let r = CGRect(x: (x * tamano.width).rounded(), y: (y * tamano.height).rounded(),
                       width: (ancho * tamano.width).rounded(), height: (alto * tamano.height).rounded())
        return r.intersection(CGRect(origin: .zero, size: tamano))
    }
}

enum OrientacionGeo: String, Codable, Hashable {
    case vertical, horizontal
    init(tamano: CGSize) { self = tamano.width >= tamano.height ? .horizontal : .vertical }
}

struct ProyectoGeo: Codable, Identifiable, Hashable {
    var id = UUID()
    var nombre: String
    var fecha = Date()
    /// Etiquetas de una palabra, en el orden en que se muestran.
    var etiquetas: [String] = []
    var etiquetasArchivadas: [String] = []

    init(id: UUID = UUID(), nombre: String, fecha: Date = Date(), etiquetas: [String] = []) {
        self.id = id; self.nombre = nombre; self.fecha = fecha; self.etiquetas = etiquetas
    }

    // Lectura tolerante: un índice antiguo o incompleto nunca impide abrir el proyecto.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = (try? c.decode(UUID.self, forKey: .id)) ?? UUID()
        nombre = (try? c.decode(String.self, forKey: .nombre)) ?? "Proyecto"
        fecha = (try? c.decode(Date.self, forKey: .fecha)) ?? Date()
        etiquetas = (try? c.decode([String].self, forKey: .etiquetas)) ?? []
        etiquetasArchivadas = (try? c.decode([String].self, forKey: .etiquetasArchivadas)) ?? []
    }
}

struct FotoGeo: Codable, Identifiable, Hashable {
    var id = UUID()
    /// Nombre del archivo original dentro de `fotos/` del proyecto (nunca se modifica).
    var archivo: String
    var fechaCaptura: Date
    var fechaEditada: Date?
    var lat: Double?
    var lon: Double?
    var altitud: Double?
    /// Precisión horizontal en metros.
    var precision: Double?
    /// Rumbo de la cámara en grados (0 = norte).
    var rumbo: Double?
    var direccion: String?
    var etiqueta: String?
    var descripcion: String = ""
    var recorte: RecorteGeo = RecorteGeo()
    var orientacion: OrientacionGeo = .horizontal
    /// Tamaño en píxeles de la imagen orientada.
    var ancho: Int = 0
    var alto: Int = 0
    var origen: String = "app" // app | iphone | fotos | demo

    init(id: UUID = UUID(), archivo: String, fechaCaptura: Date) {
        self.id = id; self.archivo = archivo; self.fechaCaptura = fechaCaptura
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = (try? c.decode(UUID.self, forKey: .id)) ?? UUID()
        archivo = try c.decode(String.self, forKey: .archivo)
        fechaCaptura = (try? c.decode(Date.self, forKey: .fechaCaptura)) ?? Date()
        fechaEditada = try? c.decodeIfPresent(Date.self, forKey: .fechaEditada)
        lat = try? c.decodeIfPresent(Double.self, forKey: .lat)
        lon = try? c.decodeIfPresent(Double.self, forKey: .lon)
        altitud = try? c.decodeIfPresent(Double.self, forKey: .altitud)
        precision = try? c.decodeIfPresent(Double.self, forKey: .precision)
        rumbo = try? c.decodeIfPresent(Double.self, forKey: .rumbo)
        direccion = try? c.decodeIfPresent(String.self, forKey: .direccion)
        etiqueta = try? c.decodeIfPresent(String.self, forKey: .etiqueta)
        descripcion = (try? c.decode(String.self, forKey: .descripcion)) ?? ""
        recorte = (try? c.decode(RecorteGeo.self, forKey: .recorte)) ?? RecorteGeo()
        orientacion = (try? c.decode(OrientacionGeo.self, forKey: .orientacion)) ?? .horizontal
        ancho = (try? c.decode(Int.self, forKey: .ancho)) ?? 0
        alto = (try? c.decode(Int.self, forKey: .alto)) ?? 0
        origen = (try? c.decode(String.self, forKey: .origen)) ?? "app"
    }

    /// Fecha efectiva (la editada si el usuario la cambió).
    var fecha: Date { fechaEditada ?? fechaCaptura }
    var tieneGPS: Bool {
        guard let lat, let lon else { return false }
        return abs(lat) <= 90 && abs(lon) <= 180 && !(lat == 0 && lon == 0)
    }
    var tamano: CGSize { CGSize(width: ancho, height: alto) }
}

/// Contenido de `indice.json` de cada proyecto.
struct IndiceGeo: Codable, Identifiable, Hashable {
    var version = 1
    var proyecto: ProyectoGeo
    var fotos: [FotoGeo] = []

    var id: UUID { proyecto.id }

    init(proyecto: ProyectoGeo, fotos: [FotoGeo] = []) {
        self.proyecto = proyecto; self.fotos = fotos
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = (try? c.decode(Int.self, forKey: .version)) ?? 1
        proyecto = try c.decode(ProyectoGeo.self, forKey: .proyecto)
        // Una foto con datos dañados se descarta sola; el resto se conserva (y la recupera la reconciliación).
        var lista: [FotoGeo] = []
        if var arr = try? c.nestedUnkeyedContainer(forKey: .fotos) {
            while !arr.isAtEnd {
                if let f = try? arr.decode(FotoGeo.self) { lista.append(f) } else if (try? arr.decode(Descartable.self)) == nil { break }
            }
        }
        fotos = lista
    }

    private struct Descartable: Decodable {}

    /// Fotos de la más reciente a la más antigua.
    var fotosOrdenadas: [FotoGeo] { fotos.sorted { $0.fecha > $1.fecha } }
    var ultimaFecha: Date? { fotos.map(\.fecha).max() }
}

/// Etiquetas de una sola palabra («tierras», «nivelación»…).
enum EtiquetaGeo {
    static func normalizar(_ s: String) -> String? {
        let palabra = s.trimmingCharacters(in: .whitespacesAndNewlines)
            .split(whereSeparator: { $0.isWhitespace }).first.map(String.init) ?? ""
        let permitido = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "-_"))
        let limpia = String(palabra.unicodeScalars.filter { permitido.contains($0) }).lowercased()
        return limpia.isEmpty ? nil : String(limpia.prefix(24))
    }

    /// Igualdad sin distinguir mayúsculas ni tildes.
    static func iguales(_ a: String, _ b: String) -> Bool {
        a.compare(b, options: [.caseInsensitive, .diacriticInsensitive]) == .orderedSame
    }
}
