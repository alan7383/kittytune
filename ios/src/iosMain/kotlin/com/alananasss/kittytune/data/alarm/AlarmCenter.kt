package com.alananasss.kittytune.data.alarm

import kotlinx.coroutines.flow.MutableStateFlow

/** iOS starts no sideloaded app at a set time: there are no alarms here, and adapt() takes them out of the menus. */
object AlarmCenter { val draftSource = MutableStateFlow<Any?>(null) }
