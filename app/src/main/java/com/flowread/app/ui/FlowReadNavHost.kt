package com.flowread.app.ui

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.flowread.app.ui.editor.EditorScreen
import com.flowread.app.ui.editor.EditorViewModel
import com.flowread.app.ui.home.HomeScreen
import com.flowread.app.ui.reader.ReaderScreen
import com.flowread.app.ui.reader.ReaderViewModel
import com.flowread.app.ui.settings.SettingsScreen

@Composable
fun FlowReadNavHost() {
    val navController = rememberNavController()
    val application = LocalContext.current.applicationContext as Application

    NavHost(
        navController = navController,
        startDestination = "home",
    ) {
        composable("home") {
            HomeScreen(
                onOpenReader = { articleId ->
                    navController.navigate("reader/$articleId")
                },
                onEditArticle = { articleId ->
                    navController.navigate("editor/$articleId")
                },
                onCreateArticle = {
                    navController.navigate("editor/-1")
                },
                onOpenSettings = {
                    navController.navigate("settings")
                },
            )
        }

        composable(
            route = "editor/{articleId}",
            arguments = listOf(
                navArgument("articleId") {
                    type = NavType.LongType
                    defaultValue = -1L
                },
            ),
        ) { entry ->
            val rawId = entry.arguments?.getLong("articleId") ?: -1L
            val articleId = rawId.takeIf { it > 0 }
            val editorViewModel: EditorViewModel = viewModel(
                factory = EditorViewModel.Factory(application, articleId),
            )
            EditorScreen(
                viewModel = editorViewModel,
                onBack = { navController.popBackStack() },
                onSaved = { savedId ->
                    navController.navigate("reader/$savedId") {
                        popUpTo("home")
                    }
                },
            )
        }

        composable(
            route = "reader/{articleId}",
            arguments = listOf(
                navArgument("articleId") { type = NavType.LongType },
            ),
        ) { entry ->
            val articleId = entry.arguments?.getLong("articleId") ?: return@composable
            val readerViewModel: ReaderViewModel = viewModel(
                factory = ReaderViewModel.Factory(application, articleId),
            )
            ReaderScreen(
                viewModel = readerViewModel,
                onBack = { navController.popBackStack() },
            )
        }

        composable("settings") {
            SettingsScreen(
                onBack = { navController.popBackStack() },
            )
        }
    }
}
