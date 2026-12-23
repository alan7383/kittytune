import Foundation
import KittyTuneKit

/// The C libraries of the app, for the Kotlin side.
final class NativeLibraries: NSObject, NativeTools {
    func openBypass(args: [String]) -> Int32 {
        var pointers: [UnsafeMutablePointer<CChar>?] = args.map { strdup($0) } + [nil]
        defer { pointers.forEach { free($0) } }
        return kitty_bypass_open(Int32(args.count), &pointers)
    }

    func runBypass(socket: Int32) -> Int32 { kitty_bypass_run(socket) }
    func stopBypass(socket: Int32) -> Int32 { kitty_bypass_stop(socket) }
    func loadModel(path: String, threads: Int32) -> AiModel? { LiteModel(path: path, threads: threads).map(LoadedModel.init) }
}

private final class LoadedModel: NSObject, AiModel {
    private var model: LiteModel?

    init(_ model: LiteModel) { self.model = model }

    func run(input: Data) -> Data? { model?.run(input) }
    func close() { model = nil }
}
