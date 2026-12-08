package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.configureAppCheck
import com.example.ui.PentagramaViewModel
import com.example.ui.screens.AudioInputScreen
import com.example.ui.screens.InstrumentCatalogScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ScoreViewerScreen
import com.example.ui.theme.PentagramaTheme

private const val ROUTE_STUDIO = "studio"
private const val ROUTE_INPUT = "audio_input"
private const val ROUTE_VIEWER = "score_viewer"
private const val ROUTE_LIBRARY = "library"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory Step 1: Configure Firebase App Check with launch intent before UI/ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        setContent {
            PentagramaTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    PentagramaApp()
                }
            }
        }
    }
}

@Composable
private fun PentagramaApp(
    viewModel: PentagramaViewModel = viewModel()
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_STUDIO

    val studioState by viewModel.studioState.collectAsStateWithLifecycle()
    val viewerState by viewModel.viewerState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val savedScores by viewModel.savedScores.collectAsStateWithLifecycle()
    val libraryQuery by viewModel.libraryQuery.collectAsStateWithLifecycle()

    val showTopLevelNav = currentRoute == ROUTE_STUDIO || currentRoute == ROUTE_LIBRARY

    val navigateTopLevel: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(ROUTE_STUDIO) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 680.dp && showTopLevelNav

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.statusBarsPadding()
                ) {
                    NavigationRailItem(
                        selected = currentRoute == ROUTE_STUDIO,
                        onClick = { navigateTopLevel(ROUTE_STUDIO) },
                        icon = {
                            Icon(
                                imageVector = if (currentRoute == ROUTE_STUDIO) {
                                    Icons.Rounded.MusicNote
                                } else {
                                    Icons.Outlined.MusicNote
                                },
                                contentDescription = stringResource(R.string.nav_studio)
                            )
                        },
                        label = { Text(stringResource(R.string.nav_studio)) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.testTag("nav_rail_studio")
                    )
                    NavigationRailItem(
                        selected = currentRoute == ROUTE_LIBRARY,
                        onClick = { navigateTopLevel(ROUTE_LIBRARY) },
                        icon = {
                            Icon(
                                imageVector = if (currentRoute == ROUTE_LIBRARY) {
                                    Icons.Rounded.FolderCopy
                                } else {
                                    Icons.Outlined.FolderCopy
                                },
                                contentDescription = stringResource(R.string.nav_library)
                            )
                        },
                        label = { Text(stringResource(R.string.nav_library)) },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.testTag("nav_rail_library")
                    )
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = if (showTopLevelNav) {
                    WindowInsets.safeDrawing
                } else {
                    WindowInsets(0, 0, 0, 0)
                },
                bottomBar = {
                    if (showTopLevelNav && !useNavigationRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            NavigationBarItem(
                                selected = currentRoute == ROUTE_STUDIO,
                                onClick = { navigateTopLevel(ROUTE_STUDIO) },
                                icon = {
                                    Icon(
                                        imageVector = if (currentRoute == ROUTE_STUDIO) {
                                            Icons.Rounded.MusicNote
                                        } else {
                                            Icons.Outlined.MusicNote
                                        },
                                        contentDescription = stringResource(R.string.nav_studio)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_studio)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag("nav_bar_studio")
                            )
                            NavigationBarItem(
                                selected = currentRoute == ROUTE_LIBRARY,
                                onClick = { navigateTopLevel(ROUTE_LIBRARY) },
                                icon = {
                                    Icon(
                                        imageVector = if (currentRoute == ROUTE_LIBRARY) {
                                            Icons.Rounded.FolderCopy
                                        } else {
                                            Icons.Outlined.FolderCopy
                                        },
                                        contentDescription = stringResource(R.string.nav_library)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_library)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag("nav_bar_library")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = ROUTE_STUDIO,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    composable(ROUTE_STUDIO) {
                        InstrumentCatalogScreen(
                            state = studioState,
                            onSearchChange = viewModel::updateInstrumentSearch,
                            onFamilySelect = viewModel::selectFamily,
                            onInstrumentSelect = { instrument ->
                                viewModel.selectInstrument(instrument)
                                navController.navigate(ROUTE_INPUT)
                            }
                        )
                    }

                    composable(ROUTE_INPUT) {
                        AudioInputScreen(
                            state = studioState,
                            onBack = { navController.popBackStack() },
                            onSelectTab = viewModel::selectInputTab,
                            onPickDocument = viewModel::loadDocumentUri,
                            onLinkChange = viewModel::updateLinkInput,
                            onResolveLink = viewModel::resolveLinkInput,
                            onStartRecord = viewModel::startRecording,
                            onStopRecord = viewModel::stopRecordingAndPrepare,
                            onClearAudio = viewModel::clearPreparedAudio,
                            onTranscribe = {
                                viewModel.transcribeReadyAudio {
                                    navController.navigate(ROUTE_VIEWER)
                                }
                            },
                            onDismissError = viewModel::dismissTranscriptionError
                        )
                    }

                    composable(ROUTE_VIEWER) {
                        ScoreViewerScreen(
                            viewerState = viewerState,
                            playbackState = playbackState,
                            onBack = { navController.popBackStack() },
                            onTogglePaperStyle = viewModel::togglePaperStyle,
                            onZoomDelta = viewModel::adjustZoom,
                            onZoomSet = viewModel::setZoom,
                            onTogglePlay = viewModel::togglePlayback,
                            onStopPlay = viewModel::stopPlayback,
                            onCycleSpeed = viewModel::cyclePlaybackSpeed,
                            onExportPdf = viewModel::preparePdfExport,
                            onExportPng = viewModel::preparePngExport,
                            onSaveArtifact = viewModel::saveArtifactToDestination,
                            onClearExportStatus = viewModel::clearExportStatus
                        )
                    }

                    composable(ROUTE_LIBRARY) {
                        LibraryScreen(
                            scores = savedScores,
                            query = libraryQuery,
                            onQueryChange = viewModel::updateLibraryQuery,
                            onOpenScore = { score ->
                                viewModel.openScore(score)
                                navController.navigate(ROUTE_VIEWER)
                            },
                            onDeleteScore = viewModel::deleteScore,
                            onGoToStudio = { navigateTopLevel(ROUTE_STUDIO) }
                        )
                    }
                }
            }
        }
    }
}
