package de.volab.app.ui.nav

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.volab.app.ui.home.HomeScreen
import de.volab.app.ui.library.LanguageScreen
import de.volab.app.ui.library.LearnerScreen

@Composable
fun VoLabNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = HomeRoute) {
        composable<HomeRoute> {
            HomeScreen(
                onLearner = { nav.navigate(LearnerRoute(it)) },
                onParent = { nav.navigate(ParentHomeRoute) },
            )
        }
        composable<LearnerRoute> {
            LearnerScreen(onBack = { nav.popBackStack() }, onLanguage = { nav.navigate(LanguageRoute(it)) })
        }
        composable<LanguageRoute> {
            LanguageScreen(
                onBack = { nav.popBackStack() },
                onLearn = { lang, batch -> nav.navigate(LearnSetupRoute(lang, batch)) },
                onImport = { lang, batch, source -> nav.navigate(ImportRoute(lang, batch, source.name)) },
            )
        }
    }
}
