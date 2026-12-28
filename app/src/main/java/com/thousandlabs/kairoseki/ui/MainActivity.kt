package com.thousandlabs.kairoseki.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.thousandlabs.kairoseki.data.Prefs
import com.thousandlabs.kairoseki.update.Updater

class MainActivity : ComponentActivity() {

    /** Augmente à chaque retour dans l'appli : les vérifications (batterie, DNS privé…) se refont. */
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        setContent {
            KairosekiTheme {
                Surface(Modifier.fillMaxSize(), color = Bg) {
                    MainRoot(this, resumeTick)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
        Updater.onAppResumed(this)
        Updater.autoCheck()
    }
}
