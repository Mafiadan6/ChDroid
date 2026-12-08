package com.chdroid.app.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.chdroid.app.util.PreferencesManager
import com.chdroid.app.util.RootChecker
import com.chdroid.app.util.RootStatus
import com.chdroid.app.util.Constants
import com.chdroid.app.util.AnimationUtils
import com.chdroid.app.ui.screen.InstallationScreen
import com.chdroid.app.ui.screen.MainTabScreen
import com.chdroid.app.ui.screen.TabItem
import com.chdroid.app.ui.screen.RootCheckScreen
import com.chdroid.app.ui.screen.SettingsScreen
import com.chdroid.app.ui.screen.RequirementsScreen
import com.chdroid.app.ui.screen.GettingStartedScreen
import com.chdroid.app.ui.screen.AutoBootPriorityScreen
import com.chdroid.app.ui.screen.TerminalAppearanceScreen
import com.chdroid.app.ui.screen.WelcomeScreen
import com.chdroid.app.ui.screen.ContainerNameScreen
import com.chdroid.app.ui.screen.RecommendedConfigScreen
import com.chdroid.app.ui.screen.SparseImageConfigScreen
import com.chdroid.app.ui.screen.ContainerConfigScreen
import com.chdroid.app.ui.screen.InstallationSummaryScreen
import com.chdroid.app.ui.screen.InstallationProgressScreen
import com.chdroid.app.ui.screen.EditContainerScreen
import com.chdroid.app.ui.screen.ChDroidRootfsEditScreen
import com.chdroid.app.ui.screen.ContainerDetailsScreen
import com.chdroid.app.ui.screen.SystemdScreen
import com.chdroid.app.ui.screen.UnitDetailScreen
import com.chdroid.app.ui.screen.OverrideEditorScreen
import com.chdroid.app.ui.screen.ProcdScreen
import com.chdroid.app.ui.screen.OpenRCScreen
import com.chdroid.app.ui.screen.RunitScreen
import com.chdroid.app.ui.screen.ContainerTerminalScreen
import com.chdroid.app.ui.viewmodel.ContainerInstallationViewModel
import com.chdroid.app.ui.viewmodel.ContainerViewModel
import com.chdroid.app.util.ContainerManager
import com.chdroid.app.util.FilePickerUtils
import com.chdroid.app.ui.util.FullScreenLoading
import com.chdroid.app.ui.util.LoadingSize
import com.chdroid.app.R
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chdroid.app.ui.viewmodel.AppStateViewModel
import android.net.Uri
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.chdroid.app.ui.screen.JournaldScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sealed class representing all navigation destinations.
 * Simplified to remove skipRefresh parameter - state is now managed by ViewModel.
 */
sealed class Screen(val route: String) {
    data object Welcome : Screen("welcome")
    data object RootCheck : Screen("rootcheck")
    data object Installation : Screen("installation")
    data object Home : Screen("home?fromInstallation={fromInstallation}") {
        fun createRoute(fromInstallation: Boolean = false) = "home?fromInstallation=$fromInstallation"
    }
    data object Settings : Screen("settings")
    data object GettingStarted : Screen("getting_started")
    data object Requirements : Screen("requirements")
    data object AutoBootPriority : Screen("auto_boot_priority")
    data object TerminalAppearance : Screen("terminal_appearance")

    // Container installation wizard screens
    data object ContainerName : Screen("container_name/{tarballUri}") {
        fun createRoute(tarballUri: String) = "container_name/${Uri.encode(tarballUri)}"
    }
    data object SparseImageConfig : Screen("sparse_image_config")
    data object RecommendedConfig : Screen("recommended_config")
    data object ContainerConfig : Screen("container_config")
    data object InstallationSummary : Screen("installation_summary")
    data object InstallationProgress : Screen("installation_progress")

    // Container editing screen
    data object EditContainer : Screen("edit_container/{containerName}") {
        fun createRoute(containerName: String) = "edit_container/${Uri.encode(containerName)}"
    }

    /** Full setup-wizard editor for the CLI rootfs. */
    data object EditRootfs : Screen("edit_rootfs")

