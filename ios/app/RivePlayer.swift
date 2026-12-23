import KittyTuneKit
import RiveRuntime
import UIKit

/// The animated yearly recap, played by Rive's own library on behalf of the Kotlin side.
final class RivePlayer: NSObject, RiveHost {
    func load(bytes: Data, asset: @escaping (String) -> KotlinBoolean) -> RiveScene? {
        let pictures = RivePictures()
        guard let file = try? RiveFile(data: bytes, loadCdn: true, customAssetLoader: { found, _, factory in
            guard let image = found as? RiveImageAsset, asset(image.name()).boolValue else { return false }
            pictures.add(image, factory)
            return true
        }) else { return nil }
        return RivePlayback(file: file, pictures: pictures)
    }
}

/// Pictures may arrive before or after the file asks for them.
private final class RivePictures {
    private var assets: [String: (RiveImageAsset, RiveFactory)] = [:]

    func add(_ asset: RiveImageAsset, _ factory: RiveFactory) { assets[asset.name()] = (asset, factory) }

    func set(_ name: String, _ bytes: Data) {
        guard let (asset, factory) = assets[name] else { return }
        asset.renderImage(factory.decodeImage(bytes))
    }
}

private final class RivePlayback: NSObject, RiveScene, RiveStateMachineDelegate {
    private let pictures: RivePictures
    private let model: RiveModel
    private let player: RiveView
    /// Rive only lets its own controller start and stop a view.
    private var controller: RiveViewModel?
    private var data: RiveDataBindingViewModel.Instance?
    private var event: ((String) -> Void)?
    private var state: ((String) -> Void)?

    init(file: RiveFile, pictures: RivePictures) {
        self.pictures = pictures
        model = RiveModel(riveFile: file)
        player = RiveView()
        super.init()
        player.isUserInteractionEnabled = false
        model.enableAutoBind { [weak self] in self?.data = $0 }
    }

    func view() -> UIView { player }

    func show(artboard: String) {
        data = nil
        do {
            try model.setArtboard(artboard)
            if (try? model.setStateMachine()) == nil { try model.setAnimation() }
            let controller = RiveViewModel(model, autoPlay: false)
            controller.setView(player)
            player.stateMachineDelegate = self  // the controller had put itself there
            self.controller = controller
        } catch { NSLog("Rive: %@ is not shown: %@", artboard, "\(error)") }
    }

    func play() { controller?.play() }
    func pause() { controller?.pause() }
    func setImage(name: String, bytes: Data) { pictures.set(name, bytes) }

    func setText(name: String, value: String) -> Bool {
        guard model.artboard != nil, let run = model.artboard.textRun(name) else { return false }
        run.setText(value)
        return true
    }

    func setString(path: String, value: String) -> Bool {
        guard let property = data?.stringProperty(fromPath: path) else { return false }
        property.value = value
        return true
    }

    func setBoolean(path: String, value: Bool) -> Bool {
        guard let property = data?.booleanProperty(fromPath: path) else { return false }
        property.value = value
        return true
    }

    func setInput(name: String, value: Bool) -> Bool {
        guard let machine = model.stateMachine, machine.inputNames().contains(name) else { return false }
        machine.getBool(name).setValue(value)
        return true
    }

    func hasTrigger(path: String) -> Bool { data?.triggerProperty(fromPath: path) != nil }

    func onTrigger(path: String, fired: @escaping () -> Void) {
        _ = data?.triggerProperty(fromPath: path)?.addListener { fired() }
    }

    func listen(event: @escaping (String) -> Void, state: @escaping (String) -> Void) {
        self.event = event
        self.state = state
    }

    func touch(action: Int32, x: Double, y: Double) {
        guard let machine = model.stateMachine, let artboard = model.artboard else { return }
        let place = player.artboardLocation(fromTouchLocation: CGPoint(x: x, y: y), inArtboard: artboard.bounds(), fit: .contain, alignment: .center)
        switch action {
        case 0: machine.touchBegan(atLocation: place)
        case 1: machine.touchEnded(atLocation: place)
        default: machine.touchCancelled(atLocation: place)
        }
        play()
    }

    func onRiveEventReceived(onRiveEvent riveEvent: RiveEvent) { event?(riveEvent.name()) }
    func stateMachine(_ stateMachine: RiveStateMachineInstance, didChangeState stateName: String) { state?(stateName) }
}
