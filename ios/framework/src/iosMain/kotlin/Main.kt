import apple.Native
import apple.NativeTools
import app.rive.runtime.kotlin.RiveBridge
import app.rive.runtime.kotlin.RiveHost
import com.alananasss.kittytune.AppLinks
import com.alananasss.kittytune.kittyTuneViewController
import platform.Foundation.NSURL
import platform.UIKit.UIViewController

/** [rive] plays the animated recap and [tools] are the C libraries: only the Swift side can build them. */
fun MainViewController(rive: RiveHost, tools: NativeTools): UIViewController {
    Native.tools = tools
    RiveBridge.host = rive
    return kittyTuneViewController()
}

fun openLink(url: NSURL) = AppLinks.open(url)
