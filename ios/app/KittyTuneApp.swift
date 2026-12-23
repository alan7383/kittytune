import KittyTuneKit
import SwiftUI
import UserNotifications

@main
struct KittyTuneApp: App {
    private let notifications = ForegroundNotifications()

    init() { UNUserNotificationCenter.current().delegate = notifications }

    var body: some Scene {
        WindowGroup { KittyTuneView().ignoresSafeArea().onOpenURL { MainKt.openLink(url: $0) } }
    }
}

/// iOS keeps the notifications of an open app to itself unless told to show them.
private final class ForegroundNotifications: NSObject, UNUserNotificationCenterDelegate {
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .list, .sound])
    }
}

private struct KittyTuneView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainKt.MainViewController(rive: RivePlayer(), tools: NativeLibraries())
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
