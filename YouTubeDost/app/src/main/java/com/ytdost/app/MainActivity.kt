package com.ytdost.app

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.ytdost.app.data.Prefs
import com.ytdost.app.ui.MainScreen
import com.ytdost.app.ui.Neon
import com.ytdost.app.ui.SettingsScreen
import com.ytdost.app.ui.YtDostTheme
import com.ytdost.app.work.Notifier
import com.ytdost.app.work.NudgeScheduler

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        handleIntent(intent)

        val p = Prefs.get(this)
        NudgeScheduler.update(this, p.nudgeEnabled && p.ytKey.isNotBlank() && p.handle.isNotBlank())

        setContent {
            YtDostTheme {
                Surface(color = Neon.Bg, contentColor = Neon.Text) {
                    App(vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        val t = i?.getStringExtra(Notifier.EXTRA_NUDGE)
        if (!t.isNullOrBlank()) {
            vm.setPendingNudge(t)
            i?.removeExtra(Notifier.EXTRA_NUDGE)
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.stop()
    }
}

@Composable
private fun App(vm: MainViewModel) {
    var screen by rememberSaveable { mutableStateOf(0) }
    BackHandler(enabled = screen == 1) { screen = 0 }
    if (screen == 0) {
        MainScreen(vm = vm, onOpenSettings = { screen = 1 })
    } else {
        SettingsScreen(
            vm = vm,
            onBack = { screen = 0 },
            onSaved = {
                screen = 0
                vm.requestAutoStart()
            }
        )
    }
}
