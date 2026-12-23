package dev.martinvergara.pizarra.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.ui.editor.EditorScreen
import dev.martinvergara.pizarra.ui.home.HomeScreen
import dev.martinvergara.pizarra.ui.settings.SettingsScreen
import kotlinx.serialization.Serializable
import dev.martinvergara.pizarra.launch.LaunchRequest

@Serializable
data object GalleryRoute : NavKey

@Serializable
data class EditorRoute(val path: String? = null, val shared: Boolean = false) : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data object HelpRoute : NavKey

@Serializable
data object LicensesRoute : NavKey

private const val DURATION = 380

@Composable
fun InkvaultApp(
    request: LaunchRequest?,
    onRequestConsumed: () -> Unit,
    quickNote: Boolean,
    onFinish: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
) {
    // A quick note shows only the editor: no gallery behind it, not even over the lock screen
    val backStack = if (quickNote) rememberNavBackStack(EditorRoute()) else rememberNavBackStack(GalleryRoute)
    // A drawing opened from another app, a shortcut, the tile, the widget or a share
    androidx.compose.runtime.LaunchedEffect(request) {
        val route = when (request) {
            is LaunchRequest.Open -> EditorRoute(request.uri)
            LaunchRequest.New -> EditorRoute()
            LaunchRequest.Shared -> EditorRoute(shared = true)
            null -> null
        }
        if (route != null) {
            if (quickNote) { if (route.path != null || route.shared) backStack.add(route) }
            else {
                // Back from it returns to the gallery
                while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                backStack.add(route)
            }
            onRequestConsumed()
        }
    }
    val goBack: () -> Unit = remember(backStack) { { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) else onFinish() } }

    SharedTransitionLayout {
    CompositionLocalProvider(LocalSharedTransitionScope provides this) {
    NavDisplay(
        backStack = backStack,
        onBack = goBack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        // Forward: the new screen grows in from slightly smaller; back: it shrinks away
        transitionSpec = { forward() },
        popTransitionSpec = { backward() },
        predictivePopTransitionSpec = { backward() },
        entryProvider = entryProvider {
            entry<GalleryRoute> {
                HomeScreen(
                    onOpen = { backStack.add(EditorRoute(it.uri)) },
                    onNewDrawing = { backStack.add(EditorRoute()) },
                    onOpenSettings = { backStack.add(SettingsRoute) },
                    onOpenHelp = { backStack.add(HelpRoute) },
                    onUpdateSettings = onUpdateSettings,
                )
            }
            // The sheet and the bar carry this change; the rest only fades around them
            entry<EditorRoute>(
                metadata = NavDisplay.transitionSpec { around() } + NavDisplay.popTransitionSpec { around() } + NavDisplay.predictivePopTransitionSpec { around() },
            ) { route ->
                EditorScreen(path = route.path, shared = route.shared, onBack = goBack, onUpdateSettings = onUpdateSettings)
            }
            entry<SettingsRoute> {
                SettingsScreen(onBack = goBack, onUpdate = onUpdateSettings, onOpenHelp = { backStack.add(HelpRoute) }, onOpenLicenses = { backStack.add(LicensesRoute) })
            }
            entry<HelpRoute> { dev.martinvergara.pizarra.ui.about.HelpScreen(onBack = goBack) }
            entry<LicensesRoute> { dev.martinvergara.pizarra.ui.about.LicensesScreen(onBack = goBack) }
        },
    )
    }
    }
}

private fun around(): ContentTransform = fadeIn(tween(220)) togetherWith fadeOut(tween(180))

private fun forward(): ContentTransform =
    (fadeIn(tween(DURATION, easing = FastOutSlowInEasing)) +
        scaleIn(tween(DURATION, easing = FastOutSlowInEasing), initialScale = 0.92f) +
        slideInHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { it / 8 }) togetherWith
        (fadeOut(tween(DURATION / 2)) + scaleOut(tween(DURATION), targetScale = 1.04f))

private fun backward(): ContentTransform =
    (fadeIn(tween(DURATION)) + scaleIn(tween(DURATION), initialScale = 1.04f)) togetherWith
        (fadeOut(tween(DURATION / 2)) +
            scaleOut(tween(DURATION, easing = FastOutSlowInEasing), targetScale = 0.92f) +
            slideOutHorizontally(tween(DURATION, easing = FastOutSlowInEasing)) { it / 8 })
