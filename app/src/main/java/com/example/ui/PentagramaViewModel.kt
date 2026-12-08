package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.PlaybackState
import com.example.audio.ScoreSynthesizerPlayer
import com.example.data.ai.SheetMusicTranscriptionService
import com.example.data.audio.AudioSourceManager
import com.example.data.audio.LinkResolveResult
import com.example.data.audio.PreparedAudio
import com.example.data.audio.StudioAudioRecorder
import com.example.data.local.ScoreDatabase
import com.example.data.local.ScoreRepository
import com.example.model.InstrumentCatalog
import com.example.model.InstrumentFamily
import com.example.model.InstrumentSpec
import com.example.model.MusicScore
import com.example.notation.ExportedArtifact
import com.example.notation.ScoreExporter
import com.example.notation.SheetPaperStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "PentagramaVM"

enum class AudioInputTab {
    FILE,
    LINK,
    RECORD
}

sealed interface TranscriptionStatus {
    data object Idle : TranscriptionStatus
    data class InProgress(val message: String) : TranscriptionStatus
    data class Error(val message: String) : TranscriptionStatus
}

data class SocialRestrictionNotice(
    val platformName: String,
    val reason: String
)

data class StudioUiState(
    val searchQuery: String = "",
    val selectedFamily: InstrumentFamily = InstrumentFamily.ALL,
    val selectedInstrument: InstrumentSpec = InstrumentCatalog.all.first(),
    val inputTab: AudioInputTab = AudioInputTab.FILE,
    val preparedAudio: PreparedAudio? = null,
    val isPreparingFile: Boolean = false,
    val fileError: String? = null,
    val linkInput: String = "",
    val isResolvingLink: Boolean = false,
    val linkError: String? = null,
    val socialRestriction: SocialRestrictionNotice? = null,
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val waveformSamples: List<Float> = List(28) { 0.08f },
    val recordError: String? = null,
    val transcriptionStatus: TranscriptionStatus = TranscriptionStatus.Idle
)

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Working(val formatLabel: String) : ExportUiState
    data class Ready(val artifact: ExportedArtifact) : ExportUiState
    data class Message(val text: String) : ExportUiState
    data class Error(val message: String) : ExportUiState
}

data class ViewerUiState(
    val score: MusicScore? = null,
    val paperStyle: SheetPaperStyle = SheetPaperStyle.DARK_STUDIO,
    val zoomScale: Float = 1.0f,
    val exportState: ExportUiState = ExportUiState.Idle
)

class PentagramaViewModel(application: Application) : AndroidViewModel(application) {

    private val database = ScoreDatabase.getInstance(application)
    private val repository = ScoreRepository(database.scoreDao())
    private val audioManager = AudioSourceManager(application)
    private val recorder = StudioAudioRecorder(application)
    private val transcriptionService = SheetMusicTranscriptionService()
    private val synthesizer = ScoreSynthesizerPlayer()

    private val _studioState = MutableStateFlow(StudioUiState())
    val studioState: StateFlow<StudioUiState> = _studioState.asStateFlow()

    private val _viewerState = MutableStateFlow(ViewerUiState())
    val viewerState: StateFlow<ViewerUiState> = _viewerState.asStateFlow()

    val playbackState: StateFlow<PlaybackState> = synthesizer.state

    private val _libraryQuery = MutableStateFlow("")
    val libraryQuery: StateFlow<String> = _libraryQuery.asStateFlow()

    val savedScores: StateFlow<List<MusicScore>> = repository.allScores.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private var recordingJob: Job? = null
    private var lastRecordedFile: File? = null

    // --- Catalog Actions ---

    fun updateInstrumentSearch(query: String) {
        _studioState.update { it.copy(searchQuery = query) }
    }

    fun selectFamily(family: InstrumentFamily) {
        _studioState.update { it.copy(selectedFamily = family) }
    }

    fun selectInstrument(instrument: InstrumentSpec) {
        stopRecordingInternal()
        _studioState.update {
            it.copy(
                selectedInstrument = instrument,
                fileError = null,
                linkError = null,
                recordError = null,
                socialRestriction = null,
                transcriptionStatus = TranscriptionStatus.Idle
            )
        }
    }

    // --- Input Tab & Source Actions ---

    fun selectInputTab(tab: AudioInputTab) {
        if (_studioState.value.isRecording && tab != AudioInputTab.RECORD) {
            stopRecordingAndPrepare()
        }
        _studioState.update {
            it.copy(
                inputTab = tab,
                fileError = null,
                linkError = null,
                recordError = null,
                transcriptionStatus = TranscriptionStatus.Idle
            )
        }
    }

    fun clearPreparedAudio() {
        _studioState.update {
            it.copy(
                preparedAudio = null,
                fileError = null,
                linkError = null,
                recordError = null,
                socialRestriction = null,
                transcriptionStatus = TranscriptionStatus.Idle
            )
        }
    }

