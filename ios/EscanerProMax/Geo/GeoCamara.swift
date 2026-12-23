import SwiftUI
import AVFoundation
import UIKit
import ImageIO

/// Cámara propia (AVFoundation): máxima calidad, lentes 0,5×/1×/2× y orientación real del dispositivo.
@MainActor
final class GeoCamara: NSObject, ObservableObject {
    enum Estado { case preparando, lista, sinPermiso, sinCamara }

    @Published private(set) var estado: Estado = .preparando
    @Published private(set) var lentes: [CGFloat] = []
    @Published var lente: CGFloat = 1
    @Published var flash: AVCaptureDevice.FlashMode = .auto
    @Published private(set) var disparando = false
    @Published private(set) var tieneFlash = false

    let session = AVCaptureSession()
    private let salida = AVCapturePhotoOutput()
    private let cola = DispatchQueue(label: "geo.camara")
    private var dispositivo: AVCaptureDevice?
    private var base: CGFloat = 1 // factor de zoom que equivale a «1×»
    private var coordinador: AVCaptureDevice.RotationCoordinator?
    private var observacion: NSKeyValueObservation?
    private weak var capaPrevia: AVCaptureVideoPreviewLayer?
    private var alTerminar: ((Data?) -> Void)?

    func preparar() async {
        guard estado == .preparando else { return }
        #if targetEnvironment(simulator)
        estado = .sinCamara
        return
        #else
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: break
        case .notDetermined:
            guard await AVCaptureDevice.requestAccess(for: .video) else { estado = .sinPermiso; return }
        default:
            estado = .sinPermiso; return
        }
        let tipos: [AVCaptureDevice.DeviceType] = [.builtInTripleCamera, .builtInDualWideCamera, .builtInDualCamera, .builtInWideAngleCamera]
        let busqueda = AVCaptureDevice.DiscoverySession(deviceTypes: tipos, mediaType: .video, position: .back)
        guard let d = tipos.lazy.compactMap({ t in busqueda.devices.first { $0.deviceType == t } }).first,
              let entrada = try? AVCaptureDeviceInput(device: d) else { estado = .sinCamara; return }
        dispositivo = d
        let tieneUltra = d.deviceType == .builtInTripleCamera || d.deviceType == .builtInDualWideCamera
        if tieneUltra, let primero = d.virtualDeviceSwitchOverVideoZoomFactors.first {
            base = CGFloat(truncating: primero)
            lentes = [0.5, 1, 2]
        } else {
            base = 1
            lentes = d.maxAvailableVideoZoomFactor >= 2 ? [1, 2] : [1]
        }
        lente = 1
        tieneFlash = d.hasFlash
        let session = self.session
        let salida = self.salida
        let base = self.base
        await withCheckedContinuation { (c: CheckedContinuation<Void, Never>) in
            cola.async {
                session.beginConfiguration()
                session.sessionPreset = .photo
                if session.canAddInput(entrada) { session.addInput(entrada) }
                if session.canAddOutput(salida) { session.addOutput(salida) }
                salida.maxPhotoQualityPrioritization = .quality
                if let dims = d.activeFormat.supportedMaxPhotoDimensions.max(by: { Int($0.width) * Int($0.height) < Int($1.width) * Int($1.height) }) {
                    salida.maxPhotoDimensions = dims
                }
                session.commitConfiguration()
                if (try? d.lockForConfiguration()) != nil {
                    d.videoZoomFactor = min(d.maxAvailableVideoZoomFactor, base)
                    d.unlockForConfiguration()
                }
                session.startRunning()
                c.resume()
            }
        }
        estado = .lista
        #endif
    }

    func conectar(capa: AVCaptureVideoPreviewLayer) {
        capaPrevia = capa
        guard let d = dispositivo else { return }
        let c = AVCaptureDevice.RotationCoordinator(device: d, previewLayer: capa)
        coordinador = c
        observacion = c.observe(\.videoRotationAngleForHorizonLevelPreview, options: [.initial, .new]) { [weak capa] coord, _ in
            let angulo = coord.videoRotationAngleForHorizonLevelPreview
            DispatchQueue.main.async {
                if let con = capa?.connection, con.isVideoRotationAngleSupported(angulo) { con.videoRotationAngle = angulo }
            }
        }
    }

    func detener() {
        let session = self.session
        cola.async { session.stopRunning() }
        observacion = nil
    }

    func elegirLente(_ l: CGFloat) {
        lente = l
        guard let d = dispositivo else { return }
        let z = min(d.maxAvailableVideoZoomFactor, max(d.minAvailableVideoZoomFactor, l * base))
        cola.async {
            if (try? d.lockForConfiguration()) != nil {
                d.ramp(toVideoZoomFactor: z, withRate: 12)
                d.unlockForConfiguration()
            }
        }
    }

    /// Dispara a la máxima calidad. Devuelve los datos JPEG del original.
    func disparar(_ fin: @escaping (Data?) -> Void) {
        guard estado == .lista, !disparando else { return }
        disparando = true
        alTerminar = fin
        let ajustes: AVCapturePhotoSettings
        if salida.availablePhotoCodecTypes.contains(.jpeg) {
            ajustes = AVCapturePhotoSettings(format: [AVVideoCodecKey: AVVideoCodecType.jpeg,
                                                      AVVideoCompressionPropertiesKey: [AVVideoQualityKey: 0.97]])
        } else {
            ajustes = AVCapturePhotoSettings()
        }
        ajustes.photoQualityPrioritization = .quality
        ajustes.maxPhotoDimensions = salida.maxPhotoDimensions
        if tieneFlash, salida.supportedFlashModes.contains(flash) { ajustes.flashMode = flash }
        if let con = salida.connection(with: .video), let c = coordinador {
            let a = c.videoRotationAngleForHorizonLevelCapture
            if con.isVideoRotationAngleSupported(a) { con.videoRotationAngle = a }
        }
        salida.capturePhoto(with: ajustes, delegate: self)
    }

    fileprivate func terminar(_ datos: Data?) {
        disparando = false
        alTerminar?(datos)
        alTerminar = nil
    }
}

