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
import dev.martinvergara.pizarra.ui.gallery.GalleryScreen
import dev.martinvergara.pizarra.ui.settings.SettingsScreen
import kotlinx.serialization.Serializable

@Serializable
data object GalleryRoute : NavKey

@Serializable
data class EditorRoute(val path: String? = null) : NavKey

@Serializable
data object SettingsRoute : NavKey

private const val DURATION = 380

@Composable
fun InkvaultApp(openUri: String?, onUriConsumed: () -> Unit, onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit) {
    val backStack = rememberNavBackStack(GalleryRoute)
    // A drawing opened from another app (file manager, Obsidian's "open in")
    androidx.compose.runtime.LaunchedEffect(openUri) {
        if (openUri != null) { backStack.add(EditorRoute(openUri)); onUriConsumed() }
    }
    val goBack: () -> Unit = remember(backStack) { { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) } }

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
                GalleryScreen(
                    onOpen = { backStack.add(EditorRoute(it.uri)) },
                    onNewDrawing = { backStack.add(EditorRoute()) },
                    onOpenSettings = { backStack.add(SettingsRoute) },
                    onUpdateSettings = onUpdateSettings,
                )
            }
            entry<EditorRoute> { route ->
                EditorScreen(path = route.path, onBack = goBack, onUpdateSettings = onUpdateSettings)
            }
            entry<SettingsRoute> {
                SettingsScreen(onBack = goBack, onUpdate = onUpdateSettings)
            }
        },
    )
    }
    }
}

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
