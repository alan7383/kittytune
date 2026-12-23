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
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
