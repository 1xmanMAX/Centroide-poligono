import UIKit

/// Copia de DNI/tarjeta: anverso y reverso en una sola página A4 a tamaño real ID-1 (85,6 × 54 mm, ISO/IEC 7810).
enum IDCardLayout {
    static let tarjetaMM = CGSize(width: 85.6, height: 54.0)
    static let a4MM = CGSize(width: 210, height: 297)
    static let radioMM: CGFloat = 3.18
    static let margenSuperiorMM: CGFloat = 45
    static let separacionMM: CGFloat = 18

    static func px(_ mm: CGFloat, dpi: CGFloat) -> CGFloat { mm / 25.4 * dpi }

    static func tamanoPagina(dpi: CGFloat) -> CGSize {
        CGSize(width: px(a4MM.width, dpi: dpi).rounded(), height: px(a4MM.height, dpi: dpi).rounded())
    }

    static func tamanoTarjeta(dpi: CGFloat) -> CGSize {
        CGSize(width: px(tarjetaMM.width, dpi: dpi), height: px(tarjetaMM.height, dpi: dpi))
    }

    /// Rectángulos (en píxeles a `dpi`) de anverso y reverso, centrados en horizontal y uno bajo otro.
    static func rects(dpi: CGFloat) -> (anverso: CGRect, reverso: CGRect) {
        let pagina = tamanoPagina(dpi: dpi)
        let t = tamanoTarjeta(dpi: dpi)
        let x = (pagina.width - t.width) / 2
        let y1 = px(margenSuperiorMM, dpi: dpi)
        let y2 = y1 + t.height + px(separacionMM, dpi: dpi)
        return (CGRect(x: x, y: y1, width: t.width, height: t.height), CGRect(x: x, y: y2, width: t.width, height: t.height))
    }

    static func textoMarca(finalidad: String, fecha: Date = .now) -> String {
        let f = finalidad.trimmingCharacters(in: .whitespacesAndNewlines)
        return "Copia solo para \(f.isEmpty ? "el trámite indicado" : f) · \(NombreAutomatico.formato(fecha))"
    }

    /// Compone la página. Las tarjetas se encajan (relleno) y se redondean las esquinas como una tarjeta real.
    static func componer(anverso: UIImage?, reverso: UIImage?, marca: String?, dpi: CGFloat = 300) -> UIImage {
        let pagina = tamanoPagina(dpi: dpi)
        let (ra, rr) = rects(dpi: dpi)
        let f = UIGraphicsImageRendererFormat()
        f.scale = 1
        f.opaque = true
        return UIGraphicsImageRenderer(size: pagina, format: f).image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(origin: .zero, size: pagina))
            for (img, r, titulo) in [(anverso, ra, "Anverso"), (reverso, rr, "Reverso")] {
                let ruta = UIBezierPath(roundedRect: r, cornerRadius: px(radioMM, dpi: dpi))
                ctx.cgContext.saveGState()
                if let img {
                    ruta.addClip()
                    img.draw(in: rellenar(img.size, en: r))
                } else {
                    UIColor(white: 0.96, alpha: 1).setFill()
                    ruta.fill()
                    let a: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: px(4, dpi: dpi)), .foregroundColor: UIColor.gray]
                    let s = titulo as NSString
                    let ts = s.size(withAttributes: a)
                    s.draw(at: CGPoint(x: r.midX - ts.width / 2, y: r.midY - ts.height / 2), withAttributes: a)
                }
                ctx.cgContext.restoreGState()
                UIColor(white: 0.75, alpha: 1).setStroke()
                ruta.lineWidth = max(1, px(0.15, dpi: dpi))
                ruta.stroke()
                if let marca, !marca.isEmpty { marcaDeAgua(marca, en: r, ctx: ctx.cgContext, dpi: dpi) }
            }
            if let marca, !marca.isEmpty {
                let a: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: px(3.2, dpi: dpi), weight: .medium),
                                                        .foregroundColor: UIColor(white: 0.35, alpha: 1)]
                let s = marca as NSString
                let ts = s.size(withAttributes: a)
                s.draw(at: CGPoint(x: (pagina.width - ts.width) / 2, y: rr.maxY + px(8, dpi: dpi)), withAttributes: a)
            }
        }
    }

    /// Escala para cubrir el rectángulo conservando la proporción (centrado).
    static func rellenar(_ tam: CGSize, en r: CGRect) -> CGRect {
        guard tam.width > 0, tam.height > 0 else { return r }
        let s = max(r.width / tam.width, r.height / tam.height)
        let w = tam.width * s, h = tam.height * s
        return CGRect(x: r.midX - w / 2, y: r.midY - h / 2, width: w, height: h)
    }

    /// Texto diagonal repetido y semitransparente sobre la tarjeta.
    static func marcaDeAgua(_ texto: String, en r: CGRect, ctx: CGContext, dpi: CGFloat) {
        ctx.saveGState()
        UIBezierPath(roundedRect: r, cornerRadius: px(radioMM, dpi: dpi)).addClip()
        ctx.translateBy(x: r.midX, y: r.midY)
        ctx.rotate(by: -.pi / 9)
        let a: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: px(3.4, dpi: dpi), weight: .bold),
                                                .foregroundColor: UIColor(red: 0.1, green: 0.1, blue: 0.45, alpha: 0.38)]
        let s = texto as NSString
        let ts = s.size(withAttributes: a)
        let paso = ts.height * 2.2
        var y = -r.height
        var fila = 0
        while y < r.height {
            let desplazamiento = fila % 2 == 0 ? 0 : ts.width * 0.35
            var x = -r.width - desplazamiento
            while x < r.width {
                s.draw(at: CGPoint(x: x, y: y), withAttributes: a)
                x += ts.width + px(6, dpi: dpi)
            }
            y += paso
            fila += 1
        }
        ctx.restoreGState()
    }
}
