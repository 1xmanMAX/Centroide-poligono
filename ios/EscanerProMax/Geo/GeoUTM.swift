import Foundation

/// Coordenada UTM (WGS84). Misma conversión que la app Android (geo/Utm.kt): serie de Krüger de 6.º orden
/// (Karney 2011), error < 1 mm dentro de la zona.
struct UTMGeo: Equatable {
    let zona: Int
    let banda: Character
    let sur: Bool
    let este: Double
    let norte: Double

    /// «18L»
    var etiquetaZona: String { "\(zona)\(banda)" }
    /// «18 Sur» / «18 Norte» (como en los expedientes técnicos).
    var zonaHemisferio: String { "\(zona) \(sur ? "Sur" : "Norte")" }

    /// «UTM 18 Sur  E 277 623  N 8 667 441»
    var lineaSello: String {
        "UTM \(zonaHemisferio)  E \(Self.miles(Int64(este.rounded())))  N \(Self.miles(Int64(norte.rounded())))"
    }

    /// Miles separados por espacio: 8667441 → «8 667 441».
    static func miles(_ v: Int64) -> String {
        let s = String(abs(v))
        var r = ""
        for (i, c) in s.enumerated() {
            if i > 0 && (s.count - i) % 3 == 0 { r.append(" ") }
            r.append(c)
        }
        return (v < 0 ? "-" : "") + r
    }
}

enum UTM {
    private static let a = 6378137.0
    private static let f = 1 / 298.257223563
    private static let k0 = 0.9996
    private static let falsoEste = 500_000.0
    private static let falsoNorteSur = 10_000_000.0
    private static let n = f / (2 - f)
    private static let e2 = f * (2 - f)
    private static let e = e2.squareRoot()

    private static let aa: Double = {
        let n2 = n * n, n4 = n2 * n2, n6 = n4 * n2
        return a / (1 + n) * (1 + n2 / 4 + n4 / 64 + n6 / 256)
    }()

    private static let alfa: [Double] = {
        let n2 = n * n, n3 = n2 * n, n4 = n3 * n, n5 = n4 * n, n6 = n5 * n
        var c: [Double] = []
        c.append(n / 2 - 2 * n2 / 3 + 5 * n3 / 16 + 41 * n4 / 180 - 127 * n5 / 288 + 7891 * n6 / 37800)
        c.append(13 * n2 / 48 - 3 * n3 / 5 + 557 * n4 / 1440 + 281 * n5 / 630 - 1983433 * n6 / 1935360)
        c.append(61 * n3 / 240 - 103 * n4 / 140 + 15061 * n5 / 26880 + 167603 * n6 / 181440)
        c.append(49561 * n4 / 161280 - 179 * n5 / 168 + 6601661 * n6 / 7257600)
        c.append(34729 * n5 / 80640 - 3418889 * n6 / 1995840)
        c.append(212378941 * n6 / 319334400)
        return c
    }()

    private static let beta: [Double] = {
        let n2 = n * n, n3 = n2 * n, n4 = n3 * n, n5 = n4 * n, n6 = n5 * n
        var c: [Double] = []
        c.append(n / 2 - 2 * n2 / 3 + 37 * n3 / 96 - n4 / 360 - 81 * n5 / 512 + 96199 * n6 / 604800)
        c.append(n2 / 48 + n3 / 15 - 437 * n4 / 1440 + 46 * n5 / 105 - 1118711 * n6 / 3870720)
        c.append(17 * n3 / 480 - 37 * n4 / 840 - 209 * n5 / 4480 + 5569 * n6 / 90720)
        c.append(4397 * n4 / 161280 - 11 * n5 / 504 - 830251 * n6 / 7257600)
        c.append(4583 * n5 / 161280 - 108847 * n6 / 3991680)
        c.append(20648693 * n6 / 638668800)
        return c
    }()

    private static func atanh(_ x: Double) -> Double { 0.5 * log((1 + x) / (1 - x)) }
    private static func rad(_ g: Double) -> Double { g * .pi / 180 }
    private static func grados(_ r: Double) -> Double { r * 180 / .pi }