    fun loadDocumentUri(uri: Uri) {
        viewModelScope.launch {
            _studioState.update {
                it.copy(
                    isPreparingFile = true,
                    fileError = null,
                    socialRestriction = null,
                    transcriptionStatus = TranscriptionStatus.Idle
                )
            }
            val result = audioManager.prepareFromDocumentUri(uri)
            result.fold(
                onSuccess = { prepared ->
                    _studioState.update {
                        it.copy(
                            isPreparingFile = false,
                            preparedAudio = prepared,
                            fileError = null
                        )
                    }
                },
                onFailure = { error ->
                    _studioState.update {
                        it.copy(
                            isPreparingFile = false,
                            fileError = error.localizedMessage ?: "No se pudo leer el archivo seleccionado."
                        )
                    }
                }
            )
        }
    }

    fun updateLinkInput(url: String) {
        _studioState.update {
            it.copy(
                linkInput = url,
                linkError = null,
                socialRestriction = null
            )
        }
    }

    fun resolveLinkInput() {
        val rawUrl = _studioState.value.linkInput.trim()
        if (rawUrl.isBlank()) {
            _studioState.update { it.copy(linkError = "Pega un enlace antes de continuar.") }
            return
        }
        viewModelScope.launch {
            _studioState.update {
                it.copy(
                    isResolvingLink = true,
                    linkError = null,
                    socialRestriction = null,
                    transcriptionStatus = TranscriptionStatus.Idle
                )
            }
            when (val result = audioManager.resolveFromUrl(rawUrl)) {
                is LinkResolveResult.Ready -> {
                    _studioState.update {
                        it.copy(
                            isResolvingLink = false,
                            preparedAudio = result.audio,
                            linkError = null,
                            socialRestriction = null
                        )
                    }
                }

                is LinkResolveResult.SocialRestricted -> {
                    _studioState.update {
                        it.copy(
                            isResolvingLink = false,
                            preparedAudio = null,
                            socialRestriction = SocialRestrictionNotice(
                                platformName = result.platformName,
                                reason = result.reason
                            )
                        )
                    }
                }

                is LinkResolveResult.Error -> {
                    _studioState.update {
                        it.copy(
                            isResolvingLink = false,
                            linkError = result.message
                        )
                    }
                }
            }
        }
    }

