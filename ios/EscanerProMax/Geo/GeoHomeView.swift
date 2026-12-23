import SwiftUI

// Marcador de posición: el módulo Foto GPS lo sustituye.
struct GeoHomeView: View {
    var body: some View {
        NavigationStack { Text("Foto GPS").navigationTitle("Foto GPS") }
    }
}

enum GeoDemo {
    static func sembrar() {}
}
