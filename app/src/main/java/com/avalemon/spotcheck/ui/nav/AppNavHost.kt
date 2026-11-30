package com.avalemon.spotcheck.ui.nav

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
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

// M3 shared-axis (X) transition. Every spec is a finite tween so predictive back can scrub it and
// finish from wherever the gesture is released; pop transitions mirror push transitions exactly.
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
// Back (button, up arrow, or a committed/scrubbed predictive gesture): the exact mirror image.
private fun popTransition() = ContentTransform(enter(fromEnd = false), exit(toStart = false))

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

    // Opaque themed backdrop so fades never reveal the (light) window background.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        NavDisplay(
            backStack = backStack,
            // Only called when more than one entry is on the stack; the last entry exits the app.
            onBack = { backStack.removeLastOrNull() },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            transitionSpec = { pushTransition() },
            popTransitionSpec = { popTransition() },
            predictivePopTransitionSpec = { popTransition() },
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
    }
}
