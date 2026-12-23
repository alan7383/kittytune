import KittyTuneKit
import SwiftUI

@main
struct KittyTuneApp: App {
    var body: some Scene {
        WindowGroup { KittyTuneView().ignoresSafeArea().onOpenURL { MainKt.openLink(url: $0) } }
    }
}

private struct KittyTuneView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainKt.MainViewController(rive: RivePlayer(), tools: NativeLibraries())
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
