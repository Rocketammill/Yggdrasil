package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.di.AppContainer
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.workspace.WorkspaceScreen
import com.example.ui.workspace.WorkspaceViewModel

object YggdrasilRoutes {
    const val LIBRARY = "library"
    const val WORKSPACE = "workspace/{notebookId}"
    const val SETTINGS = "settings"
    const val COOKBOOK = "cookbook"

    fun workspace(notebookId: String): String = "workspace/$notebookId"
}

@Composable
fun YggdrasilNavHost(appContainer: AppContainer) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = YggdrasilRoutes.LIBRARY
    ) {
        composable(YggdrasilRoutes.LIBRARY) {
            val vm: LibraryViewModel = viewModel(
                factory = simpleFactory {
                    LibraryViewModel(
                        notebookRepository = appContainer.notebookRepository,
                        settingsRepository = appContainer.settingsRepository,
                        cookbookRepository = appContainer.cookbookRepository
                    )
                }
            )
            LibraryScreen(
                viewModel = vm,
                onOpenNotebook = { id -> navController.navigate(YggdrasilRoutes.workspace(id)) },
                onOpenSettings = { navController.navigate(YggdrasilRoutes.SETTINGS) },
                onOpenCookbook = { navController.navigate(YggdrasilRoutes.COOKBOOK) }
            )
        }

        composable(
            route = YggdrasilRoutes.WORKSPACE,
            arguments = listOf(navArgument("notebookId") { type = NavType.StringType })
        ) { backStackEntry ->
            val notebookId = backStackEntry.arguments?.getString("notebookId") ?: return@composable
            val vm: WorkspaceViewModel = viewModel(
                key = "workspace_$notebookId",
                factory = simpleFactory {
                    WorkspaceViewModel(
                        notebookId = notebookId,
                        notebookRepository = appContainer.notebookRepository,
                        chatRepository = appContainer.chatRepository,
                        settingsRepository = appContainer.settingsRepository,
                        pdfPageRenderer = appContainer.pdfPageRenderer
                    )
                }
            )
            WorkspaceScreen(
                viewModel = vm,
                onNavigateBack = { navController.popBackStack() },
                onOpenSettings = { navController.navigate(YggdrasilRoutes.SETTINGS) }
            )
        }

        composable(YggdrasilRoutes.SETTINGS) {
            val vm: SettingsViewModel = viewModel(
                factory = simpleFactory {
                    SettingsViewModel(
                        settingsRepository = appContainer.settingsRepository,
                        onDeviceRuntime = appContainer.onDeviceRuntime
                    )
                }
            )
            SettingsScreen(
                viewModel = vm,
                onNavigateBack = { navController.popBackStack() },
                onOpenCookbook = { navController.navigate(YggdrasilRoutes.COOKBOOK) }
            )
        }

        composable(YggdrasilRoutes.COOKBOOK) {
            val vm: com.example.ui.cookbook.CookbookViewModel = viewModel(
                factory = simpleFactory {
                    com.example.ui.cookbook.CookbookViewModel(
                        cookbookRepository = appContainer.cookbookRepository,
                        settingsRepository = appContainer.settingsRepository,
                        onDeviceRuntime = appContainer.onDeviceRuntime
                    )
                }
            )
            com.example.ui.cookbook.CookbookScreen(
                viewModel = vm,
                onNavigateBack = { navController.popBackStack() },
                onOpenSettings = { navController.navigate(YggdrasilRoutes.SETTINGS) }
            )
        }
    }
}

@Suppress("UNCHECKED_CAST")
private fun <T : ViewModel> simpleFactory(creator: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = creator() as VM
    }
