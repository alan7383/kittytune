import XCTest

/// Compose draws the interface, so what is on it is found by its text. SHOTS is the folder for pictures and what was on screen.
class Screen: XCTestCase {
    let app = XCUIApplication(bundleIdentifier: "com.alananasss.kittytune")
    private var count = 0

    override func setUp() {
        continueAfterFailure = false
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
    }

    func keep(_ name: String) {
        count += 1
        guard let folder = ProcessInfo.processInfo.environment["SHOTS"] else { return }
        let file = "\(folder)/\(type(of: self))-\(count)-\(name)"
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: file + ".png"))
        try? app.debugDescription.write(toFile: file + ".txt", atomically: true, encoding: .utf8)
    }

    func labelled(_ text: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH[c] %@", text)).firstMatch
    }

    func tap(_ element: XCUIElement, _ what: String, wait: TimeInterval = 60) {
        if !element.waitForExistence(timeout: wait) { keep("no-\(what)"); XCTFail("Not on screen: \(what)"); return }
        element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
    }

    func pause(_ seconds: TimeInterval) { Thread.sleep(forTimeInterval: seconds) }
}

final class PlayTest: Screen {
    func testPlaysASong() {
        tap(labelled("Search tracks"), "search-field")
        pause(3); keep("search")
        app.typeText("ncs\n")
        pause(12); keep("results")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.4, dy: 0.45)).tap()
        pause(15); keep("playing")
        for _ in 0..<3 { app.swipeUp(); app.swipeDown() }
        keep("scrolled")
        tap(labelled("Home"), "home-tab", wait: 10)
        pause(5); keep("home")
        XCTAssertEqual(app.state, .runningForeground)
    }
}

final class SignInTest: Screen {
    func testOpensTheSignInPage() {
        tap(labelled("Let"), "welcome-button")
        pause(4); keep("access")
        tap(labelled("Connect with SoundCloud"), "connect")
        let alert = XCUIApplication(bundleIdentifier: "com.apple.springboard").buttons["Continue"]
        if alert.waitForExistence(timeout: 15) { keep("asks"); alert.tap() }
        pause(20); keep("page")
        XCTAssertEqual(app.state, .runningForeground)
    }
}
