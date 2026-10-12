package com.grokplayer.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.grokplayer.ui.LocalQueue
import com.grokplayer.ui.library.LibraryScreen
import com.grokplayer.ui.library.rememberVideoImageLoader
import com.grokplayer.ui.player.PlayerScreen
import com.grokplayer.ui.settings.SettingsScreen

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val queue = LocalQueue.current
    val libraryImages = rememberVideoImageLoader()
    NavHost(navController = nav, startDestination = "library") {
        composable("library") {
            LibraryScreen(
                imageLoader = libraryImages,
                onPlay = { items, index ->
                    queue.items = items
                    queue.startIndex = index
                    queue.pendingUri = null
                    queue.pendingTitle = null
                    nav.navigate("player") { launchSingleTop = true }
                },
                onOpenSettings = { nav.navigate("settings") },
            )
        }
        composable("player") {
            PlayerScreen(onBack = { nav.popBackStack() })
        }
        composable("settings") {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
    LaunchedEffect(queue.pendingUri) {
        if (queue.pendingUri != null) {
            nav.navigate("player") { launchSingleTop = true }
        }
    }
}
