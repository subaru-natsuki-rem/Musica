package com.example.data.ai

import android.util.Log
import com.example.data.audio.PreparedAudio
import com.example.model.InstrumentSpec
import com.example.model.MusicScore
import com.example.model.ScoreJsonCodec
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "SheetTranscriptionAI"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class SheetMusicTranscriptionService {

    private val scoreSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short musical title in Spanish for the transcribed piece"),
            "clef" to Schema.enumeration(
                values = listOf("treble", "bass", "alto", "grand", "percussion"),
                description = "Standard musical clef for this instrument"
            ),
            "keySignature" to Schema.string(
                description = "Key signature such as C, G, D, A, E, F, Bb, Eb, Am, Em, Dm"
            ),
            "timeSignature" to Schema.string(
                description = "Time signature such as 4/4, 3/4, 6/8, or 2/4"
            ),
            "tempoBpm" to Schema.integer(description = "Estimated tempo in beats per minute (40-220)"),
            "measures" to Schema.array(
                description = "Ordered list of transcribed musical measures (at least 4 measures, up to 32 measures)",
                items = Schema.obj(
                    properties = mapOf(
                        "number" to Schema.integer(description = "1-based measure index"),
                        "events" to Schema.array(
                            description = "Sequential notes, chords, or rests filling this measure",
                            items = Schema.obj(
                                properties = mapOf(
                                    "pitches" to Schema.array(
                                        items = Schema.string(
                                            description = "Scientific pitch notation like C4, F#4, Bb3. Empty array [] means a musical rest."
                                        ),
                                        description = "Simultaneous note pitches (1 for melody, 2-4 for chord, empty [] for rest)"
                                    ),
                                    "duration" to Schema.enumeration(
                                        values = listOf("whole", "half", "quarter", "eighth", "sixteenth"),
                                        description = "Rhythmic note or rest value"
                                    ),
                                    "dotted" to Schema.boolean(description = "True if dotted rhythm"),
                                    "staff" to Schema.enumeration(
                                        values = listOf("treble", "bass"),
                                        description = "Staff assignment (use treble/bass for grand staff instruments)"
                                    )
                                ),
                                optionalProperties = listOf("dotted", "staff")
                            )
                        )
                    )
                )
            )
        )
    )

    private val systemPrompt = content {
        text(
            """
            You are an expert conservatory music transcriber and engraver.
            Listen carefully to the provided audio recording of a musical instrument and transcribe its melody, harmony, and rhythm accurately into standard sheet music JSON.
            Strict rules:
            1. Output ONLY valid JSON matching the response schema—no prose, no lyrics, no tablature.
            2. Respect the instrument's standard clef and playable pitch range.
            3. Ensure note durations within each measure add up consistently to the chosen timeSignature.
            4. Capture distinct phrases, motifs, chords (if polyphonic), and rests faithfully from the audio.
            5. For drum kit / percussion clef, map kick -> F4, snare -> C5, hi-hat/ride -> G5, crash -> A5.
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = scoreSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    suspend fun transcribe(
        audio: PreparedAudio,
        instrument: InstrumentSpec,
        onStatusUpdate: (String) -> Unit
    ): MusicScore {
        val prompt = content {
            inlineData(audio.bytes, audio.mimeType)
            text(
                """
                Transcribe this audio performance specifically for: ${instrument.name}.
                Target clef: ${instrument.defaultClef.id} (${instrument.defaultClef.displayName}).
                Instrument guidance: ${instrument.aiHint}
                Typical range: ${instrument.typicalRange}.
                Title should be in Spanish (concise, e.g. 'Melodía en ${instrument.name}' or the recognized piece title).
                Return accurate musical measures in JSON format only.
                """.trimIndent()
            )
        }

        val rawJson = runWithFallback(
            onFallback = {
                onStatusUpdate("Optimizando análisis con modelo rápido...")
            }
        ) { model ->
            val buffer = StringBuilder()
            var receivedFirstChunk = false
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    if (!receivedFirstChunk) {
                        receivedFirstChunk = true
                        onStatusUpdate("Escribiendo compases en el pentagrama...")
                    }
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("El servicio de transcripción devolvió una respuesta vacía.")
        }

        return ScoreJsonCodec.parseAiTranscriptionJson(
            rawJson = rawJson,
            instrument = instrument,
            sourceLabel = audio.sourceLabel
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        onFallback: () -> Unit,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
            onFallback()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
            onFallback()
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }
}
