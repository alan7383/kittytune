package app.rive.runtime.kotlin.controllers

import app.rive.runtime.kotlin.core.PlayableInstance
import app.rive.runtime.kotlin.core.RiveEvent

class RiveFileController private constructor() {
    interface RiveEventListener { fun notifyEvent(event: RiveEvent) }
    interface Listener {
        fun notifyPlay(animation: PlayableInstance)
        fun notifyPause(animation: PlayableInstance)
        fun notifyStop(animation: PlayableInstance)
        fun notifyLoop(animation: PlayableInstance)
        fun notifyAdvance(elapsed: Float)
        fun notifyStateChanged(stateMachineName: String, stateName: String)
    }
}