    fun startRecording() {
        if (_studioState.value.isRecording) return
        try {
            lastRecordedFile?.delete()
            lastRecordedFile = recorder.startRecording()
            _studioState.update {
                it.copy(
                    isRecording = true,
                    recordingSeconds = 0,
                    waveformSamples = List(28) { 0.08f },
                    recordError = null,
                    preparedAudio = null,
                    transcriptionStatus = TranscriptionStatus.Idle
                )
            }
            recordingJob = viewModelScope.launch {
                val startMs = System.currentTimeMillis()
                while (isActive) {
                    delay(85L)
                    val level = recorder.readNormalizedAmplitude()
                    val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                    _studioState.update { current ->
                        val updatedWave = (current.waveformSamples.drop(1) + level)
                        current.copy(
                            recordingSeconds = elapsedSec,
                            waveformSamples = updatedWave
                        )
                    }
                    if (elapsedSec >= 120) {
                        stopRecordingAndPrepare()
                        break
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start recording", e)
            stopRecordingInternal()
            _studioState.update {
                it.copy(recordError = "No se pudo iniciar el micrófono: ${e.localizedMessage ?: "error de audio"}")
            }
        }
    }

    fun stopRecordingAndPrepare() {
        if (!_studioState.value.isRecording) return
        recordingJob?.cancel()
        recordingJob = null
        val recordedFile = recorder.stopRecording()
        _studioState.update { it.copy(isRecording = false) }

        if (recordedFile == null) {
            _studioState.update { it.copy(recordError = "No se guardó la grabación.") }
            return
        }
        viewModelScope.launch {
            val result = audioManager.prepareFromRecordedFile(recordedFile)
            result.fold(
                onSuccess = { prepared ->
                    _studioState.update { it.copy(preparedAudio = prepared, recordError = null) }
                },
                onFailure = { error ->
                    _studioState.update {
                        it.copy(recordError = error.localizedMessage ?: "No se pudo procesar la grabación.")
                    }
                }
            )
        }
    }

    private fun stopRecordingInternal() {
        recordingJob?.cancel()
        recordingJob = null
        recorder.stopAndRelease()
        _studioState.update { it.copy(isRecording = false) }
    }

    // --- AI Transcription Action ---

    fun transcribeReadyAudio(onScoreReady: () -> Unit) {
        val state = _studioState.value
        val audio = state.preparedAudio ?: return
        val instrument = state.selectedInstrument

        viewModelScope.launch {
            _studioState.update {
                it.copy(transcriptionStatus = TranscriptionStatus.InProgress("Escuchando ${instrument.name.lowercase()}…"))
            }
            try {
                val score = transcriptionService.transcribe(
                    audio = audio,
                    instrument = instrument,
                    onStatusUpdate = { status ->
                        _studioState.update {
                            it.copy(transcriptionStatus = TranscriptionStatus.InProgress(status))
                        }
                    }
                )
                val savedScore = repository.save(score)
                synthesizer.stop()
                _viewerState.update {
                    it.copy(
                        score = savedScore,
                        zoomScale = 1.0f,
                        exportState = ExportUiState.Idle
                    )
                }
                _studioState.update {
                    it.copy(transcriptionStatus = TranscriptionStatus.Idle)
                }
                onScoreReady()
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Transcription timed out", e)
                _studioState.update {
                    it.copy(
                        transcriptionStatus = TranscriptionStatus.Error(
                            "El análisis tardó demasiado. Prueba con un audio más breve o vuelve a intentarlo."
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Transcription failed", e)
                _studioState.update {
                    it.copy(
                        transcriptionStatus = TranscriptionStatus.Error(
                            e.localizedMessage ?: "No se pudo transcribir el audio a partitura."
                        )
                    )
                }
            }
        }
    }

    fun dismissTranscriptionError() {
        _studioState.update { it.copy(transcriptionStatus = TranscriptionStatus.Idle) }
    }

    // --- Score Viewer, Playback & Export ---

    fun openScore(score: MusicScore) {
        synthesizer.stop()
        _viewerState.update {
            it.copy(
                score = score,
                zoomScale = 1.0f,
                exportState = ExportUiState.Idle
            )
        }
    }

    fun togglePaperStyle() {
        _viewerState.update {
            val next = if (it.paperStyle == SheetPaperStyle.DARK_STUDIO) {
                SheetPaperStyle.CLASSIC_PAPER
            } else {
                SheetPaperStyle.DARK_STUDIO
            }
            it.copy(paperStyle = next)
        }
    }

    fun adjustZoom(delta: Float) {
        _viewerState.update {
            it.copy(zoomScale = (it.zoomScale + delta).coerceIn(0.75f, 1.85f))
        }
    }

    fun setZoom(scale: Float) {
        _viewerState.update {
            it.copy(zoomScale = scale.coerceIn(0.75f, 1.85f))
        }
    }

    fun togglePlayback() {
        val current = _viewerState.value.score ?: return
        synthesizer.togglePlay(current)
    }

    fun stopPlayback() {
        synthesizer.stop()
    }

    fun cyclePlaybackSpeed() {
        val current = playbackState.value.speedMultiplier
        val next = when {
            current < 0.9f -> 1.0f
            current < 1.15f -> 1.25f
            else -> 0.75f
        }
        synthesizer.setSpeedMultiplier(next)
    }

    fun preparePdfExport(onReady: (ExportedArtifact) -> Unit) {
        val score = _viewerState.value.score ?: return
        viewModelScope.launch {
            _viewerState.update { it.copy(exportState = ExportUiState.Working("Generando PDF A4…")) }
            ScoreExporter.exportToPdf(getApplication(), score).fold(
                onSuccess = { artifact ->
                    _viewerState.update { it.copy(exportState = ExportUiState.Ready(artifact)) }
                    onReady(artifact)
                },
                onFailure = { error ->
                    _viewerState.update {
                        it.copy(exportState = ExportUiState.Error(error.localizedMessage ?: "Error al generar PDF."))
                    }
                }
            )
        }
    }

    fun preparePngExport(onReady: (ExportedArtifact) -> Unit) {
        val score = _viewerState.value.score ?: return
        viewModelScope.launch {
            _viewerState.update { it.copy(exportState = ExportUiState.Working("Generando imagen PNG…")) }
            ScoreExporter.exportToPng(getApplication(), score).fold(
                onSuccess = { artifact ->
                    _viewerState.update { it.copy(exportState = ExportUiState.Ready(artifact)) }
                    onReady(artifact)
                },
                onFailure = { error ->
                    _viewerState.update {
                        it.copy(exportState = ExportUiState.Error(error.localizedMessage ?: "Error al generar imagen."))
                    }
                }
            )
        }
    }

    fun saveArtifactToDestination(artifact: ExportedArtifact, destinationUri: Uri) {
        viewModelScope.launch {
            ScoreExporter.copyArtifactToDestination(getApplication(), artifact, destinationUri).fold(
                onSuccess = {
                    _viewerState.update {
                        it.copy(exportState = ExportUiState.Message("Partitura guardada correctamente."))
                    }
                },
                onFailure = { error ->
                    _viewerState.update {
                        it.copy(exportState = ExportUiState.Error(error.localizedMessage ?: "No se pudo guardar el archivo."))
                    }
                }
            )
        }
    }

    fun clearExportStatus() {
        _viewerState.update { it.copy(exportState = ExportUiState.Idle) }
    }

    // --- Library Actions ---

    fun updateLibraryQuery(query: String) {
        _libraryQuery.value = query
    }

    fun deleteScore(id: Long) {
        viewModelScope.launch {
            if (_viewerState.value.score?.id == id) {
                synthesizer.stop()
                _viewerState.update { it.copy(score = null) }
            }
            repository.delete(id)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopRecordingInternal()
        synthesizer.release()
        lastRecordedFile?.delete()
    }
}
