import UIKit

/// Archivos de salida de Foto GPS: KML, GPX, CSV, ZIP y PDF «panel fotográfico».
enum GeoExport {
    // MARK: Texto

    static func xml(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;").replacingOccurrences(of: "\"", with: "&quot;")
            .replacingOccurrences(of: "'", with: "&apos;")
    }

    static func nombreFoto(_ f: FotoGeo, numero: Int) -> String {
        let d = DateFormatter()
        d.locale = Locale(identifier: "en_US_POSIX")
        d.dateFormat = "yyyy-MM-dd_HH-mm"
        var n = String(format: "%03d_%@", numero, d.string(from: f.fecha))
        if let e = f.etiqueta, !e.isEmpty { n += "_" + FileStore.nombreSeguro(e, porDefecto: "") }
        return n + ".jpg"
    }

    private static func descripcionPunto(_ f: FotoGeo) -> String {
        var partes = [GeoFormato.fechaHora(f.fecha)]
        if let d = f.direccion, !d.isEmpty { partes.append(d) }
        if !f.descripcion.isEmpty { partes.append(f.descripcion) }
        if let e = f.etiqueta { partes.append("#\(e)") }
        return partes.joined(separator: " · ")
    }

    static func kml(_ fotos: [FotoGeo], proyecto: String) -> String {
        var s = """
        <?xml version="1.0" encoding="UTF-8"?>
        <kml xmlns="http://www.opengis.net/kml/2.2">
        <Document>
        <name>\(xml(proyecto))</name>

        """
        for (i, f) in fotos.enumerated() where f.tieneGPS {
            let alt = f.altitud.map { String(format: "%.1f", $0) } ?? "0"
            s += """
            <Placemark>
            <name>Foto \(i + 1)</name>
            <description>\(xml(descripcionPunto(f)))</description>
            <TimeStamp><when>\(GeoFormato.iso(f.fecha))</when></TimeStamp>
            <Point><coordinates>\(String(format: "%.7f,%.7f", f.lon!, f.lat!)),\(alt)</coordinates></Point>
            </Placemark>

            """
        }
        s += "</Document>\n</kml>\n"
        return s
    }

    static func gpx(_ fotos: [FotoGeo], proyecto: String) -> String {
        var s = """
        <?xml version="1.0" encoding="UTF-8"?>
        <gpx version="1.1" creator="Escáner Pro Max" xmlns="http://www.topografix.com/GPX/1/1">
        <metadata><name>\(xml(proyecto))</name></metadata>

        """
        for (i, f) in fotos.enumerated() where f.tieneGPS {
            s += "<wpt lat=\"\(String(format: "%.7f", f.lat!))\" lon=\"\(String(format: "%.7f", f.lon!))\">"
            if let a = f.altitud { s += "<ele>\(String(format: "%.1f", a))</ele>" }
            s += "<time>\(GeoFormato.iso(f.fecha))</time><name>Foto \(i + 1)</name>"
            s += "<desc>\(xml(descripcionPunto(f)))</desc></wpt>\n"
        }
        s += "</gpx>\n"
        return s
    }

    static func csvCampo(_ s: String) -> String {
        s.contains(where: { $0 == "," || $0 == "\"" || $0 == "\n" || $0 == "\r" })
            ? "\"" + s.replacingOccurrences(of: "\"", with: "\"\"") + "\"" : s
    }

    static let cabeceraCSV = ["n", "archivo", "fecha", "latitud", "longitud", "altitud_m", "precision_m", "rumbo",
                              "gms", "direccion", "etiqueta", "descripcion"]

    static func csv(_ fotos: [FotoGeo]) -> String {
        var filas = [cabeceraCSV.joined(separator: ",")]
        for (i, f) in fotos.enumerated() {
            let num: (Double?, String) -> String = { v, fmt in v.map { String(format: fmt, $0) } ?? "" }
            let campos = [
                "\(i + 1)", nombreFoto(f, numero: i + 1), GeoFormato.iso(f.fecha),
                num(f.tieneGPS ? f.lat : nil, "%.7f"), num(f.tieneGPS ? f.lon : nil, "%.7f"),
                num(f.altitud, "%.1f"), num(f.precision, "%.0f"), num(f.rumbo, "%.0f"),
                f.tieneGPS ? GeoFormato.gms(f.lat!, f.lon!) : "",
                f.direccion ?? "", f.etiqueta ?? "", f.descripcion,
            ]
            filas.append(campos.map(csvCampo).joined(separator: ","))
        }
        return "\u{FEFF}" + filas.joined(separator: "\r\n") + "\r\n"
    }

    // MARK: PDF panel fotográfico

    static func paginasPanel(fotos: Int, porPagina: Int) -> Int {
        max(1, Int((Double(fotos) / Double(max(1, porPagina))).rounded(.up)))
    }

    /// Panel fotográfico A4 vertical: 2 (una columna) o 4 (2×2) fotos por página con pie numerado.
    static func pdfPanel(fotos: [(FotoGeo, URL)], proyecto: String, porPagina: Int, sello: Bool, destino: URL) throws {
        let pagina = CGRect(x: 0, y: 0, width: 595, height: 842)
        let margen: CGFloat = 32
        let total = paginasPanel(fotos: fotos.count, porPagina: porPagina)
        let columnas = porPagina >= 4 ? 2 : 1
        let filas = porPagina >= 4 ? 2 : max(1, porPagina)
        let porPag = columnas * filas
        let renderer = UIGraphicsPDFRenderer(bounds: pagina)
        let tit: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 15, weight: .bold), .foregroundColor: UIColor.black]
        let sub: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 9), .foregroundColor: UIColor.darkGray]
        let pieNum: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 9, weight: .bold), .foregroundColor: UIColor.black]
        let pieTxt: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: porPag >= 4 ? 7.5 : 8.5), .foregroundColor: UIColor.darkGray]
        try renderer.writePDF(to: destino) { ctx in
            for p in 0..<total {
                ctx.beginPage()
                // Cabecera
                (proyecto as NSString).draw(at: CGPoint(x: margen, y: 22), withAttributes: tit)
                let cab = "Panel fotográfico · \(fotos.count) fotos · \(GeoFormato.diaCorto(Date()))"
                (cab as NSString).draw(at: CGPoint(x: margen, y: 42), withAttributes: sub)
                UIColor.lightGray.setFill()
                UIRectFill(CGRect(x: margen, y: 58, width: pagina.width - margen * 2, height: 0.6))
                // Pie de página
                let np = "Página \(p + 1) de \(total)" as NSString
                let tnp = np.size(withAttributes: sub)
                np.draw(at: CGPoint(x: pagina.width - margen - tnp.width, y: pagina.height - 24), withAttributes: sub)
                ("Escáner Pro Max · Foto GPS" as NSString).draw(at: CGPoint(x: margen, y: pagina.height - 24), withAttributes: sub)

                let area = CGRect(x: margen, y: 68, width: pagina.width - margen * 2, height: pagina.height - 68 - 34)
                let hueco: CGFloat = 12
                let celdaW = (area.width - hueco * CGFloat(columnas - 1)) / CGFloat(columnas)
                let celdaH = (area.height - hueco * CGFloat(filas - 1)) / CGFloat(filas)
                let altoPie: CGFloat = porPag >= 4 ? 58 : 62
                for k in 0..<porPag {
                    let i = p * porPag + k
                    guard i < fotos.count else { break }
                    let (f, url) = fotos[i]
                    let c = k % columnas, r = k / columnas
                    let celda = CGRect(x: area.minX + CGFloat(c) * (celdaW + hueco), y: area.minY + CGFloat(r) * (celdaH + hueco),
                                       width: celdaW, height: celdaH)
                    let marcoFoto = CGRect(x: celda.minX, y: celda.minY, width: celda.width, height: celda.height - altoPie)
                    UIColor(white: 0.95, alpha: 1).setFill()
                    UIRectFill(marcoFoto)
                    if let data = GeoImagen.exportar(url, foto: f, calidad: .ligera, sello: sello), let img = UIImage(data: data) {
                        img.draw(in: ajustar(img.size, en: marcoFoto))
                    }
                    var y = marcoFoto.maxY + 4
                    let titulo = "Foto \(i + 1) · \(GeoFormato.fechaHora(f.fecha))" + (f.etiqueta.map { "  #\($0)" } ?? "")
                    (titulo as NSString).draw(at: CGPoint(x: celda.minX, y: y), withAttributes: pieNum)
                    y += 13
                    var lineas: [String] = []
                    if f.tieneGPS { lineas.append("\(GeoFormato.decimal(f.lat!, f.lon!))  ·  \(GeoFormato.gms(f.lat!, f.lon!))") }
                    else { lineas.append("Sin ubicación GPS") }
                    if let d = f.direccion, !d.isEmpty { lineas.append(d) }
                    if !f.descripcion.isEmpty { lineas.append(f.descripcion) }
                    let texto = lineas.joined(separator: "\n") as NSString
                    texto.draw(with: CGRect(x: celda.minX, y: y, width: celda.width, height: celda.maxY - y),
                               options: [.usesLineFragmentOrigin, .truncatesLastVisibleLine], attributes: pieTxt, context: nil)
                }
            }
        }
    }

    static func ajustar(_ tam: CGSize, en marco: CGRect) -> CGRect {
        guard tam.width > 0, tam.height > 0 else { return marco }
        let e = min(marco.width / tam.width, marco.height / tam.height)
        let w = tam.width * e, h = tam.height * e
        return CGRect(x: marco.midX - w / 2, y: marco.midY - h / 2, width: w, height: h)
    }
}

