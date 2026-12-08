package com.example.ui.screens

import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.audio.PlaybackState
import com.example.notation.ExportedArtifact
import com.example.notation.ScoreCanvasRenderer
import com.example.notation.ScoreExporter
import com.example.notation.SheetPaperStyle
import com.example.ui.ExportUiState
import com.example.ui.ViewerUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScoreViewerScreen(
    viewerState: ViewerUiState,
    playbackState: PlaybackState,
    onBack: () -> Unit,
    onTogglePaperStyle: () -> Unit,
    onZoomDelta: (Float) -> Unit,
    onZoomSet: (Float) -> Unit,
    onTogglePlay: () -> Unit,
    onStopPlay: () -> Unit,
    onCycleSpeed: () -> Unit,
    onExportPdf: ((ExportedArtifact) -> Unit) -> Unit,
    onExportPng: ((ExportedArtifact) -> Unit) -> Unit,
    onSaveArtifact: (ExportedArtifact, android.net.Uri) -> Unit,
    onClearExportStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showExportSheet by remember { mutableStateOf(false) }
    var pendingSaveArtifact by remember { mutableStateOf<ExportedArtifact?>(null) }

    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val artifact = pendingSaveArtifact
        if (uri != null && artifact != null) {
            onSaveArtifact(artifact, uri)
        }
        pendingSaveArtifact = null
    }

    val savePngLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        val artifact = pendingSaveArtifact
        if (uri != null && artifact != null) {
            onSaveArtifact(artifact, uri)
        }
        pendingSaveArtifact = null
    }

    DisposableEffect(Unit) {
        onDispose {
            onStopPlay()
        }
    }

    LaunchedEffect(viewerState.exportState) {
        when (val export = viewerState.exportState) {
            is ExportUiState.Message -> {
                snackbarHostState.showSnackbar(export.text)
                onClearExportStatus()
            }

            is ExportUiState.Error -> {
                snackbarHostState.showSnackbar(export.message)
                onClearExportStatus()
            }

            else -> Unit
        }
    }

    val score = viewerState.score
    val titleTypeface = remember(context) {
        runCatching { ResourcesCompat.getFont(context, R.font.playfair_display) }.getOrNull()
            ?: Typeface.SERIF
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = score?.title ?: "Partitura",
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (score != null) {
                            Text(
                                text = "${score.instrumentName} • ${score.measures.size} compases",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            onStopPlay()
                            onBack()
                        },
                        modifier = Modifier.testTag("viewer_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Volver"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onTogglePaperStyle,
                        modifier = Modifier.testTag("toggle_paper_style_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Contrast,
                            contentDescription = if (viewerState.paperStyle == SheetPaperStyle.DARK_STUDIO) {
                                "Cambiar a papel clásico"
                            } else {
                                "Cambiar a estudio oscuro"
                            },
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { showExportSheet = true },
                        enabled = score != null,
                        modifier = Modifier.testTag("open_export_sheet_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Exportar PDF o PNG",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            if (score != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        if (playbackState.isPlaying) {
                            LinearProgressIndicator(
                                progress = { playbackState.progress.coerceIn(0f, 1f) },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Playback transport controls
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledIconButton(
                                    onClick = onTogglePlay,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("score_play_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = if (playbackState.isPlaying) {
                                            Icons.Rounded.Stop
                                        } else {
                                            Icons.Rounded.PlayArrow
                                        },
                                        contentDescription = if (playbackState.isPlaying) {
                                            "Detener reproducción"
                                        } else {
                                            "Reproducir partitura"
                                        }
                                    )
                                }

                                Surface(
                                    onClick = onCycleSpeed,
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.testTag("playback_speed_button")
                                ) {
                                    Text(
                                        text = "${playbackState.speedMultiplier}x",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }

                            // Technical score badge (BPM / Time / Key)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${score.tempoBpm} BPM • ${score.timeSignature}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Tonalidad ${score.keySignature}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Zoom controls
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = { onZoomDelta(-0.15f) },
                                    modifier = Modifier.testTag("score_zoom_out_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ZoomOut,
                                        contentDescription = "Alejar partitura"
                                    )
                                }
                                Text(
                                    text = "${(viewerState.zoomScale * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                IconButton(
                                    onClick = { onZoomDelta(0.15f) },
                                    modifier = Modifier.testTag("score_zoom_in_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ZoomIn,
                                        contentDescription = "Acercar partitura"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (score == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Selecciona o transcribe una partitura para verla aquí.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val density = LocalDensity.current
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .pointerInput(viewerState.zoomScale) {
                        detectTransformGestures { _, _, zoom, _ ->
                            if (zoom != 1f) {
                                onZoomSet(viewerState.zoomScale * zoom)
                            }
                        }
                    }
            ) {
                val canvasWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(320f)
                val layoutMetrics = remember(score, canvasWidthPx, viewerState.zoomScale) {
                    ScoreCanvasRenderer.measureLayout(
                        score = score,
                        widthPx = canvasWidthPx,
                        scale = viewerState.zoomScale
                    )
                }
                val canvasHeightDp = with(density) { layoutMetrics.totalHeight.toDp() }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("sheet_music_canvas_container")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(canvasHeightDp)
                        ) {
                            drawIntoCanvas { composeCanvas ->
                                ScoreCanvasRenderer.renderFullScore(
                                    canvas = composeCanvas.nativeCanvas,
                                    score = score,
                                    widthPx = size.width,
                                    style = viewerState.paperStyle,
                                    scale = viewerState.zoomScale,
                                    activeMeasureIndex = playbackState.activeMeasureIndex,
                                    activeEventIndex = playbackState.activeEventIndex,
                                    titleTypeface = titleTypeface
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExportSheet && score != null) {
        ModalBottomSheet(
            onDismissRequest = { showExportSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Exportar partitura",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Se genera siempre en alta nitidez sobre papel claro, lista para imprimir o compartir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (viewerState.exportState is ExportUiState.Working) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(viewerState.exportState.formatLabel)
                    }
                } else {
                    // PDF Row
                    ExportOptionCard(
                        icon = Icons.Rounded.PictureAsPdf,
                        title = "Documento PDF (A4 vectorial)",
                        subtitle = "Ideal para imprimir o abrir en tablets y lectores musicales.",
                        onShare = {
                            onExportPdf { artifact ->
                                showExportSheet = false
                                context.startActivity(ScoreExporter.buildShareIntent(artifact, score.title))
                            }
                        },
                        onSave = {
                            onExportPdf { artifact ->
                                pendingSaveArtifact = artifact
                                showExportSheet = false
                                savePdfLauncher.launch(artifact.suggestedFileName)
                            }
                        },
                        shareTag = "export_share_pdf_button",
                        saveTag = "export_save_pdf_button"
                    )

                    // PNG Row
                    ExportOptionCard(
                        icon = Icons.Rounded.Image,
                        title = "Imagen PNG de alta resolución",
                        subtitle = "Perfecta para enviar rápido por WhatsApp o guardar en galería.",
                        onShare = {
                            onExportPng { artifact ->
                                showExportSheet = false
                                context.startActivity(ScoreExporter.buildShareIntent(artifact, score.title))
                            }
                        },
                        onSave = {
                            onExportPng { artifact ->
                                pendingSaveArtifact = artifact
                                showExportSheet = false
                                savePngLauncher.launch(artifact.suggestedFileName)
                            }
                        },
                        shareTag = "export_share_png_button",
                        saveTag = "export_save_png_button"
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun ExportOptionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onShare: () -> Unit,
    onSave: () -> Unit,
    shareTag: String,
    saveTag: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Column {
                    Text(text = title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onSave,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag(saveTag)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Guardar")
                }
                OutlinedButton(
                    onClick = onShare,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag(shareTag)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Compartir")
                }
            }
        }
    }
}
