import SwiftUI

@main
struct EscanerProMaxApp: App {
    @AppStorage(Pref.paleta) private var paleta = AppPalette.morado.rawValue
    @AppStorage(Pref.apariencia) private var apariencia = AppAppearance.sistema.rawValue
    @StateObject private var boveda = VaultStore.shared

    init() {
        if Demo.activo { Demo.prepararDatos() }
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(boveda)
                .tint((AppPalette(rawValue: paleta) ?? .morado).color)
                .preferredColorScheme(Demo.esquemaForzado ?? (AppAppearance(rawValue: apariencia) ?? .sistema).colorScheme)
        }
    }
}

enum AppTab: String, Hashable, CaseIterable {
    case documentos, geo, boveda, ajustes
}

struct RootView: View {
    @State private var tab: AppTab = Demo.tabInicial
    @Environment(\.scenePhase) private var scenePhase
    @EnvironmentObject private var boveda: VaultStore

    var body: some View {
        TabView(selection: $tab) {
            ScannerHomeView()
                .tabItem { Label("Documentos", systemImage: "doc.viewfinder") }
                .tag(AppTab.documentos)
            GeoHomeView()
                .tabItem { Label("Foto GPS", systemImage: "location.viewfinder") }
                .tag(AppTab.geo)
            VaultView()
                .tabItem { Label("Bóveda", systemImage: "lock.shield") }
                .tag(AppTab.boveda)
            SettingsView()
                .tabItem { Label("Ajustes", systemImage: "gearshape") }
                .tag(AppTab.ajustes)
        }
        // Al salir de la app la Bóveda se bloquea y su contenido se tapa en el selector de apps.
        .overlay {
            if scenePhase != .active && boveda.desbloqueada {
                Rectangle().fill(.ultraThinMaterial).ignoresSafeArea()
                    .overlay(Image(systemName: "lock.fill").font(.largeTitle).foregroundStyle(.secondary))
            }
        }
        .onChange(of: scenePhase) { _, fase in
            if fase == .background { boveda.bloquear() }
        }
    }
}
