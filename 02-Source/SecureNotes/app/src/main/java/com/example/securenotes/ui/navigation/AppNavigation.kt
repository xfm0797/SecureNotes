package com.example.securenotes.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.securenotes.domain.session.SessionManager
import com.example.securenotes.ui.lock.LockScreen
import com.example.securenotes.ui.noteedit.NoteEditScreen
import com.example.securenotes.ui.notelist.NoteListScreen
import com.example.securenotes.ui.settings.SettingsScreen

private object Route {
    const val LOCK = "lock"
    const val LIST = "list"
    const val EDIT = "edit"
    const val SETTINGS = "settings"
}

@Composable
fun AppNavigation(session: SessionManager) {
    val navController = rememberNavController()
    val unlocked by session.isUnlocked.collectAsStateWithLifecycle()

    // 锁屏状态由 SessionManager 单一驱动：锁定即清空回退栈并回到锁屏页。
    LaunchedEffect(unlocked) {
        if (!unlocked) {
            navController.navigate(Route.LOCK) {
                popUpTo(navController.graph.startDestinationId) { inclusive = true }
                launchSingleTop = true
            }
        } else if (navController.currentDestination?.route == Route.LOCK) {
            navController.navigate(Route.LIST) {
                popUpTo(Route.LOCK) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = if (unlocked) Route.LIST else Route.LOCK
    ) {
        composable(Route.LOCK) {
            LockScreen()
        }

        composable(Route.LIST) {
            NoteListScreen(
                onOpenNote = { id -> navController.navigate("${Route.EDIT}/$id") },
                onSettings = { navController.navigate(Route.SETTINGS) }
            )
        }

        composable(
            route = "${Route.EDIT}/{noteId}",
            arguments = listOf(navArgument("noteId") { type = NavType.LongType })
        ) {
            // noteId 由 SavedStateHandle 直接读取，无需经 Composable 参数中转。
            NoteEditScreen(onBack = { navController.popBackStack() })
        }

        composable(Route.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
