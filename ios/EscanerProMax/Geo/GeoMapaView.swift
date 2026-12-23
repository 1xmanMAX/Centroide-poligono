import SwiftUI
import MapKit

/// Grupo de fotos cercanas en el mapa.
struct GrupoMapa: Identifiable {
    let id: String
    let coordenada: CLLocationCoordinate2D
    let fotos: [FotoGeo]
}

enum GeoAgrupar {
    /// Agrupa por celdas de una rejilla en grados (tamaño = fracción del área visible).
    static func grupos(_ fotos: [FotoGeo], celda: Double) -> [GrupoMapa] {
        let c = max(celda, 1e-6)
        var d: [String: [FotoGeo]] = [:]
        for f in fotos where f.tieneGPS {
            let k = "\(Int((f.lat! / c).rounded(.down))):\(Int((f.lon! / c).rounded(.down)))"
            d[k, default: []].append(f)
        }
        return d.map { k, v in
            let lat = v.compactMap(\.lat).reduce(0, +) / Double(v.count)
            let lon = v.compactMap(\.lon).reduce(0, +) / Double(v.count)
            return GrupoMapa(id: k + "#\(v.count)", coordenada: CLLocationCoordinate2D(latitude: lat, longitude: lon),
                             fotos: v.sorted { $0.fecha > $1.fecha })
        }
        .sorted { $0.id < $1.id }
    }

    static func region(_ fotos: [FotoGeo]) -> MKCoordinateRegion? {
        let p = fotos.filter(\.tieneGPS)
        guard let lat0 = p.compactMap(\.lat).min(), let lat1 = p.compactMap(\.lat).max(),
              let lon0 = p.compactMap(\.lon).min(), let lon1 = p.compactMap(\.lon).max() else { return nil }
        return MKCoordinateRegion(center: CLLocationCoordinate2D(latitude: (lat0 + lat1) / 2, longitude: (lon0 + lon1) / 2),
                                  span: MKCoordinateSpan(latitudeDelta: max(0.003, (lat1 - lat0) * 1.6),
                                                         longitudeDelta: max(0.003, (lon1 - lon0) * 1.6)))
    }
}

/// Mapa del proyecto: chinchetas con miniatura, agrupadas según el zoom.
struct GeoMapaView: View {
    let proyecto: UUID
    @ObservedObject private var store = GeoStore.shared
    @State private var posicion: MapCameraPosition = .automatic
    @State private var span: Double = 0.01
    @State private var visor: IdFoto?
    @State private var compartir: URLsCompartidas?
    @State private var estilo = 0

    private var fotos: [FotoGeo] { store.indice(proyecto)?.fotosOrdenadas ?? [] }
    private var nombre: String { store.indice(proyecto)?.proyecto.nombre ?? "Proyecto" }

    var body: some View {
        let grupos = GeoAgrupar.grupos(fotos, celda: span / 5)
        Map(position: $posicion) {
            ForEach(grupos) { g in
                Annotation("", coordinate: g.coordenada, anchor: .bottom) {
                    chincheta(g)
                }
            }
            UserAnnotation()
        }
        .mapStyle(estilo == 0 ? .standard(elevation: .realistic, pointsOfInterest: .excludingAll)
                               : .hybrid(elevation: .realistic, pointsOfInterest: .excludingAll))
        .mapControls {
            MapCompass()
            MapScaleView()
            MapUserLocationButton()
        }
        .onMapCameraChange(frequency: .onEnd) { ctx in
            span = max(ctx.region.span.latitudeDelta, ctx.region.span.longitudeDelta)
        }
        .onAppear {
            if let r = GeoAgrupar.region(fotos) {
                posicion = .region(r)
                span = max(r.span.latitudeDelta, r.span.longitudeDelta)
            }
        }
        .safeAreaInset(edge: .bottom) {
            HStack {
                Label("\(fotos.filter(\.tieneGPS).count) fotos con GPS", systemImage: "mappin.and.ellipse")
                    .font(.subheadline.weight(.semibold))
                if fotos.contains(where: { !$0.tieneGPS }) {
                    Text("· \(fotos.filter { !$0.tieneGPS }.count) sin GPS").font(.subheadline).foregroundStyle(.secondary)
                }
                Spacer()
                Picker("Estilo", selection: $estilo) {
                    Image(systemName: "map").tag(0)
                    Image(systemName: "globe.americas.fill").tag(1)
                }
                .pickerStyle(.segmented)
                .frame(width: 110)
            }
            .padding(12)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.horizontal)
            .padding(.bottom, 6)
        }
        .navigationTitle("Mapa")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button { exportar(.kml) } label: { Label("KML (Google Earth)", systemImage: "globe") }
                    Button { exportar(.gpx) } label: { Label("GPX (GPS)", systemImage: "point.topleft.down.to.point.bottomright.curvepath") }
                    Button { exportar(.csv) } label: { Label("CSV (Excel)", systemImage: "tablecells") }
                } label: {
                    Label("Exportar puntos", systemImage: "square.and.arrow.up")
                }
            }
        }
        .fullScreenCover(item: $visor) { v in
            GeoVisorView(proyecto: proyecto, fotos: fotos.filter(\.tieneGPS).map(\.id), inicial: v.id)
        }
        .sheet(item: $compartir) { c in ShareSheet(items: c.urls) }
    }

    private func chincheta(_ g: GrupoMapa) -> some View {
        Button {
            if g.fotos.count == 1, let f = g.fotos.first {
                visor = IdFoto(id: f.id)
            } else {
                withAnimation {
                    posicion = .region(MKCoordinateRegion(center: g.coordenada,
                                                          span: MKCoordinateSpan(latitudeDelta: span / 4, longitudeDelta: span / 4)))
                }
            }
        } label: {
            VStack(spacing: 0) {
                ZStack(alignment: .topTrailing) {
                    if let f = g.fotos.first {
                        GeoMiniatura(url: store.url(f, proyecto: proyecto), lado: 140)
                            .frame(width: 52, height: 52)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    if g.fotos.count > 1 {
                        Text("\(g.fotos.count)")
                            .font(.caption2.bold())
                            .foregroundStyle(.white)
                            .padding(.horizontal, 6).padding(.vertical, 2)
                            .background(Capsule().fill(.tint))
                            .offset(x: 8, y: -8)
                    }
                }
                .padding(3)
                .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(.white))
                .shadow(color: .black.opacity(0.3), radius: 4, y: 2)
                Image(systemName: "triangle.fill")
                    .font(.system(size: 10))
                    .foregroundStyle(.white)
                    .rotationEffect(.degrees(180))
                    .offset(y: -3)
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(g.fotos.count == 1 ? "Foto del \(GeoFormato.fechaHora(g.fotos[0].fecha))" : "\(g.fotos.count) fotos")
    }

    enum Formato { case kml, gpx, csv }

    private func exportar(_ f: Formato) {
        let base = FileStore.nombreSeguro(nombre)
        let carpeta = GeoExportador.carpetaNueva("Puntos")
        let (texto, ext) : (String, String) = switch f {
        case .kml: (GeoExport.kml(fotos, proyecto: nombre), "kml")
        case .gpx: (GeoExport.gpx(fotos, proyecto: nombre), "gpx")
        case .csv: (GeoExport.csv(fotos), "csv")
        }
        let url = carpeta.appending(path: "\(base).\(ext)")
        if (try? texto.write(to: url, atomically: true, encoding: .utf8)) != nil { compartir = URLsCompartidas(urls: [url]) }
    }
}
