package dev.martinvergara.pizarra

import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.LocalAppSettings
import dev.martinvergara.pizarra.settings.SettingsRepository
import dev.martinvergara.pizarra.ui.InkvaultApp
import dev.martinvergara.pizarra.ui.theme.InkvaultTheme
import dev.martinvergara.pizarra.ui.theme.isDark
import kotlinx.coroutines.launch

// AppCompatActivity: lets the in-app language picker work on every Android version
class MainActivity : AppCompatActivity() {
    private var openUri by androidx.compose.runtime.mutableStateOf<String?>(null)

    private fun handle(intent: android.content.Intent?) {
        if (intent?.action == android.content.Intent.ACTION_VIEW || intent?.action == android.content.Intent.ACTION_EDIT) {
            openUri = intent.data?.toString()
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val repository = SettingsRepository(applicationContext)
        if (savedInstanceState == null) handle(intent)

        setContent {
            val loaded: AppSettings? by repository.settings.collectAsStateWithLifecycle(initialValue = null)
            // Keep the splash until settings load, so the theme never flashes
            splash.setKeepOnScreenCondition { loaded == null }
            val settings = loaded ?: return@setContent
            val dark = settings.isDark()

            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }

            CompositionLocalProvider(LocalAppSettings provides settings) {
                InkvaultTheme(settings) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        InkvaultApp(
                            openUri = openUri,
                            onUriConsumed = { openUri = null },
                            onUpdateSettings = { transform ->
                                lifecycleScope.launch { repository.update(transform) }
                            },
                        )
                    }
                }
            }
        }
    }
}
