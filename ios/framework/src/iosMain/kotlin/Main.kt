import app.rive.runtime.kotlin.RiveBridge
import app.rive.runtime.kotlin.RiveHost
import com.alananasss.kittytune.AppLinks
import com.alananasss.kittytune.kittyTuneViewController
import platform.Foundation.NSURL
import platform.UIKit.UIViewController

/** [rive] plays the animated recap: its library only speaks to Swift. */
fun MainViewController(rive: RiveHost): UIViewController {
    RiveBridge.host = rive
    return kittyTuneViewController()
}

fun openLink(url: NSURL) = AppLinks.open(url)
