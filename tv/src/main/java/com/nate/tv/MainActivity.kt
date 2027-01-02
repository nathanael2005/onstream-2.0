package com.nate.tv

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.nate.core.common.NetworkMonitor
import com.nate.core.data.local.PlayerPreferences
import com.nate.core.data.local.PlayerSettings
import com.nate.tv.presentation.auth.AuthScreen
import com.nate.tv.presentation.auth.AuthViewModel
import com.nate.tv.presentation.categories.CategoriesScreen
import com.nate.tv.presentation.categories.CategoriesViewModel
import com.nate.tv.presentation.details.MediaDetailScreen
import com.nate.tv.presentation.details.MediaDetailViewModel
import com.nate.tv.presentation.home.HomeScreen
import com.nate.tv.presentation.home.HomeViewModel
import com.nate.tv.presentation.movies.MoviesScreen
import com.nate.tv.presentation.movies.MoviesViewModel
import com.nate.tv.presentation.player.PlayerScreen
import com.nate.tv.presentation.player.PlayerViewModel
import com.nate.tv.presentation.search.SearchScreen
import com.nate.tv.presentation.search.SearchViewModel
import com.nate.tv.presentation.settings.AppSettingsScreen
import com.nate.tv.presentation.splash.SplashScreen
import com.nate.tv.presentation.tvshows.TvShowsScreen
import com.nate.tv.presentation.tvshows.TvShowsViewModel
import com.nate.tv.presentation.watchlist.WatchlistScreen
import com.nate.tv.presentation.watchlist.WatchlistViewModel
import com.nate.tv.ui.navigation.TvNavigationShell
import com.nate.tv.ui.theme.OnStreamTvTheme
import com.nate.tv.updater.AppUpdateInfo
import com.nate.tv.updater.AppUpdater
import com.nate.tv.updater.UpdateDialog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import javax.inject.Inject

sealed class ScreenNav {
    data object Splash : ScreenNav()
    data class Main(val tabRoute: String = "home") : ScreenNav()
    data class Details(val tmdbId: String, val mediaType: String) : ScreenNav()
    data class Player(
        val tmdbId: String,
        val mediaType: String,
        val season: Int?,
        val episode: Int?,
        val forceStartFromBeginning: Boolean = false
    ) : ScreenNav()
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var networkMonitor: NetworkMonitor

    private val homeViewModel: HomeViewModel by viewModels()
    private val moviesViewModel: MoviesViewModel by viewModels()
    private val tvShowsViewModel: TvShowsViewModel by viewModels()
    private val searchViewModel: SearchViewModel by viewModels()
    private val watchlistViewModel: WatchlistViewModel by viewModels()
    private val detailViewModel: MediaDetailViewModel by viewModels()
    private val playerViewModel: PlayerViewModel by viewModels()
    private val authViewModel: AuthViewModel by viewModels()
    private val categoriesViewModel: CategoriesViewModel by viewModels()

