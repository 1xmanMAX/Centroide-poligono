import SwiftUI
import QuickLookThumbnailing

/// Miniatura de cualquier archivo (PDF o imagen) generada por iOS, con caché en memoria.
struct Miniatura: View {
    let url: URL
    var tamano = CGSize(width: 320, height: 320)
    @State private var imagen: UIImage?

    var body: some View {
        ZStack {
            Rectangle().fill(Color(.tertiarySystemFill))
            if let imagen {
                Image(uiImage: imagen).resizable().scaledToFill()
            } else {
                ProgressView()
            }
        }
        .clipped()
        .task(id: url) { imagen = await MiniaturaCache.shared.miniatura(url, tamano: tamano) }
    }
}

actor MiniaturaCache {
    static let shared = MiniaturaCache()
    private let cache = NSCache<NSString, UIImage>()

    func invalidar(_ url: URL) { cache.removeObject(forKey: url.path as NSString) }

    func miniatura(_ url: URL, tamano: CGSize) async -> UIImage? {
        let clave = url.path as NSString
        if let c = cache.object(forKey: clave) { return c }
        let escala = await MainActor.run { UIScreen.main.scale }
        let req = QLThumbnailGenerator.Request(fileAt: url, size: tamano, scale: escala, representationTypes: .thumbnail)
        let img = try? await QLThumbnailGenerator.shared.generateBestRepresentation(for: req).uiImage
        if let img { cache.setObject(img, forKey: clave) }
        return img
    }
}
