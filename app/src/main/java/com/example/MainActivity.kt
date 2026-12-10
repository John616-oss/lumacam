package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.firebase.configureAppCheck
import com.example.model.HardwareCapabilitiesInfo
import com.example.ui.screens.AiStudioScreen
import com.example.ui.screens.CameraViewfinderScreen
import com.example.ui.screens.CloudVaultScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.theme.AmberGold
import com.example.ui.theme.GunmetalSurface
import com.example.ui.theme.LumaCamTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.LumaCamViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

object LumaRoutes {
    const val CAMERA = "camera"
    const val GALLERY = "gallery"
    const val STUDIO = "studio"
    const val CLOUD = "cloud"
}

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val LUMA_TABS = listOf(
    NavTab(LumaRoutes.CAMERA, R.string.tab_camera, Icons.Rounded.CameraAlt, Icons.Outlined.CameraAlt),
    NavTab(LumaRoutes.GALLERY, R.string.tab_gallery, Icons.Rounded.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    NavTab(LumaRoutes.STUDIO, R.string.tab_studio, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    NavTab(LumaRoutes.CLOUD, R.string.tab_cloud, Icons.Rounded.CloudDone, Icons.Outlined.CloudQueue)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Step 1: Configure App Check with launch intent before setContent or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            LumaCamTheme {
                LumaCamAppRoot()
            }
        }
    }
}

@Composable
fun LumaCamAppRoot() {
    val context = LocalContext.current
    val firebaseAvailable = remember(context) { FirebaseApp.getApps(context).isNotEmpty() }
    var currentUser by remember(firebaseAvailable) {
        mutableStateOf(if (firebaseAvailable) Firebase.auth.currentUser else null)
    }

    DisposableEffect(firebaseAvailable) {
        if (!firebaseAvailable) {
            onDispose { }
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            Firebase.auth.addAuthStateListener(listener)
            onDispose { Firebase.auth.removeAuthStateListener(listener) }
        }
    }

    val uid = currentUser?.uid
    key(uid ?: "local_device") {
        val viewModel: LumaCamViewModel = viewModel(
            key = uid ?: "local_device",
            factory = LumaCamViewModel.provideFactory(uid)
        )
        LaunchedEffect(uid) {
            if (uid != null) {
                viewModel.syncUserProfile(
                    displayName = currentUser?.displayName ?: "LumaCam Photographer",
                    email = currentUser?.email
                )
            }
        }
        LumaCamMainShell(
            viewModel = viewModel,
            onAuthStateChanged = {
                currentUser = if (firebaseAvailable) Firebase.auth.currentUser else null
            }
        )
    }
}

@Composable
private fun LumaCamMainShell(
    viewModel: LumaCamViewModel,
    onAuthStateChanged: () -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val snackbarHostState = remember { SnackbarHostState() }
    val globalBanner by viewModel.globalBanner.collectAsStateWithLifecycle()
    var hardwareInfo by remember { mutableStateOf(HardwareCapabilitiesInfo()) }

    LaunchedEffect(globalBanner) {
        val msg = globalBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = GunmetalSurface,
                        tonalElevation = 0.dp
                    ) {
                        LUMA_TABS.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ObsidianBg,
                                    selectedTextColor = AmberGold,
                                    indicatorColor = AmberGold,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = GunmetalSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        LUMA_TABS.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ObsidianBg,
                                    selectedTextColor = AmberGold,
                                    indicatorColor = AmberGold,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                ),
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = LumaRoutes.CAMERA
                    ) {
                        composable(LumaRoutes.CAMERA) {
                            CameraViewfinderScreen(
                                viewModel = viewModel,
                                onOpenGallery = { navigateToTab(LumaRoutes.GALLERY) },
                                onOpenStudio = { navigateToTab(LumaRoutes.STUDIO) },
                                onHardwareCapabilitiesUpdated = { hardwareInfo = it }
                            )
                        }
                        composable(LumaRoutes.GALLERY) {
                            GalleryScreen(
                                viewModel = viewModel,
                                onOpenInStudio = { navigateToTab(LumaRoutes.STUDIO) }
                            )
                        }
                        composable(LumaRoutes.STUDIO) {
                            AiStudioScreen(viewModel = viewModel)
                        }
                        composable(LumaRoutes.CLOUD) {
                            CloudVaultScreen(
                                viewModel = viewModel,
                                hardwareInfo = hardwareInfo,
                                onAuthStateChanged = onAuthStateChanged
                            )
                        }
                    }
                }
            }
        }
    }
}