    @OptIn(ExperimentalTvMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val prefs = remember { PlayerPreferences(applicationContext) }
            val appSettings by prefs.settingsFlow.collectAsState(initial = PlayerSettings())
            val isOnline by networkMonitor.isOnlineFlow.collectAsState(initial = true)

            OnStreamTvTheme(themeColorName = appSettings.appThemeColor) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var isSplashDone by remember { mutableStateOf(false) }
                    val authSessionOrNull by authViewModel.session.collectAsState()
                    val authSession = authSessionOrNull ?: com.nate.core.data.auth.AuthSession()
                    var forceShowAuth by remember { mutableStateOf(false) }

                    LaunchedEffect(Unit) {
                        authViewModel.syncSessionOnLaunch()
                    }

                    if (!isSplashDone || authSessionOrNull == null) {
                        SplashScreen(
                            onSplashFinished = { isSplashDone = true }
                        )
                    } else if (!authSession.hasChosenMode || forceShowAuth) {
                        AuthScreen(
                            viewModel = authViewModel,
                            onAuthenticated = { forceShowAuth = false }
                        )
                    } else {
                        val initialScreen = remember {
                            val tId = intent?.getStringExtra("tmdbId")
                            if (!tId.isNullOrBlank()) {
                                val mType = intent?.getStringExtra("mediaType") ?: "tv"
                                val s = if (intent?.hasExtra("season") == true) intent?.getIntExtra("season", 1) else null
                                val ep = if (intent?.hasExtra("episode") == true) intent?.getIntExtra("episode", 1) else null
                                ScreenNav.Player(tId, mType, s, ep)
                            } else {
                                ScreenNav.Main("home")
                            }
                        }
                        val backStack = remember { mutableStateListOf<ScreenNav>(initialScreen) }
                        val currentScreen = backStack.lastOrNull() ?: ScreenNav.Main("home")

                        // Separate FocusRequester per tab so Crossfade NEVER collides targets!
                        val drawerFocusRequester = remember { FocusRequester() }
                        val tabRequesters = remember {
                            listOf("home", "movies", "tv_shows", "search", "categories", "watchlist", "settings")
                                .associateWith { FocusRequester() }
                        }
                        val stateHolder = rememberSaveableStateHolder()
                        var isRailOpen by remember { mutableStateOf(false) }

                        var lastBackPressTime by remember { mutableStateOf(0L) }
                        val context = androidx.compose.ui.platform.LocalContext.current
                        var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }

                        LaunchedEffect(Unit) {
                            availableUpdate = AppUpdater.checkForUpdate(BuildConfig.VERSION_CODE)
                        }

                        availableUpdate?.let { update ->
                            UpdateDialog(
                                updateInfo = update,
                                onDismiss = { availableUpdate = null }
                            )
                        }

                        fun navigateBack() {
                            if (backStack.size > 1) {
                                backStack.removeAt(backStack.lastIndex)
                            }
                        }

                        BackHandler(enabled = true) {
                            if (isRailOpen && currentScreen is ScreenNav.Main) {
                                isRailOpen = false
                            } else if (backStack.size > 1) {
                                navigateBack()
                            } else {
                                val now = System.currentTimeMillis()
                                if (now - lastBackPressTime < 2000) {
                                    (context as? ComponentActivity)?.finish()
                                } else {
                                    lastBackPressTime = now
                                    android.widget.Toast.makeText(
                                        context,
                                        "Press BACK again to exit NATI",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }

                        when (val screen = currentScreen) {
                            is ScreenNav.Splash -> {
                                backStack[0] = ScreenNav.Main("home")
                            }
                            is ScreenNav.Player -> {
                                PlayerScreen(
                                    viewModel = playerViewModel,
                                    tmdbId = screen.tmdbId,
                                    mediaType = screen.mediaType,
                                    season = screen.season,
                                    episode = screen.episode,
                                    forceStartFromBeginning = screen.forceStartFromBeginning,
                                    onNavigateToEpisode = { nextSeason, nextEp ->
                                        val nextScreen = ScreenNav.Player(
                                            tmdbId = screen.tmdbId,
                                            mediaType = screen.mediaType,
                                            season = nextSeason,
                                            episode = nextEp,
                                            forceStartFromBeginning = true
                                        )
                                        if (backStack.isNotEmpty()) {
                                            backStack[backStack.lastIndex] = nextScreen
                                        } else {
                                            backStack.add(nextScreen)
                                        }
                                    },
                                    onBack = { navigateBack() }
                                )
                            }
                            is ScreenNav.Details -> {
                                MediaDetailScreen(
                                    viewModel = detailViewModel,
                                    tmdbId = screen.tmdbId,
                                    mediaType = screen.mediaType,
                                    onPlayClick = { id, type, s, ep ->
                                        backStack.add(ScreenNav.Player(id, type, s, ep))
                                    },
                                    onSimilarClick = { similarItem ->
                                        backStack.add(ScreenNav.Details(similarItem.tmdbId, similarItem.mediaType))
                                    },
                                    onBack = { navigateBack() }
                                )
                            }
                            is ScreenNav.Main -> {
                                val activeTab = screen.tabRoute
                                val activeContentRequester = tabRequesters[activeTab] ?: tabRequesters.getValue("home")

                                // Ensure visible focus lands directly on a real control on launch, tab switch, or returning from a movie
                                LaunchedEffect(activeTab, backStack.size) {
                                    if (!isRailOpen) {
                                        delay(120L)
                                        runCatching { activeContentRequester.requestFocus() }
                                    }
                                }

                                TvNavigationShell(
                                    currentRoute = activeTab,
                                    isRailOpen = isRailOpen,
                                    isOffline = !isOnline,
                                    onOpenRail = { isRailOpen = true },
                                    onCloseRail = { isRailOpen = false },
                                    onNavigate = { newTab ->
                                        isRailOpen = false
                                        if (backStack.isNotEmpty()) {
                                            backStack[backStack.lastIndex] = ScreenNav.Main(newTab)
                                        } else {
                                            backStack.add(ScreenNav.Main(newTab))
                                        }
                                    },
                                    drawerFocusRequester = drawerFocusRequester,
                                    contentFocusRequester = activeContentRequester
                                ) {
                                    Crossfade(
                                        targetState = activeTab,
                                        animationSpec = tween(durationMillis = 150),
                                        label = "TabCrossfade"
                                    ) { tab ->
                                        val tabRequester = tabRequesters[tab] ?: tabRequesters.getValue("home")
                                        stateHolder.SaveableStateProvider(key = tab) {
                                            when (tab) {
                                                "home" -> HomeScreen(
                                                    viewModel = homeViewModel,
                                                    onMediaClick = { mediaItem ->
                                                        backStack.add(ScreenNav.Details(mediaItem.tmdbId, mediaItem.mediaType))
                                                    },
                                                    onPlayClick = { mediaItem ->
                                                        val s = if (mediaItem.mediaType == "tv") 1 else null
                                                        val ep = if (mediaItem.mediaType == "tv") 1 else null
                                                        backStack.add(ScreenNav.Player(mediaItem.tmdbId, mediaItem.mediaType, s, ep))
                                                    },
                                                    onResumeClick = { id, type, s, ep, startFromBeginning ->
                                                        backStack.add(
                                                            ScreenNav.Player(
                                                                tmdbId = id,
                                                                mediaType = type,
                                                                season = s,
                                                                episode = ep,
                                                                forceStartFromBeginning = startFromBeginning
                                                            )
                                                        )
                                                    },
                                                    contentFocusRequester = tabRequester,
                                                    drawerFocusRequester = drawerFocusRequester,
                                                    onOpenRail = { isRailOpen = true }
                                                )
                                                "movies" -> MoviesScreen(
                                                    viewModel = moviesViewModel,
                                                    onMediaClick = { mediaItem ->
                                                        backStack.add(ScreenNav.Details(mediaItem.tmdbId, "movie"))
                                                    },
                                                    onPlayClick = { mediaItem ->
                                                        backStack.add(ScreenNav.Player(mediaItem.tmdbId, "movie", null, null))
                                                    },
                                                    drawerFocusRequester = drawerFocusRequester,
                                                    contentFocusRequester = tabRequester,
                                                    onOpenRail = { isRailOpen = true }
                                                )
                                                "tv_shows" -> TvShowsScreen(
                                                    viewModel = tvShowsViewModel,
                                                    onMediaClick = { mediaItem ->
                                                        backStack.add(ScreenNav.Details(mediaItem.tmdbId, "tv"))
                                                    },
                                                    onPlayClick = { mediaItem ->
                                                        backStack.add(ScreenNav.Player(mediaItem.tmdbId, "tv", 1, 1))
                                                    },
                                                    drawerFocusRequester = drawerFocusRequester,
                                                    contentFocusRequester = tabRequester,
                                                    onOpenRail = { isRailOpen = true }
                                                )
                                                "search" -> SearchScreen(
                                                    viewModel = searchViewModel,
                                                    onMediaClick = { mediaItem ->
                                                        backStack.add(ScreenNav.Details(mediaItem.tmdbId, mediaItem.mediaType))
                                                    },
                                                    drawerFocusRequester = drawerFocusRequester,
                                                    contentFocusRequester = tabRequester,
                                                    onOpenRail = { isRailOpen = true }
                                                )
                                                "categories" -> CategoriesScreen(
                                                    viewModel = categoriesViewModel,
                                                    onMediaClick = { mediaItem ->
                                                        backStack.add(ScreenNav.Details(mediaItem.tmdbId, mediaItem.mediaType))
                                                    },
                                                    drawerFocusRequester = drawerFocusRequester,
                                                    contentFocusRequester = tabRequester,
                                                    onOpenRail = { isRailOpen = true }
                                                )
                                                "watchlist" -> WatchlistScreen(
                                                    viewModel = watchlistViewModel,
                                                    onMediaClick = { mediaItem ->
                                                        backStack.add(ScreenNav.Details(mediaItem.tmdbId, mediaItem.mediaType))
                                                    },
                                                    onPlayClick = { mediaItem ->
                                                        val s = if (mediaItem.mediaType == "tv") 1 else null
                                                        val ep = if (mediaItem.mediaType == "tv") 1 else null
                                                        backStack.add(ScreenNav.Player(mediaItem.tmdbId, mediaItem.mediaType, s, ep))
                                                    },
                                                    drawerFocusRequester = drawerFocusRequester,
                                                    contentFocusRequester = tabRequester,
                                                    onOpenRail = { isRailOpen = true }
                                                )
                                                "settings" -> AppSettingsScreen(
                                                    drawerFocusRequester = drawerFocusRequester,
                                                    contentFocusRequester = tabRequester,
                                                    accountEmail = if (authSession.isSignedIn) authSession.email else null,
                                                    isGuest = authSession.isGuest,
                                                    onSignOut = {
                                                        authViewModel.signOut { forceShowAuth = true }
                                                    },
                                                    onOpenSignIn = { forceShowAuth = true },
                                                    onOpenRail = { isRailOpen = true }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}