extension GeoCamara: AVCapturePhotoCaptureDelegate {
    nonisolated func photoOutput(_ output: AVCapturePhotoOutput, didFinishProcessingPhoto photo: AVCapturePhoto, error: Error?) {
        let datos = error == nil ? photo.fileDataRepresentation() : nil
        Task { @MainActor in self.terminar(datos) }
    }
}

/// Vista previa de AVFoundation.
struct GeoVistaPrevia: UIViewRepresentable {
    let camara: GeoCamara

    final class Vista: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var capa: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }

    func makeUIView(context: Context) -> Vista {
        let v = Vista()
        v.backgroundColor = .black
        v.capa.session = camara.session
        v.capa.videoGravity = .resizeAspect
        camara.conectar(capa: v.capa)
        return v
    }

    func updateUIView(_ uiView: Vista, context: Context) {}
}

/// Cámara del iPhone (UIImagePickerController): usa todo el procesado de Apple; nosotros añadimos la ubicación al guardar.
struct GeoCamaraSistema: UIViewControllerRepresentable {
    var alTerminar: (Data?) -> Void

    static var disponible: Bool { UIImagePickerController.isSourceTypeAvailable(.camera) }

    func makeUIViewController(context: Context) -> UIViewController {
        guard Self.disponible else {
            // Simulador: no hay cámara.
            let vc = UIHostingController(rootView: SinCamaraSistema { alTerminar(nil) })
            return vc
        }
        let p = UIImagePickerController()
        p.sourceType = .camera
        p.cameraCaptureMode = .photo
        p.delegate = context.coordinator
        return p
    }

    func updateUIViewController(_ vc: UIViewController, context: Context) {}

    func makeCoordinator() -> Coordinador { Coordinador(alTerminar) }

    final class Coordinador: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
        let alTerminar: (Data?) -> Void
        init(_ f: @escaping (Data?) -> Void) { alTerminar = f }

        func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
            guard let img = info[.originalImage] as? UIImage, let cg = img.cgImage else { alTerminar(nil); return }
            let meta = info[.mediaMetadata] as? [CFString: Any]
            let datos = GeoCamaraSistema.codificar(cg, orientacion: img.imageOrientation, metadatos: meta)
            alTerminar(datos)
        }

        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { alTerminar(nil) }
    }

    /// JPEG a calidad 0,97 conservando los metadatos de la cámara de Apple.
    nonisolated static func codificar(_ cg: CGImage, orientacion: UIImage.Orientation, metadatos: [CFString: Any]?) -> Data? {
        let salida = NSMutableData()
        guard let dest = CGImageDestinationCreateWithData(salida as CFMutableData, "public.jpeg" as CFString, 1, nil) else { return nil }
        var p = metadatos ?? [:]
        p[kCGImageDestinationLossyCompressionQuality] = 0.97
        p[kCGImagePropertyOrientation] = CGImagePropertyOrientation(orientacion).rawValue
        CGImageDestinationAddImage(dest, cg, p as CFDictionary)
        return CGImageDestinationFinalize(dest) ? salida as Data : nil
    }
}

extension CGImagePropertyOrientation {
    init(_ o: UIImage.Orientation) {
        switch o {
        case .up: self = .up
        case .down: self = .down
        case .left: self = .left
        case .right: self = .right
        case .upMirrored: self = .upMirrored
        case .downMirrored: self = .downMirrored
        case .leftMirrored: self = .leftMirrored
        case .rightMirrored: self = .rightMirrored
        @unknown default: self = .up
        }
    }
}

private struct SinCamaraSistema: View {
    let cerrar: () -> Void
    var body: some View {
        ContentUnavailableView {
            Label("Cámara no disponible", systemImage: "camera.badge.ellipsis")
        } description: {
            Text("Este dispositivo no tiene cámara.")
        } actions: {
            Button("Cerrar", action: cerrar).buttonStyle(.borderedProminent)
        }
    }
}
