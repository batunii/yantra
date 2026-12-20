package ie.shoonya.yantra.ui

import ie.shoonya.yantra.ui.components.pageReveal
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import ie.shoonya.yantra.App
import ie.shoonya.yantra.AppContainer
import ie.shoonya.yantra.ui.components.LocalNavAnimatedScope
import ie.shoonya.yantra.ui.components.LocalNow
import ie.shoonya.yantra.ui.components.LocalSharedTransitionScope
import ie.shoonya.yantra.ui.components.ScreenMotion
import ie.shoonya.yantra.ui.home.HomeScreen
import ie.shoonya.yantra.ui.ink.InkScreen
import ie.shoonya.yantra.ui.node.NodePageScreen
import ie.shoonya.yantra.ui.focus.FocusScreen
import ie.shoonya.yantra.ui.focus.StatsScreen
import ie.shoonya.yantra.ui.smart.SmartListScreen
import ie.shoonya.yantra.ui.settings.SettingsScreen
import ie.shoonya.yantra.ui.archive.ArchiveScreen
import ie.shoonya.yantra.ui.search.SearchScreen
import ie.shoonya.yantra.ui.sync.AddWorkspaceScreen
import ie.shoonya.yantra.ui.sync.SignInScreen

/**
 * A destination, with its own enter/exit scope offered to everything inside it — which is what
 * [ie.shoonya.yantra.ui.components.sharedTitle] matches a row's name against its page's title in.
 */
private fun NavGraphBuilder.screen(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit,
) = composable(route, arguments = arguments) { entry ->
    CompositionLocalProvider(LocalNavAnimatedScope provides this) {
        // A page opens out of its row (pageReveal); where that row was is read once, as it opens.
        val pageId = entry.arguments?.getString("nodeId")?.takeIf { route.startsWith("node/") || route.startsWith("smart/") }
        val origin = androidx.compose.runtime.remember(entry.id) { pageId?.let { ie.shoonya.yantra.ui.components.RowOrigin.opening(it) } }
        androidx.compose.foundation.layout.Box(
            if (origin != null) androidx.compose.ui.Modifier.pageReveal(transition, origin, entry.id) else androidx.compose.ui.Modifier,
        ) {
            content(entry)
            TouchCover(transition)
        }
    }
}

/**
 * The cover that keeps a screen deaf while it moves — its own composable so that reading the
 * transition's state recomposes only this, never the screen beside it. Read in [screen] itself, every
 * phase change of a slide rebuilt both whole screens: 20+ ms frames in the middle of the slide.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.TouchCover(transition: androidx.compose.animation.core.Transition<androidx.compose.animation.EnterExitState>) {
    // Deaf while it moves. For the length of a transition both screens are on screen and
    // both took touches, so a second tap on a row — a double tap, or a tap a beat late —
    // landed on whatever the arriving page had under the finger: the sketch inside a task
    // opened instead of the task. A screen listens once it has arrived and stops the moment
    // it starts to leave. A cover on top, rather than consuming in the content, so nothing
    // inside — a field, a pager, a drag — ever sees half a gesture.
    //
    // Only a screen opening for the first time, though. A screen you come BACK to is the
    // one you meant to use — the page you left is already on its way out — so it listens
    // from the first frame. Deaf there too, it ate the first tap after every Back, and the
    // tap you then repeated landed on whatever the next page had under your finger.
    // Remembered across the trip away (saveable state lives with the back-stack entry).
    var arrived by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf(false)
    }
    val visible = androidx.compose.animation.EnterExitState.Visible
    val settled = transition.currentState == visible && transition.targetState == visible
    androidx.compose.runtime.LaunchedEffect(settled) { if (settled) arrived = true }
    val leaving = transition.targetState != visible
    val moving = leaving || (!arrived && !settled)
    if (moving) {
        androidx.compose.foundation.layout.Spacer(
            androidx.compose.ui.Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                },
        )
    }
}

/** Pulls the app-wide container out of ViewModel CreationExtras. */
fun CreationExtras.container(): AppContainer = (this[APPLICATION_KEY] as App).container

@Composable
fun appContainer(): AppContainer =
    (LocalContext.current.applicationContext as App).container