    // Container management screens
    data object ContainerDetails : Screen("container_details/{containerName}") {
        fun createRoute(containerName: String) = "container_details/${Uri.encode(containerName)}"
    }
    data object Systemd : Screen("systemd/{containerName}") {
        fun createRoute(containerName: String) = "systemd/${Uri.encode(containerName)}"
    }
    data object JournaldDump : Screen("journald-dump/{containerName}/{unitName}") {
        fun createRoute(containerName: String, unitName: String) =
            "journald-dump/${Uri.encode(containerName)}/${Uri.encode(unitName)}"
    }
    data object UnitDetail : Screen("unit-detail/{containerName}/{unitName}") {
        fun createRoute(containerName: String, unitName: String) =
            "unit-detail/${Uri.encode(containerName)}/${Uri.encode(unitName)}"
    }
    data object OverrideEditor : Screen("unit-override/{containerName}/{unitName}") {
        fun createRoute(containerName: String, unitName: String) =
            "unit-override/${Uri.encode(containerName)}/${Uri.encode(unitName)}"
    }
    data object Procd : Screen("procd/{containerName}") {
        fun createRoute(containerName: String) = "procd/${Uri.encode(containerName)}"
    }
    data object OpenRC : Screen("openrc/{containerName}") {
        fun createRoute(containerName: String) = "openrc/${Uri.encode(containerName)}"
    }
    data object Runit : Screen("runit/{containerName}") {
        fun createRoute(containerName: String) = "runit/${Uri.encode(containerName)}"
    }

    data object Terminal : Screen("terminal/{containerName}") {
        // A blank name is the ChDroid rootfs shell. The old createRoute("") produced
        // "terminal/", which never matched {containerName} and threw
        // IllegalArgumentException on the main thread, force-closing the app. Use a
        // real path segment and decode it back to "" in the destination.
        private const val ROOTFS_SENTINEL = "__chdroid_rootfs__"

        fun createRoute(containerName: String) =
            "terminal/${Uri.encode(if (containerName.isEmpty()) ROOTFS_SENTINEL else containerName)}"

        fun decode(containerName: String?): String =
            if (containerName == ROOTFS_SENTINEL) "" else (containerName ?: "")
    }
}

/**
 * Resolve the install-wizard [ContainerInstallationViewModel] scoped to the first
 * wizard screen's back-stack entry (so all wizard steps share one instance),
 * falling back to the current entry if that route isn't on the stack.
 */
@Composable
private fun wizardScopedViewModel(
    navController: NavHostController,
    backStackEntry: NavBackStackEntry
): ContainerInstallationViewModel = viewModel(
    remember(backStackEntry) {
        runCatching { navController.getBackStackEntry(Screen.ContainerName.route) }
            .getOrElse { backStackEntry }
    }
)

