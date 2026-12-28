package com.animex.cloud.ui

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.animex.cloud.R
import com.animex.cloud.di.AppContainer
import com.animex.cloud.ui.detail.DetailRoute
import com.animex.cloud.ui.extensions.ExtensionsRoute
import com.animex.cloud.ui.home.HomeRoute
import com.animex.cloud.ui.library.LibraryRoute
import com.animex.cloud.player.PlayerRoute
import com.animex.cloud.ui.settings.SettingsRoute

private object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val EXTENSIONS = "extensions"
    const val SETTINGS = "settings"
    const val DETAIL = "detail/{sourceName}/{mediaUrl}"
    const val PLAYER = "player/{sourceName}/{mediaUrl}/{episodeUrl}"

    fun detail(sourceName: String, mediaUrl: String): String =
        "detail/${Uri.encode(sourceName)}/${Uri.encode(mediaUrl)}"

    fun player(sourceName: String, mediaUrl: String, episodeUrl: String): String =
        "player/${Uri.encode(sourceName)}/${Uri.encode(mediaUrl)}/${Uri.encode(episodeUrl)}"
}

private data class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
)

private val topLevelDestinations = listOf(
    TopLevelDestination(Routes.HOME, R.string.tab_home, Icons.Filled.Home),
    TopLevelDestination(Routes.LIBRARY, R.string.tab_library, Icons.AutoMirrored.Filled.List),
    TopLevelDestination(Routes.EXTENSIONS, R.string.tab_extensions, Icons.Filled.Build),
    TopLevelDestination(Routes.SETTINGS, R.string.tab_settings, Icons.Filled.Settings),
)

@Composable
fun AppNavigation(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBottomBar = topLevelDestinations.any { destination ->
        currentDestination?.hierarchy?.any { it.route == destination.route } == true
    }
    // The player owns the whole window (immersive), so it must not receive Scaffold insets.
    val isPlayerRoute = currentDestination?.route == Routes.PLAYER

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                AnimeXBottomBar(
                    currentRoute = currentDestination?.route,
                    onSelect = { destination -> navController.navigateToTab(destination.route) },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = if (isPlayerRoute) Modifier.fillMaxSize() else Modifier.padding(innerPadding),
        ) {
            composable(Routes.HOME) {
                HomeRoute(
                    container = container,
                    onOpenDetail = { sourceName, url ->
                        navController.navigate(Routes.detail(sourceName, url))
                    },
                )
            }
            composable(Routes.LIBRARY) {
                LibraryRoute(
                    container = container,
                    onOpenDetail = { sourceName, url ->
                        navController.navigate(Routes.detail(sourceName, url))
                    },
                )
            }
            composable(Routes.EXTENSIONS) {
                ExtensionsRoute(container = container)
            }
            composable(Routes.SETTINGS) {
                SettingsRoute(
                    container = container,
                    onManageRepositories = { navController.navigateToTab(Routes.EXTENSIONS) },
                )
            }
            composable(
                route = Routes.DETAIL,
                arguments = listOf(
                    navArgument("sourceName") { type = NavType.StringType },
                    navArgument("mediaUrl") { type = NavType.StringType },
                ),
            ) { entry ->
                val sourceName = entry.arguments?.getString("sourceName").orEmpty()
                val mediaUrl = entry.arguments?.getString("mediaUrl").orEmpty()
                DetailRoute(
                    container = container,
                    sourceName = sourceName,
                    mediaUrl = mediaUrl,
                    onBack = { navController.popBackStack() },
                    onPlayEpisode = { episode ->
                        navController.navigate(Routes.player(sourceName, mediaUrl, episode.url))
                    },
                )
            }
            composable(
                route = Routes.PLAYER,
                arguments = listOf(
                    navArgument("sourceName") { type = NavType.StringType },
                    navArgument("mediaUrl") { type = NavType.StringType },
                    navArgument("episodeUrl") { type = NavType.StringType },
                ),
            ) { entry ->
                val sourceName = entry.arguments?.getString("sourceName").orEmpty()
                val mediaUrl = entry.arguments?.getString("mediaUrl").orEmpty()
                val episodeUrl = entry.arguments?.getString("episodeUrl").orEmpty()
                PlayerRoute(
                    container = container,
                    sourceName = sourceName,
                    mediaUrl = mediaUrl,
                    episodeUrl = episodeUrl,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun AnimeXBottomBar(
    currentRoute: String?,
    onSelect: (TopLevelDestination) -> Unit,
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
    ) {
        topLevelDestinations.forEach { destination ->
            val selected = currentRoute == destination.route
            NavigationBarItem(
                selected = selected,
                onClick = { onSelect(destination) },
                icon = {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = stringResource(destination.labelRes),
                    )
                },
                label = { Text(stringResource(destination.labelRes)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
