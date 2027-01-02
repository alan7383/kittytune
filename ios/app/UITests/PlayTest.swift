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

    /// A song among the results. The simulator sometimes checks no certificate for a minute, and nothing loads: then it is asked again.
    func findSong(_ name: String) -> XCUIElement {
        let song = app.buttons.matching(NSPredicate(format: "label CONTAINS[c] %@ AND NOT label BEGINSWITH 'Top result'", name)).firstMatch
        for _ in 1...4 where !song.waitForExistence(timeout: 40) {
            print("Nothing found yet: asked again")
            app.switches["All"].tap(); pause(2); app.switches["Tracks"].tap()
        }
        return song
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
        let song = findSong("Invincible")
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

/// Goes through what the player shows, for a person to look at afterwards.
final class LookTest: Screen {
    private func at(_ x: Double, _ y: Double) -> XCUICoordinate { app.coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)) }

    func testShowsThePlayer() {
        tap(labelled("Search tracks"), "search-field")
        pause(3); app.typeText("Cartoon On & On\n")
        tap(app.switches["Tracks"], "tracks-filter")
        pause(3)
        tap(findSong("On & On"), "song")
        pause(12); at(0.35, 0.83).tap(); pause(6); keep("player")
        at(0.853, 0.816).tap(); pause(1); keep("skipping"); pause(6); keep("skipped")
        // Half-way between two covers, and back.
        at(0.8, 0.35).press(forDuration: 0.1, thenDragTo: at(0.45, 0.35), withVelocity: 120, thenHoldForDuration: 1); pause(6); keep("swiped")
        at(0.77, 0.59).tap(); pause(8); keep("lyrics"); at(0.07, 0.093).tap(); pause(3); keep("lyrics-closed")
        for _ in 1...5 { at(0.77, 0.59).tap(); pause(1); at(0.07, 0.093).tap(); pause(1) }  // measuring the lines once closed the app
        pause(2); keep("lyrics-again")
        at(0.885, 0.905).tap(); pause(4); keep("queue"); at(0.5, 0.12).tap(); pause(3)
        keep("after-queue")
        // Pulled down and let go, then closed.
        at(0.5, 0.3).press(forDuration: 0.1, thenDragTo: at(0.5, 0.42), withVelocity: 150, thenHoldForDuration: 1); pause(3); keep("pulled")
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

/// The main pages on an iPad, upright and on its side, for a person to look at.
final class PadTest: Screen {
    func testShowsThePages() {
        let there = labelled("Search tracks").waitForExistence(timeout: 60)
        pause(12); keep("home"); XCTAssertTrue(there, "The home did not show")
        tap(tab("Library"), "library"); pause(5); keep("library")
        tap(tab("Home"), "home"); pause(2)
        tap(labelled("Search tracks"), "search-field"); pause(3); app.typeText("DEAF KEV Invincible\n")
        tap(app.switches["Tracks"], "tracks-filter"); pause(4); keep("results")
        tap(findSong("Invincible"), "song")
        pause(10); XCTAssertEqual(app.state, .runningForeground, "It closed once the song was chosen")
        XCUIDevice.shared.orientation = .landscapeLeft; pause(5); keep("results-wide")
        XCUIDevice.shared.orientation = .portrait; pause(4)
        XCTAssertTrue(openPlayer(), "The app's folder was not found")
        pause(8); keep("player")
        XCUIDevice.shared.orientation = .landscapeLeft; pause(6); keep("player-wide")
        XCUIDevice.shared.orientation = .portrait
        XCTAssertEqual(app.state, .runningForeground)
    }

    /// A song only FairPlay may decrypt, which no simulator does: the app says so, or plays another, and stays open.
    func testStaysOpenWithAProtectedSong() {
        tap(labelled("Search tracks"), "search-field"); pause(3); app.typeText("Alan Walker Faded\n")
        tap(app.switches["Tracks"], "tracks-filter"); tap(findSong("Faded"), "song")
        pause(20); keep("protected")
        XCTAssertEqual(app.state, .runningForeground)
    }

    /// With its name shown under it, a tab says that name twice.
    private func tab(_ name: String) -> XCUIElement { app.buttons.matching(NSPredicate(format: "label == %@ OR label == %@", name, "\(name), \(name)")).firstMatch }

    /// Installing the app again can move its folder, so it is looked for beside the one it had.
    private func openPlayer() -> Bool {
        guard let home = ProcessInfo.processInfo.environment["HOME_OF_APP"] else { return false }
        let all = URL(fileURLWithPath: home).deletingLastPathComponent(), files = FileManager.default
        let ours = ((try? files.contentsOfDirectory(at: all, includingPropertiesForKeys: nil)) ?? []).filter { files.fileExists(atPath: $0.path + "/Library/Preferences/soundtune_auth.plist") }
        return ours.map { files.createFile(atPath: $0.path + "/tmp/open-player", contents: nil) }.contains(true)
    }
}
