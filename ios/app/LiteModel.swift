import Foundation
import TensorFlowLiteC

/// A TensorFlow Lite model with one input and one output.
final class LiteModel {
    private let model: OpaquePointer
    private let interpreter: OpaquePointer

    init?(path: String, threads: Int32) {
        guard let model = TfLiteModelCreateFromFile(path) else { return nil }
        let options = TfLiteInterpreterOptionsCreate()
        TfLiteInterpreterOptionsSetNumThreads(options, threads)
        let made = TfLiteInterpreterCreate(model, options)
        TfLiteInterpreterOptionsDelete(options)
        guard let interpreter = made else { TfLiteModelDelete(model); return nil }
        guard TfLiteInterpreterAllocateTensors(interpreter) == kTfLiteOk else {
            TfLiteInterpreterDelete(interpreter)
            TfLiteModelDelete(model)
            return nil
        }
        self.model = model
        self.interpreter = interpreter
    }

    deinit {
        TfLiteInterpreterDelete(interpreter)
        TfLiteModelDelete(model)
    }

    func run(_ input: Data) -> Data? {
        let copied = input.withUnsafeBytes { TfLiteTensorCopyFromBuffer(TfLiteInterpreterGetInputTensor(interpreter, 0), $0.baseAddress, $0.count) }
        guard copied == kTfLiteOk, TfLiteInterpreterInvoke(interpreter) == kTfLiteOk, let tensor = TfLiteInterpreterGetOutputTensor(interpreter, 0) else { return nil }
        var output = Data(count: TfLiteTensorByteSize(tensor))
        let read = output.withUnsafeMutableBytes { TfLiteTensorCopyToBuffer(tensor, $0.baseAddress, $0.count) }
        return read == kTfLiteOk ? output : nil
    }
}