    static func normalizarLon(_ lon: Double) -> Double {
        var l = (lon + 180).truncatingRemainder(dividingBy: 360)
        if l < 0 { l += 360 }
        return l - 180
    }

    /// Zona estándar, con las excepciones de Noruega (32V) y Svalbard (31X/33X/35X/37X).
    static func zona(lat: Double, lon: Double) -> Int {
        let l = normalizarLon(lon)
        var z = Int(((l + 180) / 6).rounded(.down)) + 1
        if z > 60 { z = 60 }
        if lat >= 56 && lat < 64 && l >= 3 && l < 12 { z = 32 }
        if lat >= 72 && lat < 84 {
            if l >= 0 && l < 9 { z = 31 } else if l >= 9 && l < 21 { z = 33 } else if l >= 21 && l < 33 { z = 35 } else if l >= 33 && l < 42 { z = 37 }
        }
        return z
    }

    /// Banda de latitud C…X (X abarca 72…84); «?» fuera de −80…84.
    static func banda(lat: Double) -> Character {
        guard lat >= -80 && lat <= 84 else { return "?" }
        let letras = Array("CDEFGHJKLMNPQRSTUVWX")
        let i = min(letras.count - 1, max(0, Int(((lat + 80) / 8).rounded(.down))))
        return letras[i]
    }

    static func meridianoCentral(_ zona: Int) -> Double { Double(zona) * 6 - 183 }

    static func desde(lat: Double, lon: Double, zonaForzada: Int? = nil) -> UTMGeo {
        let z = zonaForzada ?? zona(lat: lat, lon: lon)
        let phi = rad(lat)
        let lam = rad(normalizarLon(lon - meridianoCentral(z)))
        let s = sin(phi)
        let t = sinh(atanh(s) - e * atanh(e * s))
        let xiP = atan2(t, cos(lam))
        let etaP = atanh(sin(lam) / (1 + t * t).squareRoot())
        var xi = xiP, eta = etaP
        for j in 1...6 {
            let c = alfa[j - 1], k = Double(2 * j)
            xi += c * sin(k * xiP) * cosh(k * etaP)
            eta += c * cos(k * xiP) * sinh(k * etaP)
        }
        let sur = lat < 0
        return UTMGeo(zona: z, banda: banda(lat: lat), sur: sur,
                      este: falsoEste + k0 * aa * eta,
                      norte: k0 * aa * xi + (sur ? falsoNorteSur : 0))
    }

    /// UTM → (lat, lon) WGS84.
    static func aLatLon(zona: Int, sur: Bool, este: Double, norte: Double) -> (lat: Double, lon: Double) {
        let xi = (norte - (sur ? falsoNorteSur : 0)) / (k0 * aa)
        let eta = (este - falsoEste) / (k0 * aa)
        var xiP = xi, etaP = eta
        for j in 1...6 {
            let c = beta[j - 1], k = Double(2 * j)
            xiP -= c * sin(k * xi) * cosh(k * eta)
            etaP -= c * cos(k * xi) * sinh(k * eta)
        }
        let sinhEta = sinh(etaP), cosXi = cos(xiP)
        let tauP = sin(xiP) / (sinhEta * sinhEta + cosXi * cosXi).squareRoot()
        let lam = atan2(sinhEta, cosXi)
        var tau = tauP
        for _ in 0..<6 {
            let sigma = sinh(e * atanh(e * tau / (1 + tau * tau).squareRoot()))
            let tauI = tau * (1 + sigma * sigma).squareRoot() - sigma * (1 + tau * tau).squareRoot()
            let d = (tauP - tauI) / (1 + tauI * tauI).squareRoot() * (1 + (1 - e2) * tau * tau) / ((1 - e2) * (1 + tau * tau).squareRoot())
            tau += d
            if abs(d) < 1e-14 { break }
        }
        return (grados(atan(tau)), normalizarLon(meridianoCentral(zona) + grados(lam)))
    }
}
