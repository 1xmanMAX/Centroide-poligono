import SwiftUI

// Marcador de posición: el módulo Escáner lo sustituye.
struct ScannerHomeView: View {
    var body: some View {
        NavigationStack { Text("Documentos").navigationTitle("Documentos") }
    }
}

enum ScannerDemo {
    static func sembrar() {}
}
