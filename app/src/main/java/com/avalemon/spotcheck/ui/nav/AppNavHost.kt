package com.avalemon.spotcheck.ui.nav

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateDp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.scene.NavigationBackHandler
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.scene.rememberNavigationEventState
import androidx.navigation3.scene.rememberSceneState
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigationevent.NavigationEventTransitionState
import kotlinx.coroutines.delay
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import com.avalemon.spotcheck.SpotCheckApp
import com.avalemon.spotcheck.ui.details.DetailsScreen
import com.avalemon.spotcheck.ui.details.DetailsViewModel
import com.avalemon.spotcheck.ui.explore.ExploreScreen
import com.avalemon.spotcheck.ui.review.ReviewScreen
import com.avalemon.spotcheck.ui.review.ReviewViewModel
import com.avalemon.spotcheck.ui.settings.SettingsScreen
import com.avalemon.spotcheck.ui.signin.SignInScreen
import kotlinx.serialization.Serializable

// Screens as serializable back stack keys, so the stack survives rotation and process death.
@Serializable data object SignIn : NavKey
@Serializable data object Explore : NavKey
@Serializable data class Details(val buildingId: String, val facilityId: String) : NavKey
@Serializable data class Review(val buildingId: String?, val facilityId: String?, val locked: Boolean) : NavKey
@Serializable data object Settings : NavKey

// M3 shared-axis (X) transition for button navigation; pop transitions mirror push transitions exactly.
private const val DURATION = 350
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
private const val SLIDE_FRACTION = 0.1f

private fun enter(fromEnd: Boolean): EnterTransition =
    slideInHorizontally(tween(DURATION, easing = EmphasizedDecelerate)) {
        val d = (it * SLIDE_FRACTION).toInt(); if (fromEnd) d else -d
    } + fadeIn(tween(DURATION / 2, delayMillis = DURATION / 4, easing = EmphasizedDecelerate))

private fun exit(toStart: Boolean): ExitTransition =
    slideOutHorizontally(tween(DURATION, easing = EmphasizedAccelerate)) {
        val d = (it * SLIDE_FRACTION).toInt(); if (toStart) -d else d
    } + fadeOut(tween(DURATION / 4, easing = EmphasizedAccelerate))

// Forward navigation: the new screen enters from the end, the old one leaves toward the start.
private fun pushTransition() = ContentTransform(enter(fromEnd = true), exit(toStart = true))
// Back via button or up arrow: the exact mirror image.
private fun popTransition() = ContentTransform(enter(fromEnd = false), exit(toStart = false))

// Predictive back gesture, modeled on the system's back-to-previous-screen animation. NavDisplay
// maps gesture progress straight onto this timeline and, on release, plays the rest in
// (1 - progress) x PREDICTIVE_DURATION ms, so the timeline is short and has two phases: up to PREVIEW
// the screens follow the finger, after it the top screen fades out right away.
private const val PREDICTIVE_DURATION = 200
private const val PREVIEW = 60
private val PreviewCorner = 28.dp

private fun predictivePopTransition(swipeEdge: Int): ContentTransform {
    val fromRight = swipeEdge == NavigationEvent.EDGE_RIGHT
    return ContentTransform(
        // Previous screen: waits at 90% behind the top screen, peeking out on the swipe side's
        // opposite edge, then grows to full size after release.
        scaleIn(
            keyframes {
                durationMillis = PREDICTIVE_DURATION
                0.9f at PREVIEW using EmphasizedDecelerate
            },
            initialScale = 0.9f,
            transformOrigin = TransformOrigin(if (fromRight) 0.9f else 0.1f, 0.5f),
        ),
        // Top screen: shrinks to 90% toward the swipe side while dragging, fades out after release.
        scaleOut(
            keyframes {
                durationMillis = PREDICTIVE_DURATION
                1f at 0 using LinearOutSlowInEasing
                0.9f at PREVIEW
            },
            targetScale = 0.9f,
            transformOrigin = TransformOrigin(if (fromRight) 0.1f else 0.9f, 0.5f),
        ) + fadeOut(
            keyframes {
                durationMillis = PREDICTIVE_DURATION
                1f at PREVIEW using LinearOutSlowInEasing
            },
        ),
    )
}

/**
 * Rounds a screen's corners while it is scaled down by [predictivePopTransition], on the same
 * keyframes as the scale. [active] limits it to predictive back, so button navigation is unchanged.
 */
