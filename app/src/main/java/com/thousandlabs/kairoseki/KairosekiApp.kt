package com.thousandlabs.kairoseki

import android.app.Application
import com.thousandlabs.kairoseki.data.Prefs

class KairosekiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
    }
}
