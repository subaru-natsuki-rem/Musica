package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.model.InstrumentCatalog
import com.example.model.MusicScore
import com.example.model.ScoreEvent
import com.example.model.TimbreProfile
import com.example.notation.PitchMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class PlaybackState(
    val isPlaying: Boolean = false,
    val activeMeasureIndex: Int = -1,
    val activeEventIndex: Int = -1,
    val speedMultiplier: Float = 1.0f,
    val progress: Float = 0f
)

class ScoreSynthesizerPlayer {

    private val sampleRate = 44100
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var playbackJob: Job? = null
    private var audioTrack: AudioTrack? = null

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    fun setSpeedMultiplier(speed: Float) {
        _state.value = _state.value.copy(speedMultiplier = speed.coerceIn(0.5f, 1.5f))
    }

    fun togglePlay(score: MusicScore) {
        if (_state.value.isPlaying) {
            stop()
        } else {
            play(score)
        }
    }

    fun play(score: MusicScore) {
        stop()
        val instrument = InstrumentCatalog.findById(score.instrumentId)
        val totalEvents = score.measures.sumOf { it.events.size }.coerceAtLeast(1)

        playbackJob = scope.launch {
            val minBufferBytes = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(sampleRate / 5)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minBufferBytes * 2)
                .build()

            audioTrack = track
            track.play()
            _state.value = _state.value.copy(isPlaying = true)

            var playedEvents = 0
            try {
                for ((measureIdx, measure) in score.measures.withIndex()) {
                    for ((eventIdx, event) in measure.events.withIndex()) {
                        if (!isActive) break

                        _state.value = _state.value.copy(
                            isPlaying = true,
                            activeMeasureIndex = measureIdx,
                            activeEventIndex = eventIdx,
                            progress = playedEvents.toFloat() / totalEvents.toFloat()
                        )

                        val effectiveBpm = (score.tempoBpm * _state.value.speedMultiplier).coerceIn(30f, 280f)
                        val secondsPerBeat = 60.0 / effectiveBpm
                        val eventSeconds = (event.duration.effectiveBeats(event.dotted) * secondsPerBeat)
                            .coerceIn(0.08, 4.5)

                        val pcm = synthesizeEventPcm(
                            event = event,
                            durationSeconds = eventSeconds,
                            timbre = instrument.timbre
                        )

                        // Write in small chunks so stop/cancel responds swiftly
                        val chunkSize = 2048
                        var offset = 0
                        while (offset < pcm.size && isActive) {
                            val toWrite = min(chunkSize, pcm.size - offset)
                            track.write(pcm, offset, toWrite)
                            offset += toWrite
                        }
                        playedEvents++
                    }
                    if (!isActive) break
                }
            } finally {
                runCatching {
                    track.pause()
                    track.flush()
                    track.release()
                }
                if (audioTrack === track) {
                    audioTrack = null
                }
                _state.value = _state.value.copy(
                    isPlaying = false,
                    activeMeasureIndex = -1,
                    activeEventIndex = -1,
                    progress = 0f
                )
            }
        }
    }

    fun stop() {
        playbackJob?.cancel()
        playbackJob = null
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
        _state.value = _state.value.copy(
            isPlaying = false,
            activeMeasureIndex = -1,
            activeEventIndex = -1,
            progress = 0f
        )
    }

    fun release() {
        stop()
        scope.cancel()
    }

    private fun synthesizeEventPcm(
        event: ScoreEvent,
        durationSeconds: Double,
        timbre: TimbreProfile
    ): ShortArray {
        val sampleCount = (durationSeconds * sampleRate).toInt().coerceAtLeast(1)
        val buffer = ShortArray(sampleCount)

        if (event.isRest) {
            return buffer // Silence
        }

        val parsed = event.pitches.mapNotNull { PitchMath.parse(it) }
        if (parsed.isEmpty()) return buffer

        if (timbre == TimbreProfile.PERCUSSION) {
            return synthesizePercussion(parsed.map { it.midiNote }, sampleCount)
        }

        val frequencies = parsed.map { it.frequencyHz }
        val voiceScale = 0.62 / kotlin.math.sqrt(frequencies.size.toDouble())
        val twoPi = 2.0 * PI

        for (i in 0 until sampleCount) {
            val t = i.toDouble() / sampleRate
            val env = envelope(t, durationSeconds, timbre)
            var sample = 0.0

            for (freq in frequencies) {
                sample += harmonicWave(twoPi * freq * t, timbre)
            }

            val finalSample = (sample * voiceScale * env).coerceIn(-0.98, 0.98)
            buffer[i] = (finalSample * Short.MAX_VALUE).toInt().toShort()
        }

        return buffer
    }

    private fun harmonicWave(phase: Double, timbre: TimbreProfile): Double = when (timbre) {
        TimbreProfile.PIANO ->
            sin(phase) * 0.62 + sin(2.0 * phase) * 0.24 + sin(3.0 * phase) * 0.10 + sin(4.0 * phase) * 0.04

        TimbreProfile.ELECTRIC_KEYS ->
            sin(phase) * 0.70 + sin(2.0 * phase) * 0.18 + sin(3.0 * phase) * 0.08 + sin(5.0 * phase) * 0.04

        TimbreProfile.PLUCKED ->
            sin(phase) * 0.54 + sin(2.0 * phase) * 0.26 + sin(3.0 * phase) * 0.13 + sin(4.0 * phase) * 0.07

        TimbreProfile.BASS_PLUCK ->
            sin(phase) * 0.74 + sin(2.0 * phase) * 0.20 + sin(3.0 * phase) * 0.06

        TimbreProfile.BOWED ->
            sin(phase) * 0.50 + sin(2.0 * phase) * 0.25 + sin(3.0 * phase) * 0.15 + sin(4.0 * phase) * 0.10

        TimbreProfile.WOODWIND ->
            sin(phase) * 0.76 + sin(3.0 * phase) * 0.18 + sin(5.0 * phase) * 0.06

        TimbreProfile.BRASS ->
            sin(phase) * 0.45 + sin(2.0 * phase) * 0.28 + sin(3.0 * phase) * 0.17 + sin(4.0 * phase) * 0.10

        TimbreProfile.MALLET ->
            sin(phase) * 0.80 + sin(4.0 * phase) * 0.16 + sin(9.0 * phase) * 0.04

        TimbreProfile.PERCUSSION -> sin(phase)
    }

    private fun envelope(t: Double, duration: Double, timbre: TimbreProfile): Double {
        val attack = when (timbre) {
            TimbreProfile.BOWED -> 0.065
            TimbreProfile.WOODWIND, TimbreProfile.BRASS -> 0.035
            else -> 0.008
        }
        val release = min(0.06, duration * 0.22)

        val attackGain = if (t < attack) t / attack else 1.0
        val releaseGain = if (t > duration - release) {
            ((duration - t) / release).coerceIn(0.0, 1.0)
        } else {
            1.0
        }

        val decay = when (timbre) {
            TimbreProfile.PLUCKED, TimbreProfile.MALLET -> exp(-3.4 * t)
            TimbreProfile.PIANO -> exp(-1.8 * t)
            TimbreProfile.BASS_PLUCK -> exp(-2.4 * t)
            else -> 1.0
        }
        return (attackGain * releaseGain * decay).coerceIn(0.0, 1.0)
    }

    private fun synthesizePercussion(midiNotes: List<Int>, sampleCount: Int): ShortArray {
        val buffer = ShortArray(sampleCount)
        val rng = Random(42)
        for (i in 0 until sampleCount) {
            val t = i.toDouble() / sampleRate
            var mix = 0.0
            for (midi in midiNotes) {
                mix += when {
                    midi <= 65 -> {
                        // Kick drum pitch drop
                        val freq = 135.0 * exp(-18.0 * t) + 48.0
                        sin(2.0 * PI * freq * t) * exp(-12.0 * t) * 0.85
                    }
                    midi in 66..74 -> {
                        // Snare tone + noise burst
                        val noise = (rng.nextDouble() * 2.0 - 1.0) * exp(-16.0 * t) * 0.55
                        val body = sin(2.0 * PI * 195.0 * t) * exp(-18.0 * t) * 0.35
                        noise + body
                    }
                    else -> {
                        // Hi-hat / cymbal bright burst
                        (rng.nextDouble() * 2.0 - 1.0) * exp(-26.0 * t) * 0.45
                    }
                }
            }
            val clamped = (mix / kotlin.math.sqrt(midiNotes.size.toDouble())).coerceIn(-0.98, 0.98)
            buffer[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
        }
        return buffer
    }
}
