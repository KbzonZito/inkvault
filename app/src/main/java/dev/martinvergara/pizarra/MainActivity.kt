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
import dev.martinvergara.pizarra.launch.LaunchRequest
import dev.martinvergara.pizarra.launch.RecentWidget
import dev.martinvergara.pizarra.launch.SplashPaper
import androidx.compose.runtime.LaunchedEffect
import dev.martinvergara.pizarra.launch.Launches
import dev.martinvergara.pizarra.launch.PendingShare

// AppCompatActivity: lets the in-app language picker work on every Android version
open class MainActivity : AppCompatActivity() {
    private var request by androidx.compose.runtime.mutableStateOf<LaunchRequest?>(null)

    /** Only a new drawing, never the gallery (see QuickNoteActivity). */
    protected open val quickNote = false

    private fun handle(intent: android.content.Intent?) {
        request = when (intent?.action) {
            android.content.Intent.ACTION_VIEW, android.content.Intent.ACTION_EDIT -> intent.data?.toString()?.let { LaunchRequest.Open(it) }
            android.content.Intent.ACTION_SEND, android.content.Intent.ACTION_SEND_MULTIPLE ->
                PendingShare.read(this, intent)?.let { PendingShare.put(it); LaunchRequest.Shared }
            Launches.ACTION_NEW_DRAWING, "android.intent.action.CREATE_NOTE" -> LaunchRequest.New
            else -> null
        } ?: request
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
        if (quickNote) {
            // Over the lock screen; the drawing is saved to the vault as usual
            setShowWhenLocked(true)
            if (request == null) request = LaunchRequest.New
        }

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

            LaunchedEffect(settings.themeMode, settings.dayPaper, settings.nightPaper) { SplashPaper.apply(this@MainActivity, settings) }
            LaunchedEffect(settings.themeMode, settings.dayPaper, settings.nightPaper, settings.ink) { RecentWidget.refresh(this@MainActivity) }

            CompositionLocalProvider(LocalAppSettings provides settings) {
                InkvaultTheme(settings) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        InkvaultApp(
                            request = request,
                            onRequestConsumed = { request = null },
                            quickNote = quickNote,
                            onFinish = { finish() },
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
