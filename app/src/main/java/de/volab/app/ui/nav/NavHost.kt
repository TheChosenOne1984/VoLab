package de.volab.app.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.data.secure.PinManager
import de.volab.app.data.settings.AnswerType
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.ui.duel.DuelScreen
import de.volab.app.ui.games.BlitzScreen
import de.volab.app.ui.games.MatchScreen
import de.volab.app.ui.home.HomeScreen
import de.volab.app.ui.importflow.ImportScreen
import de.volab.app.ui.learn.LearnSessionScreen
import de.volab.app.ui.learn.LearnSetupScreen
import de.volab.app.ui.library.LanguageScreen
import de.volab.app.ui.library.LearnerScreen
import de.volab.app.ui.onboarding.OnboardingScreen
import de.volab.app.ui.parent.KeyGiveScreen
import de.volab.app.ui.parent.KeyReceiveScreen
import de.volab.app.ui.parent.ParentAboutScreen
import de.volab.app.ui.parent.ParentAiScreen
import de.volab.app.ui.parent.ParentDataScreen
import de.volab.app.ui.parent.ParentGate
import de.volab.app.ui.parent.ParentHomeScreen
import de.volab.app.ui.parent.ParentLanguageScreen
import de.volab.app.ui.parent.ParentLearnersScreen
import de.volab.app.ui.parent.ParentLearningScreen
import de.volab.app.ui.parent.ParentManualScreen
import de.volab.app.ui.parent.ParentPrivacyScreen
import de.volab.app.ui.parent.ParentSection
import de.volab.app.ui.parent.ParentSecurityScreen
import de.volab.app.ui.parent.SyncScreen
import de.volab.app.ui.progress.GardenScreen
import de.volab.app.ui.progress.StickerAlbumScreen
import de.volab.app.ui.share.ShareReceiveScreen
import de.volab.app.ui.share.ShareSendScreen
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class RootViewModel @Inject constructor(val pinManager: PinManager, settings: SettingsRepository) : ViewModel() {
    /** Null until settings are read. Installs from before Addendum 01 always had a PIN once set up. */
    val start: StateFlow<Any?> = flow<Any?> {
        emit(if (settings.current().onboardingDone || pinManager.hasPin.value) HomeRoute else OnboardingRoute)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

@Composable
fun VoLabNavHost() {
    val root: RootViewModel = hiltViewModel()
    val startOrNull by root.start.collectAsStateWithLifecycle()
    // Start destination is decided once; onboarding navigates to Home itself. Blank for the few ms of reading settings.
    val start: Any = startOrNull ?: return
    val nav = rememberNavController()

    fun toHomeClearingStack() = nav.navigate(HomeRoute) { popUpTo(0) { inclusive = true } }

    fun closeParent() {
        root.pinManager.lock()
        nav.popBackStack(HomeRoute, inclusive = false)
    }

    NavHost(navController = nav, startDestination = start) {
        composable<OnboardingRoute> { OnboardingScreen(onFinished = ::toHomeClearingStack) }
        composable<HomeRoute> {
            HomeScreen(
                onLearner = { nav.navigate(LearnerRoute(it)) },
                onParent = { nav.navigate(ParentHomeRoute) },
            )
        }
        composable<LearnerRoute> {
            LearnerScreen(
                onBack = { nav.popBackStack() },
                onLanguage = { nav.navigate(LanguageRoute(it)) },
                onStickers = { nav.navigate(StickersRoute(it)) },
                onDuel = { nav.navigate(DuelRoute(it)) },
                onReceive = { nav.navigate(ShareReceiveRoute(it)) },
            )
        }
        composable<LanguageRoute> {
            LanguageScreen(
                onBack = { nav.popBackStack() },
                onGarden = { nav.navigate(GardenRoute(it)) },
                onLearn = { lang, batch -> nav.navigate(LearnSetupRoute(lang, batch)) },
                onImport = { lang, batch, source, online -> nav.navigate(ImportRoute(lang, batch, source.name, online)) },
                onShare = { nav.navigate(ShareSendRoute(it)) },
            )
        }
        composable<LearnSetupRoute> {
            LearnSetupScreen(onBack = { nav.popBackStack() }, onStart = { nav.navigate(it) })
        }
        composable<LearnSessionRoute> { entry ->
            val close: () -> Unit = { nav.popBackStack() }
            val replaceWith: (LearnSessionRoute) -> Unit = { route ->
                nav.navigate(route) { popUpTo<LearnSessionRoute> { inclusive = true } }
            }
            // Games have their own screens; everything else is a learning session.
            when (entry.toRoute<LearnSessionRoute>().answerType) {
                AnswerType.MATCH.name -> MatchScreen(onClose = close, onRepeat = replaceWith)
                AnswerType.BLITZ.name -> BlitzScreen(onClose = close, onAgain = replaceWith)
                else -> LearnSessionScreen(
                    onClose = close,
                    onRepeat = replaceWith,
                    onGetLanguagePack = { nav.navigate(ParentPrivacyRoute(packTag = it, fromLearning = true)) },
                )
            }
        }
        composable<GardenRoute> {
            GardenScreen(onBack = { nav.popBackStack() }, onWater = { nav.navigate(LearnSetupRoute(it)) })
        }
        composable<StickersRoute> { StickerAlbumScreen(onBack = { nav.popBackStack() }) }
        composable<ShareSendRoute> { ShareSendScreen(onClose = { nav.popBackStack() }) }
        composable<ShareReceiveRoute> {
            ShareReceiveScreen(
                onClose = { nav.popBackStack() },
                onOpenLanguage = { id ->
                    nav.popBackStack()
                    nav.navigate(LanguageRoute(id))
                },
            )
        }
        composable<DuelRoute> { DuelScreen(onClose = { nav.popBackStack() }) }
        composable<ImportRoute> { ImportScreen(onClose = { nav.popBackStack() }) }

        // --- Parent area: every destination is behind the PIN gate --------------------------
        parentDestination<ParentHomeRoute>(nav, ::closeParent) {
            ParentHomeScreen(onClose = ::closeParent, onSection = { nav.navigate(it.route()) })
        }
        parentDestination<ParentLearnersRoute>(nav, ::closeParent) {
            ParentLearnersScreen(onBack = { nav.popBackStack() }, onSync = { nav.navigate(ParentSyncRoute(it)) })
        }
        parentDestination<ParentSyncRoute>(nav, ::closeParent) {
            SyncScreen(onBack = { nav.popBackStack() })
        }
        parentDestination<ParentProviderRoute>(nav, ::closeParent) {
            ParentAiScreen(
                onBack = { nav.popBackStack() },
                onGiveKey = { nav.navigate(ParentKeyGiveRoute) },
                onReceiveKey = { nav.navigate(ParentKeyReceiveRoute) },
            )
        }
        parentDestination<ParentKeyGiveRoute>(nav, ::closeParent) {
            KeyGiveScreen(onBack = { nav.popBackStack() })
        }
        parentDestination<ParentKeyReceiveRoute>(nav, ::closeParent) {
            KeyReceiveScreen(onBack = { nav.popBackStack() })
        }
        parentDestination<ParentPrivacyRoute>(nav, ::closeParent) { entry ->
            val route = entry.toRoute<ParentPrivacyRoute>()
            ParentPrivacyScreen(
                onBack = {
                    // Back into the child's session: the parent area must not stay open behind it.
                    if (route.fromLearning) root.pinManager.lock()
                    nav.popBackStack()
                },
                packTag = route.packTag.ifEmpty { null },
                backLocks = route.fromLearning,
            )
        }
        parentDestination<ParentLearningRoute>(nav, ::closeParent) {
            ParentLearningScreen(onBack = { nav.popBackStack() })
        }
        parentDestination<ParentLanguageRoute>(nav, ::closeParent) {
            ParentLanguageScreen(onBack = { nav.popBackStack() })
        }
        parentDestination<ParentDataRoute>(nav, ::closeParent) {
            ParentDataScreen(onBack = { nav.popBackStack() }, onWiped = { toOnboarding(nav) })
        }
        parentDestination<ParentSecurityRoute>(nav, ::closeParent) {
            ParentSecurityScreen(onBack = { nav.popBackStack() }, onLocked = ::closeParent)
        }
        parentDestination<ParentAboutRoute>(nav, ::closeParent) {
            ParentAboutScreen(onBack = { nav.popBackStack() })
        }
        parentDestination<ParentManualRoute>(nav, ::closeParent) {
            ParentManualScreen(onBack = { nav.popBackStack() })
        }
    }
}

private fun toOnboarding(nav: NavHostController) = nav.navigate(OnboardingRoute) { popUpTo(0) { inclusive = true } }

private inline fun <reified T : Any> androidx.navigation.NavGraphBuilder.parentDestination(
    nav: NavHostController,
    noinline onClose: () -> Unit,
    noinline content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable<T> { entry ->
        ParentGate(
            onBack = { if (!nav.popBackStack()) onClose() },
            onResetDone = { toOnboarding(nav) },
            content = { content(entry) },
        )
    }
}

private fun ParentSection.route(): Any = when (this) {
    ParentSection.LEARNERS -> ParentLearnersRoute
    ParentSection.AI -> ParentProviderRoute
    ParentSection.PRIVACY -> ParentPrivacyRoute()
    ParentSection.LEARNING -> ParentLearningRoute
    ParentSection.LANGUAGE -> ParentLanguageRoute
    ParentSection.DATA -> ParentDataRoute
    ParentSection.SECURITY -> ParentSecurityRoute
    ParentSection.ABOUT -> ParentAboutRoute
    ParentSection.MANUAL -> ParentManualRoute
}