private fun roundedBackPreview(active: () -> Boolean) = NavEntryDecorator<NavKey> { entry ->
    val transition = LocalNavAnimatedContentScope.current.transition
    val corner by transition.animateDp(
        transitionSpec = { keyframes { durationMillis = PREDICTIVE_DURATION; PreviewCorner at PREVIEW } },
        label = "corner",
    ) { if (it == EnterExitState.Visible) 0.dp else PreviewCorner }
    Box(if (active()) Modifier.clip(RoundedCornerShape(corner)) else Modifier) { entry.Content() }
}

@Composable
fun AppNavHost() {
    val container = (LocalContext.current.applicationContext as SpotCheckApp).container
    val auth = container.authRepository
    val backStack = rememberNavBackStack(if (auth.currentUser != null) Explore else SignIn)

    // One-shot snackbar message handed back to the screen that opened the review form.
    var resultMessage by rememberSaveable { mutableStateOf<String?>(null) }

    // Retry-safe profile initialization on every launch while signed in.
    LaunchedEffect(Unit) { if (auth.currentUser != null) runCatching { auth.ensureProfile() } }

    fun resetTo(key: NavKey) { backStack.clear(); backStack.add(key) }

    // Rebuilt from NavDisplay's convenience overload so the back gesture state can be read here.
    // Only called when more than one entry is on the stack; the last entry exits the app.
    val onBack: () -> Unit = { backStack.removeLastOrNull() }
    var predictiveBack by remember { mutableStateOf(false) }
    val entries = rememberDecoratedNavEntries(
        backStack,
        listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
            remember { roundedBackPreview { predictiveBack } },
        ),
        entryProvider = entryProvider {
            entry<SignIn> {
                SignInScreen(onSignedIn = { resetTo(Explore) })
            }
            entry<Explore> {
                ExploreScreen(
                    onOpenFacility = { backStack.add(Details(it.buildingId, it.id)) },
                    onWriteReview = { b -> backStack.add(Review(b, null, locked = false)) },
                    onOpenSettings = { backStack.add(Settings) },
                    message = resultMessage,
                    onMessageShown = { resultMessage = null },
                )
            }
            entry<Details> { key ->
                DetailsScreen(
                    onBack = { backStack.removeLastOrNull() },
                    onWriteReview = { b, f -> backStack.add(Review(b, f, locked = true)) },
                    message = resultMessage,
                    onMessageShown = { resultMessage = null },
                    vm = viewModel(factory = DetailsViewModel.factory(key)),
                )
            }
            entry<Review> { key ->
                ReviewScreen(
                    onClose = { backStack.removeLastOrNull() },
                    onSaved = { msg ->
                        // Return to whichever screen opened the form (Explore or Details) with a confirmation.
                        resultMessage = msg
                        backStack.removeLastOrNull()
                    },
                    vm = viewModel(factory = ReviewViewModel.factory(key)),
                )
            }
            entry<Settings> {
                SettingsScreen(onBack = { backStack.removeLastOrNull() }, onSignedOut = { resetTo(SignIn) })
            }
        },
    )
    val sceneState = rememberSceneState(entries, listOf(SinglePaneSceneStrategy()), onBack = onBack)
    val gestureState = rememberNavigationEventState(sceneState)
    NavigationBackHandler(sceneState, gestureState, onBackCompleted = onBack)

    // True from the start of a back gesture until its finish or cancel animation (at most
    // PREDICTIVE_DURATION after release) is over.
    val dragging = gestureState.transitionState is NavigationEventTransitionState.InProgress
    LaunchedEffect(dragging) {
        if (dragging) predictiveBack = true else { delay(PREDICTIVE_DURATION + 100L); predictiveBack = false }
    }

    // Opaque backdrop so fades never reveal the window background. During a back gesture it is a
    // dark scrim around the two shrunken screens, like the system animation.
    val backdrop = MaterialTheme.colorScheme.run {
        if (predictiveBack || dragging) scrim.copy(alpha = 0.6f).compositeOver(background) else background
    }
    Surface(Modifier.fillMaxSize(), color = backdrop) {
        NavDisplay(
            sceneState,
            gestureState,
            transitionSpec = { pushTransition() },
            popTransitionSpec = { popTransition() },
            predictivePopTransitionSpec = { edge -> predictivePopTransition(edge) },
        )
    }
}
