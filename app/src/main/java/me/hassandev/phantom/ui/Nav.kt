package me.hassandev.phantom.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.flow.MutableStateFlow
import me.hassandev.phantom.container
import me.hassandev.phantom.sync.NewItemKind
import me.hassandev.phantom.ui.calendar.calendarGraph
import me.hassandev.phantom.ui.components.ToastHost
import me.hassandev.phantom.ui.home.HomeRoute
import me.hassandev.phantom.ui.home.homeGraph
import me.hassandev.phantom.ui.ideas.AddIdeaRoute
import me.hassandev.phantom.ui.ideas.IdeasRoute
import me.hassandev.phantom.ui.ideas.ideasGraph
import me.hassandev.phantom.ui.projects.ProjectsRoute
import me.hassandev.phantom.ui.projects.projectsGraph
import me.hassandev.phantom.ui.settings.settingsGraph
import me.hassandev.phantom.ui.setup.SetupScreen
import me.hassandev.phantom.ui.shell.StatusBanner
import me.hassandev.phantom.ui.shorts.ReviewShortsRoute
import me.hassandev.phantom.ui.shorts.ShortsRoute
import me.hassandev.phantom.ui.shorts.shortsGraph
import me.hassandev.phantom.ui.update.UpdateSheet
import me.hassandev.phantom.ui.written.WrittenRoute
import me.hassandev.phantom.ui.written.writtenGraph

/** Navigation for screens, so they never touch the controller. Routes live in each feature's package. */
class Nav(private val controller: NavHostController) {
    /** Never closes the last screen: a double tap on a back arrow would leave the app blank. */
    fun back() { if (controller.previousBackStackEntry != null) controller.popBackStack() }
    fun open(route: Any) = controller.navigate(route) { launchSingleTop = true }
    /** Switches to one of the bottom bar's destinations, keeping the state of the one it leaves. [restore] also brings back its own. */
    fun tab(route: Any, restore: Boolean = true) = controller.navigate(route) {
        popUpTo(controller.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = restore
    }
}

private data class Tab(val route: Any, val label: String, val selected: ImageVector, val unselected: ImageVector)

private val tabs = listOf(
    Tab(HomeRoute, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    Tab(IdeasRoute, "Ideas", Icons.Filled.Lightbulb, Icons.Outlined.Lightbulb),
    Tab(ShortsRoute, "Shorts", Icons.Filled.SmartDisplay, Icons.Outlined.SmartDisplay),
    Tab(ProjectsRoute, "Projects", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
    Tab(WrittenRoute, "Written", Icons.Filled.EditNote, Icons.Outlined.EditNote),
)

/** Setup until there's an account and a sheet, then the app. [sharedText] is text shared from another app, [tapped] a notification's subject. */
@Composable
fun PhantomNav(sharedText: MutableStateFlow<String?>, tapped: MutableStateFlow<NewItemKind?>) {
    val container = LocalContext.current.container
    val settings by container.settings.flow.collectAsStateWithLifecycle(null)
    Surface(Modifier.fillMaxSize()) {
        // Null for the moment it takes to load, so Setup doesn't flash.
        Crossfade(settings?.isSetUp, label = "setup") { ready ->
            when (ready) {
                true -> Shell(sharedText, tapped)
                false -> SetupScreen()
                null -> Unit
            }
        }
    }
}

@Composable
private fun Shell(sharedText: MutableStateFlow<String?>, tapped: MutableStateFlow<NewItemKind?>) {
    val container = LocalContext.current.container
    val repo = container.repository
    val controller = rememberNavController()
    val nav = remember(controller) { Nav(controller) }
    val entry by controller.currentBackStackEntryAsState()
    val destination = entry?.destination
    val onTab = tabs.any { destination?.hasRoute(it.route::class) == true }

    val shared by sharedText.collectAsStateWithLifecycle()
    LaunchedEffect(shared, destination == null) {
        val text = shared ?: return@LaunchedEffect
        // The graph isn't there on the first frame.
        if (destination == null) return@LaunchedEffect
        sharedText.value = null
        nav.open(AddIdeaRoute(text))
    }
    val subject by tapped.collectAsStateWithLifecycle()
    LaunchedEffect(subject, destination == null) {
        val kind = subject ?: return@LaunchedEffect
        if (destination == null) return@LaunchedEffect
        tapped.value = null
        // The tab itself, not whatever was last open in it.
        nav.tab(if (kind == NewItemKind.Ideas) IdeasRoute else ShortsRoute, restore = false)
        if (kind == NewItemKind.Shorts) nav.open(ReviewShortsRoute())
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { ToastHost(container.toaster, if (onTab) Modifier else Modifier.navigationBarsPadding()) },
        bottomBar = {
            AnimatedVisibility(onTab, enter = expandVertically(), exit = shrinkVertically()) {
                Column {
                    StatusBanner(repo)
                    ShortNavigationBar {
                        tabs.forEach { tab ->
                            val selected = destination?.hasRoute(tab.route::class) == true
                            ShortNavigationBarItem(
                                selected = selected,
                                onClick = { nav.tab(tab.route) },
                                icon = { Icon(if (selected) tab.selected else tab.unselected, null) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            controller,
            startDestination = HomeRoute,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { fadeIn() + scaleIn(initialScale = 0.96f) },
            exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() },
            popExitTransition = { fadeOut() },
        ) {
            homeGraph(nav, repo)
            ideasGraph(nav, repo)
            shortsGraph(nav, repo)
            projectsGraph(nav, repo)
            writtenGraph(nav, repo)
            calendarGraph(nav, repo)
            settingsGraph(nav, repo)
        }
    }
    UpdateSheet(container.updater)
}
