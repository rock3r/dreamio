package dev.rock3r.dreamine

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import dev.rock3r.dreamine.data.HomeAssistantBackend
import dev.rock3r.dreamine.data.SharedPreferencesConnectionStore

class MainActivity : ComponentActivity() {
    private val viewModel: DreamineViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DreamineViewModel(HomeAssistantBackend(), SharedPreferencesConnectionStore(applicationContext)) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { DreamineApp(viewModel) }
    }
}
