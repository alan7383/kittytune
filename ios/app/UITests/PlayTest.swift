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

    func quiet(_ seconds: TimeInterval) {
        let clock = DateFormatter(); clock.dateFormat = "HH:mm:ss"
        pause(3); let from = clock.string(from: Date())
        pause(seconds); let to = clock.string(from: Date())
        if let folder = ProcessInfo.processInfo.environment["SHOTS"] { try? "\(from) \(to)".write(toFile: "\(folder)/\(type(of: self))-quiet.txt", atomically: true, encoding: .utf8) }
    }

    func pause(_ seconds: TimeInterval) { Thread.sleep(forTimeInterval: seconds) }
}

final class PlayTest: Screen {
    func testPlaysASong() {
        tap(labelled("Search tracks"), "search-field")
        pause(3); keep("search")
        app.typeText("DEAF KEV Invincible\n")
        // The best match can be a playlist, even an empty one, so only songs are asked for.
        tap(app.switches["Tracks"], "tracks-filter")
        pause(3)
        let song = app.buttons.matching(NSPredicate(format: "label CONTAINS[c] 'Invincible' AND NOT label BEGINSWITH 'Top result'")).firstMatch
        _ = song.waitForExistence(timeout: 60)
        keep("results")
        tap(song, "song", wait: 5)
        pause(15); keep("playing")
        app.swipeUp(); app.swipeUp(); app.swipeDown(); keep("scrolled")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.35, dy: 0.83)).tap()
        pause(8); keep("player")
        // Reading the screen stops it, so the measure is taken while nobody looks.
        quiet(25)
        app.swipeDown(); pause(3); keep("closed")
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
        pause(40); keep("page-later")
        XCTAssertEqual(app.state, .runningForeground)
    }
}
