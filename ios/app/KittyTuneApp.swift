import KittyTuneKit
import SwiftUI

@main
struct KittyTuneApp: App {
    var body: some Scene {
        WindowGroup { KittyTuneView().ignoresSafeArea() }
    }
}

private struct KittyTuneView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
