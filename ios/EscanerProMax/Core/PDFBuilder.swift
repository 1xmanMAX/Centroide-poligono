import UIKit

/// Construcción básica de PDF (una imagen por página, tamaño de la imagen a 150 ppp aprox.).
/// El módulo Escáner añade OCR invisible, tamaños A4/Carta y compresión.
enum PDFBuilder {
    static func pdfSimple(imagenes: [UIImage], nombre: String, calidadJPEG: CGFloat = 0.85) async throws -> URL {
        let destino = FileStore.temporal.appending(path: "\(FileStore.nombreSeguro(nombre))-\(UUID().uuidString.prefix(6)).pdf")
        try await Task.detached(priority: .userInitiated) {
            let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 842))
            try renderer.writePDF(to: destino) { ctx in
                for img in imagenes {
                    let pagina = paginaPara(img.size)
                    ctx.beginPage(withBounds: pagina, pageInfo: [:])
                    let data = img.jpegData(compressionQuality: calidadJPEG)
                    (data.flatMap(UIImage.init(data:)) ?? img).draw(in: pagina)
                }
            }
        }.value
        return destino
    }

    /// Página en puntos (72 ppp) que respeta la proporción de la imagen, con el lado largo de un A4.
    static func paginaPara(_ tam: CGSize) -> CGRect {
        guard tam.width > 0, tam.height > 0 else { return CGRect(x: 0, y: 0, width: 595, height: 842) }
        let largo: CGFloat = 842
        if tam.height >= tam.width {
            return CGRect(x: 0, y: 0, width: (largo * tam.width / tam.height).rounded(), height: largo)
        }
        return CGRect(x: 0, y: 0, width: largo, height: (largo * tam.height / tam.width).rounded())
    }
}