/// ZIP sin compresión («store»): los JPG ya están comprimidos. Sin dependencias externas.
struct ZipGeo {
    private struct Entrada { let nombre: Data; let crc: UInt32; let tam: UInt32; let offset: UInt32; let hora: UInt16; let fecha: UInt16 }
    private var entradas: [Entrada] = []
    private let handle: FileHandle
    private var offset: UInt32 = 0

    init(destino: URL) throws {
        FileStore.fm.createFile(atPath: destino.path, contents: nil)
        handle = try FileHandle(forWritingTo: destino)
    }

    static let tablaCRC: [UInt32] = (0..<256).map { n -> UInt32 in
        var c = UInt32(n)
        for _ in 0..<8 { c = (c & 1) != 0 ? 0xEDB88320 ^ (c >> 1) : c >> 1 }
        return c
    }

    static func crc32(_ d: Data) -> UInt32 {
        var c: UInt32 = 0xFFFFFFFF
        d.withUnsafeBytes { (p: UnsafeRawBufferPointer) in
            for b in p { c = tablaCRC[Int((c ^ UInt32(b)) & 0xFF)] ^ (c >> 8) }
        }
        return c ^ 0xFFFFFFFF
    }

    private static func dos(_ d: Date) -> (UInt16, UInt16) {
        let c = Calendar(identifier: .gregorian).dateComponents([.year, .month, .day, .hour, .minute, .second], from: d)
        let h: Int = c.hour ?? 0, mi: Int = c.minute ?? 0, se: Int = c.second ?? 0
        let an: Int = max(0, (c.year ?? 1980) - 1980), me: Int = c.month ?? 1, di: Int = c.day ?? 1
        let vh: Int = (h << 11) | (mi << 5) | (se / 2)
        let vf: Int = (an << 9) | (me << 5) | di
        let hora = UInt16(truncatingIfNeeded: vh)
        let fecha = UInt16(truncatingIfNeeded: vf)
        return (hora, fecha)
    }

