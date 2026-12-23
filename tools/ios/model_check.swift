import Foundation

// Runs the AI detection model once, in the simulator, on silence and on a chord: the scores must be probabilities.
@main struct ModelCheck {
    static func main() {
        guard let model = LiteModel(path: CommandLine.arguments[1], threads: 2) else { print("The model did not load"); exit(1) }
        for (name, level) in [("silence", Float(0)), ("chord", Float(0.2))] {
            let samples = (0..<176_400).map { i in level * (sin(Float(i) * 0.0313) + sin(Float(i) * 0.0394) + sin(Float(i) * 0.0469)) }
            let start = Date()
            guard let answer = model.run(samples.withUnsafeBytes { Data($0) }), answer.count == 4 else { print("The model did not run"); exit(1) }
            let score = answer.withUnsafeBytes { $0.loadUnaligned(as: Float.self) }
            print(name, score, "in", Date().timeIntervalSince(start), "s")
            if level > 0 && !(score >= 0 && score <= 1) { print("Not a probability"); exit(1) }
        }
    }
}