@Composable
fun ChDroidNavigation(
    navController: NavHostController = rememberNavController(),
    onContentReady: () -> Unit = {},
    pendingShortcut: String? = null,
    onShortcutHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val navScope = rememberCoroutineScope()
    val prefsManager = remember { PreferencesManager.getInstance(context) }

    // Tab requested by a launcher shortcut (Containers / Panel). Fed into
    // MainTabScreen, which scrolls the pager to it and clears the request.
    var requestedTab by remember { mutableStateOf<TabItem?>(null) }

    // Composed inside setContent, so the store owner is the activity and these outlive
    // every screen.
    val sharedContainerViewModel: ContainerViewModel = viewModel()
    val sharedAppStateViewModel: AppStateViewModel = viewModel()

    // Determine initial destination immediately (synchronous read)
    val initialDestination = remember(prefsManager) {
        if (prefsManager.isSetupCompleted) Screen.Home.route else Screen.Welcome.route
    }

    var rootStatus by remember { mutableStateOf<RootStatus?>(null) }

    // Signal content ready and check root in background if needed
    LaunchedEffect(Unit) {
        onContentReady()
        if (prefsManager.isSetupCompleted && prefsManager.rootChecked) {
            launch(Dispatchers.IO) {
                rootStatus = RootChecker.checkRootAccess()
            }
        }
    }

    // Route a launcher long-press shortcut to its destination. Containers/Panel
    // select a tab on the (reused) Home screen; Settings is pushed on top of it.
    // Ignored until onboarding is complete so we never deep-link past setup.
    LaunchedEffect(pendingShortcut) {
        val shortcut = pendingShortcut ?: return@LaunchedEffect
        if (prefsManager.isSetupCompleted) {
            when {
                // Tap on a "download complete" notification, carries the tarball's URI
                shortcut.startsWith("install:") -> navScope.launch {
                    val uriString = shortcut.removePrefix("install:")
                    // Rootfs ZIPs and tarballs share the full ChDroid wizard.
                    navController.navigate(Screen.ContainerName.createRoute(uriString)) {
                        popUpTo(Screen.Home.route) { inclusive = false }
                        launchSingleTop = true
                    }
                }
                shortcut == "settings" -> navController.navigate(Screen.Settings.route) {
                    popUpTo(Screen.Home.route) { inclusive = false }
                    launchSingleTop = true
                }
                shortcut == "containers" || shortcut == "panel" -> {
                    requestedTab =
                        if (shortcut == "containers") TabItem.Containers else TabItem.ControlPanel
                    navController.navigate(Screen.Home.createRoute()) {
                        popUpTo(Screen.Home.route) { inclusive = false }
                        launchSingleTop = true
                    }
                }
            }
        }
        onShortcutHandled()
    }

    // The NavHost default: a 200 ms fade both ways. Pop transitions follow these too.
    val defaultEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        fadeIn(animationSpec = AnimationUtils.fastSpec())
    }
    val defaultExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        fadeOut(animationSpec = AnimationUtils.fastSpec())
    }

    val setupEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        fadeIn(animationSpec = AnimationUtils.mediumSpec())
    }
    val setupExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        fadeOut(animationSpec = AnimationUtils.mediumSpec())
    }

    // Home grows in over a finished installer, backend or container, so landing there
    // reads as arriving somewhere rather than the installer being torn away.
    val installers = setOf(Screen.Installation.route, Screen.InstallationProgress.route)
    val homeEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (initialState.destination.route in installers) {
            scaleIn(initialScale = 0.9f, animationSpec = AnimationUtils.mediumSpec()) +
                fadeIn(animationSpec = AnimationUtils.mediumSpec())
        } else {
            fadeIn(animationSpec = AnimationUtils.fastSpec())
        }
    }

    NavHost(
        navController = navController,
        startDestination = initialDestination,
        enterTransition = defaultEnterTransition,
        exitTransition = defaultExitTransition
    ) {
        composable(
            route = Screen.Welcome.route,
            enterTransition = setupEnterTransition,
            exitTransition = setupExitTransition
        ) {
            WelcomeScreen(
                onNavigateToRootCheck = {
                    navController.navigate(Screen.RootCheck.route)
                }
            )
        }

        composable(
            route = Screen.RootCheck.route,
            enterTransition = setupEnterTransition,
            exitTransition = setupExitTransition
        ) {
            RootCheckScreen(
                rootStatus = rootStatus,
                onRootCheck = { status ->
                    rootStatus = status
                    prefsManager.rootChecked = true
                },
                onNavigateToInstallation = {
                    navController.navigate(Screen.Installation.route)
                },
                onSkip = {
                    prefsManager.isSetupCompleted = true
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Welcome.route) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = Screen.Installation.route,
            enterTransition = setupEnterTransition,
            // Home scales in over this screen, so the result hero has to be gone before
            // the new screen has settled or the two cross-paint; the fast spec does that.
            exitTransition = { fadeOut(animationSpec = AnimationUtils.fastSpec()) }
        ) {
            InstallationScreen(
                appStateViewModel = sharedAppStateViewModel,
                onInstallationComplete = {
                    prefsManager.isSetupCompleted = true

                    // Navigate to home with fromInstallation=true to trigger refresh
                    val isFromSetup = navController.previousBackStackEntry?.destination?.route == Screen.RootCheck.route
                    navController.navigate(Screen.Home.createRoute(fromInstallation = true)) {
                        if (isFromSetup) {
                            popUpTo(Screen.Welcome.route) { inclusive = true }
                        } else {
                            popUpTo(Screen.Home.route) { inclusive = true }
                        }
                    }
                }
            )
        }

        composable(
            route = Screen.Home.route,
            arguments = listOf(
                navArgument("fromInstallation") {
                    type = NavType.BoolType
                    defaultValue = false
                }
            ),
            enterTransition = homeEnterTransition,
            popEnterTransition = homeEnterTransition,
        ) { backStackEntry ->
            val fromInstallation = backStackEntry.arguments?.getBoolean("fromInstallation") ?: false

            MainTabScreen(
                appStateViewModel = sharedAppStateViewModel,
                containerViewModel = sharedContainerViewModel,
                // skipInitialRefresh=false when fromInstallation=true (invert the logic)
                skipInitialRefresh = !fromInstallation,
                requestedTab = requestedTab,
                onRequestedTabConsumed = { requestedTab = null },
                onNavigateToSettings = {
                    navController.navigate(Screen.Settings.route)
                },
                onNavigateToGettingStarted = {
                    navController.navigate(Screen.GettingStarted.route)
                },
                onNavigateToInstallation = {
                    navController.navigate(Screen.Installation.route)
                },
                onNavigateToContainerInstallation = { uri ->
                    navScope.launch {
                        // One wizard for every rootfs, ZIP or tarball.
                        navController.navigate(Screen.ContainerName.createRoute(uri.toString()))
                    }
                },
                onNavigateToEditContainer = { containerName ->
                    navController.navigate(Screen.EditContainer.createRoute(containerName))
                },
                onNavigateToEditRootfs = {
                    navController.navigate(Screen.EditRootfs.route)
                },
                onNavigateToContainerDetails = { containerName ->
                    navController.navigate(Screen.ContainerDetails.createRoute(containerName))
                },
                onNavigateToTerminal = { containerName ->
                    runCatching {
                        navController.navigate(Screen.Terminal.createRoute(containerName)) {
                            // Tapping the card repeatedly must reuse the open terminal,
                            // not stack a new destination on every tap.
                            launchSingleTop = true
                        }
                    }.onFailure {
                        com.chdroid.app.util.CrashLogger.log("terminal nav failed: ${it.message}")
                    }
                }
            )
        }

        composable(Screen.GettingStarted.route) {
            GettingStartedScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // Container installation wizard screens. ChDroid rootfs ZIPs enter here
        // too, so setup is identical to ChDroid: name -> config -> sparse
        // image -> summary -> progress. The ZIP branch in ContainerInstaller
        // installs the CLI rootfs instead of a ChDroid container.
        composable(Screen.ContainerName.route) { backStackEntry ->
            val viewModel: ContainerInstallationViewModel = viewModel(backStackEntry)
            val tarballUriString = backStackEntry.arguments?.getString("tarballUri") ?: ""
            val tarballUri = Uri.parse(tarballUriString)
            LaunchedEffect(tarballUri) {
                viewModel.setTarball(context, tarballUri)
            }

            // ContainerNameScreen only reads its initial values once, so hold it until
            // the archive has been checked for settings to prefill.
            if (viewModel.readingRecommendation) {
                FullScreenLoading(context.getString(R.string.rootfs_config_loading))
            } else {
                ContainerNameScreen(
                    initialName = viewModel.containerName,
                    initialHostname = viewModel.hostname,
                    recommendationNotice = viewModel.recommendationNotice,
                    existingContainerNames = sharedContainerViewModel.containerList.map { it.name },
                    onNext = { name, hostname ->
                        viewModel.setName(name)
                        viewModel.updateHostname(hostname)
                        navController.navigate(
                            if (viewModel.recommendationLoaded) Screen.RecommendedConfig.route
                            else Screen.ContainerConfig.route
                        )
                    },
                    onClose = {
                        navController.popBackStack()
                    }
                )
            }
        }

        composable(Screen.RecommendedConfig.route) {
            RecommendedConfigScreen(
                onNext = { navController.navigate(Screen.ContainerConfig.route) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.ContainerConfig.route) { backStackEntry ->
            val viewModel = wizardScopedViewModel(navController, backStackEntry)

            ContainerConfigScreen(
                initialState = viewModel.configState,
                containerName = viewModel.containerName,
                installedContainers = sharedContainerViewModel.containerList,
                onNext = { state ->
                    viewModel.setConfig(state)
                    navController.navigate(Screen.SparseImageConfig.route)
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.SparseImageConfig.route) { backStackEntry ->
            val viewModel = wizardScopedViewModel(navController, backStackEntry)

            SparseImageConfigScreen(
                initialUseSparseImage = viewModel.useSparseImage,
                initialSizeGB = viewModel.sparseImageSizeGB,
                initialStorageDir = viewModel.storageDir,
                onNext = { useSparseImage, sizeGB, storageDir ->
                    viewModel.setSparseImageConfig(useSparseImage, sizeGB, storageDir)
                    navController.navigate(Screen.InstallationSummary.route)
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.InstallationSummary.route) { backStackEntry ->
            val viewModel = wizardScopedViewModel(navController, backStackEntry)
            val config = viewModel.buildConfig()
            val tarballUri = viewModel.tarballUri
            val ctx = LocalContext.current

            if (config != null && tarballUri != null) {
                // Extract filename from URI using FilePickerUtils (handles recent files properly)
                var tarballName by remember { mutableStateOf<String?>(null) }

                LaunchedEffect(tarballUri) {
                    tarballName = FilePickerUtils.getFileName(ctx, tarballUri) ?: "container.tar.gz"
                }

                // Show loading while extracting filename
                if (tarballName == null) {
                    FullScreenLoading()
                } else {
                    InstallationSummaryScreen(
                        config = config,
                        tarballName = tarballName!!,
                        onInstall = {
                            navController.navigate(Screen.InstallationProgress.route)
                        },
                        onBack = {
                            navController.popBackStack()
                        }
                    )
                }
            } else {
                // Error state - navigate back
                LaunchedEffect(Unit) {
                    navController.popBackStack(Screen.Home.route, false)
                }
            }
        }

        composable(Screen.InstallationProgress.route) { backStackEntry ->
            val viewModel = wizardScopedViewModel(navController, backStackEntry)
            val config = viewModel.buildConfig()
            val tarballUri = viewModel.tarballUri

            if (config != null && tarballUri != null) {
                InstallationProgressScreen(
                    tarballUri = tarballUri,
                    config = config,
                    onSuccess = {
                        viewModel.reset()
                        // Trigger container list refresh before navigating back
                        sharedContainerViewModel.fetchContainerList()
                        navController.popBackStack(Screen.Home.route, false)
                    },
                    onError = {
                        navController.popBackStack(Screen.Home.route, false)
                    }
                )
            } else {
                // Error state - navigate back
                LaunchedEffect(Unit) {
                    navController.popBackStack(Screen.Home.route, false)
                }
            }
        }

        composable(Screen.EditContainer.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            // Use shared ViewModel to ensure updates are reflected in other screens
            val containerViewModel: ContainerViewModel = sharedContainerViewModel

            var containerInfo by remember { mutableStateOf<com.chdroid.app.util.ContainerInfo?>(null) }
            var isLoading by remember { mutableStateOf(true) }

            LaunchedEffect(containerName) {
                isLoading = true
                containerInfo = withContext(Dispatchers.IO) {
                    ContainerManager.getContainerInfo(containerName)
                }
                isLoading = false
            }

            if (isLoading) {
                FullScreenLoading(size = LoadingSize.Medium)
            } else {
                containerInfo?.let { container ->
                    EditContainerScreen(
                        container = container,
                        containerViewModel = containerViewModel,
                        onBack = {
                            navController.popBackStack()
                        }
                    )
                } ?: LaunchedEffect(Unit) {
                    navController.popBackStack()
                }
            }
        }

        composable(Screen.EditRootfs.route) {
            ChDroidRootfsEditScreen(
                containerViewModel = sharedContainerViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                appStateViewModel = sharedAppStateViewModel,
                onBack = {
                    // Simply pop back - no refresh needed (ViewModel preserves state)
                    navController.popBackStack()
                },
                onNavigateToInstallation = {
                    navController.navigate(Screen.Installation.route)
                },
                onNavigateToRequirements = {
                    navController.navigate(Screen.Requirements.route)
                },
                onNavigateToAutoBootPriority = {
                    navController.navigate(Screen.AutoBootPriority.route)
                },
                onNavigateToTerminalAppearance = {
                    navController.navigate(Screen.TerminalAppearance.route)
                },
                // Empty container name is the app's existing bare-root shell path:
                // ChDroidTerminalSession falls back to plain `su` for it.
                onOpenRootTerminal = {
                    navController.navigate(Screen.Terminal.createRoute(""))
                }
            )
        }

        composable(Screen.TerminalAppearance.route) {
            TerminalAppearanceScreen(
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.AutoBootPriority.route) {
            AutoBootPriorityScreen(
                containerViewModel = sharedContainerViewModel,
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.Requirements.route) {
            RequirementsScreen(
                appStateViewModel = sharedAppStateViewModel,
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }

        composable(Screen.ContainerDetails.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            // Use shared ViewModel to ensure we see updated details
            val containerViewModel: ContainerViewModel = sharedContainerViewModel
            val container = containerViewModel.containerList.find { it.name == containerName }

            container?.let {
                ContainerDetailsScreen(
                    container = it,
                    onNavigateBack = {
                        navController.popBackStack()
                        sharedContainerViewModel.refresh()
                    },
                    onNavigateToServices = { initSystem ->
                        when (initSystem) {
                            com.chdroid.app.ui.screen.InitSystem.SYSTEMD ->
                                navController.navigate(Screen.Systemd.createRoute(containerName))
                            com.chdroid.app.ui.screen.InitSystem.PROCD ->
                                navController.navigate(Screen.Procd.createRoute(containerName))
                            com.chdroid.app.ui.screen.InitSystem.OPENRC ->
                                navController.navigate(Screen.OpenRC.createRoute(containerName))
                            com.chdroid.app.ui.screen.InitSystem.RUNIT ->
                                navController.navigate(Screen.Runit.createRoute(containerName))
                        }
                    },
                    onNavigateToTerminal = {
                        navController.navigate(Screen.Terminal.createRoute(containerName))
                    }
                )
            } ?: LaunchedEffect(Unit) {
                navController.popBackStack()
            }
        }

        composable(Screen.Systemd.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            SystemdScreen(
                containerName = containerName,
                onNavigateBack = { navController.popBackStack() },
                onInspectUnit = { unitName -> navController.navigate(Screen.UnitDetail.createRoute(containerName, unitName)) },
                onEditOverride = { unitName -> navController.navigate(Screen.OverrideEditor.createRoute(containerName, unitName)) },
                onViewLogs = { unitName -> navController.navigate(Screen.JournaldDump.createRoute(containerName, unitName)) }
            )
        }

        composable(Screen.JournaldDump.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            val unitName = backStackEntry.arguments?.getString("unitName") ?: ""
            JournaldScreen(
                containerName = containerName,
                unitName = unitName,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.UnitDetail.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            val unitName = backStackEntry.arguments?.getString("unitName") ?: ""
            UnitDetailScreen(
                containerName = containerName,
                unitName = unitName,
                onNavigateBack = { navController.popBackStack() },
                onEditOverride = { navController.navigate(Screen.OverrideEditor.createRoute(containerName, unitName)) },
                onViewLogs = { navController.navigate(Screen.JournaldDump.createRoute(containerName, unitName)) }
            )
        }

        composable(Screen.OverrideEditor.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            val unitName = backStackEntry.arguments?.getString("unitName") ?: ""
            OverrideEditorScreen(
                containerName = containerName,
                unitName = unitName,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Procd.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            ProcdScreen(
                containerName = containerName,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.OpenRC.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            OpenRCScreen(
                containerName = containerName,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Runit.route) { backStackEntry ->
            val containerName = backStackEntry.arguments?.getString("containerName") ?: ""
            RunitScreen(
                containerName = containerName,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.Terminal.route,
            arguments = listOf(navArgument("containerName") {
                type = NavType.StringType
                defaultValue = ""
            })
        ) { backStackEntry ->
            val containerName = Screen.Terminal.decode(
                backStackEntry.arguments?.getString("containerName")
            )
            // Log once per real entry. This composable body also runs on every
            // recomposition, so an inline log made the breadcrumb look like a
            // navigation loop when the 2s status polls refreshed the parent.
            LaunchedEffect(Unit) {
                com.chdroid.app.util.CrashLogger.log("terminal route entered: name='$containerName'")
            }
            ContainerTerminalScreen(
                containerName = containerName,
                onNavigateBack = {
                    // No container refresh here: in the CLI fork the terminal is
                    // the chroot shell, not a ChDroid container. Refreshing
                    // asked the absent backend for a list, replaced the cached
                    // entries with an empty result, and blanked every tab on the
                    // way back. The rootfs card polls status on its own.
                    navController.popBackStack()
                }
            )
        }
    }
}