    private func le16(_ v: UInt16) -> Data { withUnsafeBytes(of: v.littleEndian) { Data($0) } }
    private func le32(_ v: UInt32) -> Data { withUnsafeBytes(of: v.littleEndian) { Data($0) } }

    mutating func agregar(_ nombre: String, datos: Data, fecha: Date = Date()) throws {
        let n = Data(nombre.utf8)
        let crc = Self.crc32(datos)
        let (h, f) = Self.dos(fecha)
        var cab = Data()
        cab += le32(0x04034b50); cab += le16(20); cab += le16(0x0800); cab += le16(0)
        cab += le16(h); cab += le16(f); cab += le32(crc)
        cab += le32(UInt32(datos.count)); cab += le32(UInt32(datos.count))
        cab += le16(UInt16(n.count)); cab += le16(0); cab += n
        try handle.write(contentsOf: cab)
        try handle.write(contentsOf: datos)
        entradas.append(Entrada(nombre: n, crc: crc, tam: UInt32(datos.count), offset: offset, hora: h, fecha: f))
        offset += UInt32(cab.count + datos.count)
    }

    mutating func cerrar() throws {
        var central = Data()
        for e in entradas {
            central += le32(0x02014b50); central += le16(20); central += le16(20); central += le16(0x0800); central += le16(0)
            central += le16(e.hora); central += le16(e.fecha); central += le32(e.crc)
            central += le32(e.tam); central += le32(e.tam)
            central += le16(UInt16(e.nombre.count)); central += le16(0); central += le16(0)
            central += le16(0); central += le16(0); central += le32(0); central += le32(e.offset)
            central += e.nombre
        }
        var fin = Data()
        fin += le32(0x06054b50); fin += le16(0); fin += le16(0)
        fin += le16(UInt16(entradas.count)); fin += le16(UInt16(entradas.count))
        fin += le32(UInt32(central.count)); fin += le32(offset); fin += le16(0)
        try handle.write(contentsOf: central + fin)
        try handle.close()
    }

    /// Número de entradas según el registro final (para comprobar el archivo).
    static func numeroEntradas(_ zip: Data) -> Int? {
        guard zip.count >= 22 else { return nil }
        let fin = zip.suffix(22)
        let b = [UInt8](fin)
        guard b[0] == 0x50, b[1] == 0x4b, b[2] == 0x05, b[3] == 0x06 else { return nil }
        return Int(b[10]) | Int(b[11]) << 8
    }
}
