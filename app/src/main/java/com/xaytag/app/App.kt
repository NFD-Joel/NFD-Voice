package com.xaytag.app

import android.app.Application
import com.xaytag.app.data.*

class App : Application() {
    val engine by lazy { Engine(this) }
    val store by lazy { Store(this) }
    /** Die Tests spielen hier eine Datei ein. */
    var sound: () -> Source = { Microphone() }
}