/** A launch deep-link: a node to open (widget/notification tap), or the focus screen. */
data class OpenTarget(
    val nodeId: String?,
    val isSmart: Boolean,
    val focus: Boolean = false,
    /** GitHub sent them back here after installing the App — see [Routes.GITHUB]. */
    val github: Boolean = false,
    /**
     * A day the calendar should open on, as an ISO date — the calendar widget's targets.
     *
     * A date rather than a node, because what the widget points at is a day: its heading, its
     * column headings and its empty days all mean "show me this one".
     */
    val calendarDate: String? = null,
    /** The focus timer on one task — a notification's "Start focus". */
    val focusNodeId: String? = null,
    /** Home itself — the morning summary's tap. */
    val home: Boolean = false,
)

object Routes {
    const val SPLASH = "splash"
    const val HOME = "home"

    /**
     * A node id, safe to drop into a route.
     *
     * Not decoration. A route string is parsed as a URI, so a `#` in an id is read as the start of
     * a fragment and everything after it is thrown away — and blocks the page format does not name
     * get a *derived* id built from the page they sit on (see PageMapper.blockId). Un-encoded,
     * `node/<page>#3` therefore resolved to `node/<page>`: tapping a subtask animated you onto the
     * page you were already on. Encoding here is the single place that cannot be forgotten.
     */
    private fun arg(id: String) = android.net.Uri.encode(id)

    fun node(id: String) = "node/${arg(id)}"
    fun smart(id: String) = "smart/${arg(id)}"
    fun ink(id: String) = "ink/${arg(id)}"
    fun focus(nodeId: String) = "focus/${arg(nodeId)}"
    const val FOCUS_CURRENT = "focus"
    const val STATS = "stats"
    const val SETTINGS = "settings"
    const val GITHUB = "github"
    const val ADD_WORKSPACE = "workspace/add"

    /** Settings → Pair a laptop: scan the web app's QR code (ui/pair). */
    const val PAIR_LAPTOP = "pair-laptop"
    const val ARCHIVE = "archive"
    const val CALENDAR = "calendar"

    /** Find a task, a list or a note by what it says — across every open workspace. */
    const val SEARCH = "search"

    /** The design system catalogue. Registered in debug and fast builds only. */
    const val DESIGN_SYSTEM = "design-system"

    /**
     * The calendar, opened on a day. The bare [CALENDAR] route stays, so nothing that already
     * navigates to it has to learn about a date it does not have an opinion about.
     */
    fun calendar(date: String) = "calendar?date=${arg(date)}"
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AppNav(
    openTarget: OpenTarget? = null,
    onOpenConsumed: () -> Unit = {},
    navController: NavHostController = rememberNavController(),
) {
    /**
     * Fixed at the first composition, and deliberately not derived from [openTarget] afterwards.
     *
     * It used to read `if (openTarget != null) HOME else SPLASH` inline. Changing a NavHost's start
     * destination rebuilds its graph and throws the back stack away — so the moment [onOpenConsumed]
     * set the target back to null, one frame after arriving somewhere, the whole navigation was
     * undone and the previous screen came back from saved state. The destination *was* reached; it
     * just did not survive being told the intent had been handled.
     */
    val startDestination = remember { if (openTarget != null) Routes.HOME else Routes.SPLASH }

    // The task being worked on, offered once to the whole graph. Every screen that draws it — the
    // washed row's trailing slot, the now bar — reads this one, so none of them can be looking at
    // a different task from the one the app is actually on.
    val now = appContainer().running.now

    // A widget tap skips the splash and jumps straight to the tapped list/task.
    LaunchedEffect(openTarget) {
        val target = openTarget ?: return@LaunchedEffect
        val route = when {
            target.github -> Routes.GITHUB
            target.focus -> Routes.FOCUS_CURRENT
            target.focusNodeId != null -> Routes.focus(target.focusNodeId)
            target.home -> Routes.HOME
            target.calendarDate != null -> Routes.calendar(target.calendarDate)
            target.nodeId == null -> return@LaunchedEffect
            target.isSmart -> Routes.smart(target.nodeId)
            else -> Routes.node(target.nodeId)
        }
        navController.navigate(route) {
            popUpTo(Routes.HOME) { inclusive = false }
            launchSingleTop = true
        }
        onOpenConsumed()
    }
    // How screens give way to each other lives in ScreenMotion: a shared x-axis into content, a
    // rise onto tools, and in both the outgoing screen is gone before the incoming one shows, so
    // two pages of text are never legible on top of each other. Every pop is seekable, so the
    // predictive back gesture scrubs the same choreography.
    //
    // SharedTransitionLayout around the host is what lets a row's name travel to its page's title
    // (Modifier.sharedTitle); the scopes are handed down as locals, so a screen used outside this
    // host (a preview, a test) simply has no shared element.
    // Names travel only into and out of a page (TitleTravel): the move under way is a page move
    // when the screen being left or the one arriving is one.
    androidx.compose.runtime.DisposableEffect(navController) {
        var from: String? = null
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { controller, destination, _ ->
            controller.currentBackStackEntry?.id?.let(ie.shoonya.yantra.ui.components.RowOrigin::arrived)
            val to = destination.route
            ie.shoonya.yantra.ui.components.TitleTravel.pageMove =
                ie.shoonya.yantra.ui.components.TitleTravel.isPage(from) || ie.shoonya.yantra.ui.components.TitleTravel.isPage(to)
            from = to
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    // Your clock running on another device, offered wherever the start came from.
    ie.shoonya.yantra.ui.components.RunningElsewhereHost()
    CompositionLocalProvider(LocalNow provides now) {
    SharedTransitionLayout {
    CompositionLocalProvider(LocalSharedTransitionScope provides this) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = ScreenMotion.enter,
        exitTransition = ScreenMotion.exit,
        popEnterTransition = ScreenMotion.popEnter,
        popExitTransition = ScreenMotion.popExit,
    ) {
        screen(Routes.SPLASH) {
            SplashScreen(navController)
        }
        screen(Routes.HOME) {
            HomeScreen(navController)
        }
        screen("node/{nodeId}") { backStack ->
            NodePageScreen(navController, backStack.arguments!!.getString("nodeId")!!)
        }
        screen("smart/{nodeId}") { backStack ->
            SmartListScreen(navController, backStack.arguments!!.getString("nodeId")!!)
        }
        screen("ink/{nodeId}") { backStack ->
            InkScreen(navController, backStack.arguments!!.getString("nodeId")!!)
        }
        screen("focus/{nodeId}") { backStack ->
            FocusScreen(navController, backStack.arguments!!.getString("nodeId"))
        }
        screen(Routes.FOCUS_CURRENT) {
            FocusScreen(navController, null)
        }
        screen(Routes.STATS) {
            StatsScreen(navController)
        }
        // One registration, not two. A query argument is optional by construction, so navigating
        // to the bare "calendar" matches this route with `date` null — registering the bare route
        // as well meant two composables for one screen and two places to change it.
        screen(
            "${Routes.CALENDAR}?date={date}",
            arguments = listOf(
                androidx.navigation.navArgument("date") {
                    type = androidx.navigation.NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            ),
        ) { backStack ->
            ie.shoonya.yantra.ui.calendar.CalendarScreen(
                navController,
                startOn = backStack.arguments?.getString("date"),
            )
        }
        screen(Routes.SETTINGS) {
            SettingsScreen(navController)
        }
        screen(Routes.GITHUB) {
            SignInScreen(navController)
        }
        screen(Routes.ADD_WORKSPACE) {
            AddWorkspaceScreen(navController)
        }
        screen(Routes.PAIR_LAPTOP) {
            ie.shoonya.yantra.ui.pair.PairScreen(navController)
        }
        screen(Routes.ARCHIVE) {
            ArchiveScreen(navController)
        }
        screen(Routes.SEARCH) {
            SearchScreen(navController)
        }
        if (ie.shoonya.yantra.ui.debug.isCatalogueBuild()) {
            screen(Routes.DESIGN_SYSTEM) {
                ie.shoonya.yantra.ui.debug.DesignCatalogueScreen(navController)
            }
        }
    }
    }
    }
    }
}
