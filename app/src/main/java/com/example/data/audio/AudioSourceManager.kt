package com.example.data.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

private const val TAG = "AudioSourceManager"
const val MAX_INLINE_AUDIO_BYTES = 18 * 1024 * 1024 // Stay safely below 20MB inline limit

data class PreparedAudio(
    val bytes: ByteArray,
    val mimeType: String,
    val displayName: String,
    val durationMs: Long?,
    val sourceLabel: String
)

sealed interface LinkResolveResult {
    data class Ready(val audio: PreparedAudio) : LinkResolveResult
    data class SocialRestricted(
        val platformName: String,
        val reason: String
    ) : LinkResolveResult

    data class Error(val message: String) : LinkResolveResult
}

class AudioSourceManager(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun prepareFromDocumentUri(uri: Uri): Result<PreparedAudio> = withContext(Dispatchers.IO) {
        try {
            val contentResolver = context.contentResolver
            val rawMime = contentResolver.getType(uri).orEmpty().lowercase()
            val fileName = queryDisplayName(uri) ?: "archivo_audio"
            val effectiveMime = inferMimeType(rawMime, fileName)

            val tempInput = File(context.cacheDir, "input_${System.currentTimeMillis()}_${sanitizeFileName(fileName)}")
            contentResolver.openInputStream(uri)?.use { input ->
                tempInput.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(IllegalStateException("No se pudo abrir el archivo seleccionado."))

            try {
                val prepared = normalizeFileToAudioPayload(
                    file = tempInput,
                    mimeType = effectiveMime,
                    displayName = fileName,
                    sourceLabel = "Archivo local"
                )
                Result.success(prepared)
            } finally {
                tempInput.delete()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error preparing audio from URI", e)
            Result.failure(e)
        }
    }

    suspend fun prepareFromRecordedFile(file: File): Result<PreparedAudio> = withContext(Dispatchers.IO) {
        try {
            if (!file.exists() || file.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("La grabación está vacía. Intenta grabar unos segundos."))
            }
            val prepared = normalizeFileToAudioPayload(
                file = file,
                mimeType = "audio/mp4",
                displayName = "Grabación en vivo.m4a",
                sourceLabel = "Micrófono"
            )
            Result.success(prepared)
        } catch (e: Exception) {
            Log.e(TAG, "Error preparing recorded file", e)
            Result.failure(e)
        }
    }

    suspend fun resolveFromUrl(rawUrl: String): LinkResolveResult = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val parsedUri = try {
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
            URI(withScheme)
        } catch (_: Exception) {
            return@withContext LinkResolveResult.Error("El enlace no tiene un formato válido.")
        }

        val host = parsedUri.host?.lowercase().orEmpty()
        if (host.isBlank() || !host.contains('.')) {
            return@withContext LinkResolveResult.Error("Ingresa un enlace completo que comience con https://")
        }

        val detectedSocial = detectSocialPlatform(host)

        try {
            val request = Request.Builder()
                .url(parsedUri.toString())
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext if (detectedSocial != null) {
                        LinkResolveResult.SocialRestricted(
                            platformName = detectedSocial,
                            reason = "$detectedSocial restringe el acceso directo al audio desde enlaces externos (HTTP ${response.code})."
                        )
                    } else {
                        LinkResolveResult.Error("No se pudo acceder al enlace (HTTP ${response.code}).")
                    }
                }

                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val body = response.body
                    ?: return@withContext LinkResolveResult.Error("El enlace no devolvió contenido multimedia.")

                if (contentType.startsWith("audio/") || contentType.startsWith("video/") ||
                    contentType.contains("octet-stream")
                ) {
                    val mime = cleanMime(contentType, parsedUri.path.orEmpty())
                    val downloaded = downloadResponseToAudio(
                        bytes = readUpToLimit(body.byteStream(), MAX_INLINE_AUDIO_BYTES + 1),
                        mimeType = mime,
                        displayName = parsedUri.path?.substringAfterLast('/')?.ifBlank { "audio_enlace" } ?: "audio_enlace",
                        sourceLabel = detectedSocial ?: "Enlace directo"
                    )
                    return@withContext downloaded
                }

                if (contentType.contains("text/html") || contentType.contains("application/xhtml")) {
                    val htmlBytes = readUpToLimit(body.byteStream(), 512 * 1024)
                    val html = htmlBytes.toString(Charsets.UTF_8)
                    val extractedMediaUrl = extractDirectMediaMetaUrl(html)

                    if (extractedMediaUrl != null) {
                        val mediaResult = fetchDirectMediaUrl(
                            mediaUrl = extractedMediaUrl,
                            sourceLabel = detectedSocial ?: "Enlace web"
                        )
                        if (mediaResult is LinkResolveResult.Ready) {
                            return@withContext mediaResult
                        }
                    }

                    val platform = detectedSocial ?: host.removePrefix("www.")
                    return@withContext LinkResolveResult.SocialRestricted(
                        platformName = platform,
                        reason = "$platform protege el audio de sus publicaciones contra descargas automáticas sin sesión."
                    )
                }

                LinkResolveResult.Error("El enlace no apunta a un archivo de audio o video compatible.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching URL", e)
            if (detectedSocial != null) {
                LinkResolveResult.SocialRestricted(
                    platformName = detectedSocial,
                    reason = "No fue posible extraer el audio directamente desde $detectedSocial."
                )
            } else {
                LinkResolveResult.Error("No se pudo descargar el enlace: ${e.localizedMessage ?: "error de red"}")
            }
        }
    }

    private fun fetchDirectMediaUrl(mediaUrl: String, sourceLabel: String): LinkResolveResult {
        return try {
            val req = Request.Builder()
                .url(mediaUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return LinkResolveResult.Error("No se pudo descargar el audio.")
                val ct = resp.header("Content-Type").orEmpty().lowercase()
                if (!ct.startsWith("audio/") && !ct.startsWith("video/")) {
                    return LinkResolveResult.Error("El recurso multimedia no es audio directo.")
                }
                val stream = resp.body?.byteStream() ?: return LinkResolveResult.Error("Contenido vacío.")
                downloadResponseToAudio(
                    bytes = readUpToLimit(stream, MAX_INLINE_AUDIO_BYTES + 1),
                    mimeType = cleanMime(ct, mediaUrl),
                    displayName = "Audio de $sourceLabel",
                    sourceLabel = sourceLabel
                )
            }
        } catch (_: Exception) {
            LinkResolveResult.Error("Error al recuperar el archivo de audio.")
        }
    }

    private fun downloadResponseToAudio(
        bytes: ByteArray,
        mimeType: String,
        displayName: String,
        sourceLabel: String
    ): LinkResolveResult {
        if (bytes.isEmpty()) {
            return LinkResolveResult.Error("El archivo descargado está vacío.")
        }
        val tempFile = File(context.cacheDir, "url_media_${System.currentTimeMillis()}.tmp")
        return try {
            tempFile.writeBytes(bytes)
            val prepared = normalizeFileToAudioPayload(
                file = tempFile,
                mimeType = mimeType,
                displayName = displayName,
                sourceLabel = sourceLabel
            )
            LinkResolveResult.Ready(prepared)
        } catch (e: Exception) {
            LinkResolveResult.Error(e.localizedMessage ?: "No se pudo procesar el audio del enlace.")
        } finally {
            tempFile.delete()
        }
    }

    private fun normalizeFileToAudioPayload(
        file: File,
        mimeType: String,
        displayName: String,
        sourceLabel: String
    ): PreparedAudio {
        var targetFile = file
        var targetMime = mimeType
        var extractedTemp: File? = null

        if (mimeType.startsWith("video/")) {
            val extracted = extractAudioTrackFromVideo(file)
            if (extracted != null && extracted.exists() && extracted.length() > 0L) {
                extractedTemp = extracted
                targetFile = extracted
                targetMime = "audio/mp4"
            }
        }

        try {
            if (targetFile.length() > MAX_INLINE_AUDIO_BYTES) {
                throw IllegalArgumentException(
                    "El audio supera el límite de 18 MB. Recorta el fragmento o graba un segmento más corto (hasta ~2 minutos)."
                )
            }

            val durationMs = extractDurationMs(targetFile)
            val bytes = targetFile.readBytes()
            val geminiMime = mapToGeminiSupportedMime(targetMime, displayName)

            return PreparedAudio(
                bytes = bytes,
                mimeType = geminiMime,
                displayName = displayName,
                durationMs = durationMs,
                sourceLabel = sourceLabel
            )
        } finally {
            extractedTemp?.delete()
        }
    }

    private fun extractAudioTrackFromVideo(videoFile: File): File? {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        val outFile = File(context.cacheDir, "extracted_audio_${System.currentTimeMillis()}.m4a")
        return try {
            extractor.setDataSource(videoFile.absolutePath)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) {
                return null
            }
            extractor.selectTrack(audioTrackIndex)
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxerTrackIndex = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(512 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = extractor.sampleTime
                bufferInfo.flags = extractor.sampleFlags
                muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                extractor.advance()
            }
            outFile
        } catch (e: Exception) {
            Log.w(TAG, "Audio track extraction failed, falling back to raw file", e)
            outFile.delete()
            null
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun extractDurationMs(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }

    private fun readUpToLimit(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("El archivo del enlace supera el límite de 18 MB.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun extractDirectMediaMetaUrl(html: String): String? {
        val patterns = listOf(
            Regex("""property=["']og:audio(?::secure_url)?["'][^>]*content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""content=["']([^"']+)["'][^>]*property=["']og:audio(?::secure_url)?["']""", RegexOption.IGNORE_CASE),
            Regex("""property=["']og:video(?::secure_url)?["'][^>]*content=["']([^"']+\.(?:mp4|m4a|mp3|webm)[^"']*)["']""", RegexOption.IGNORE_CASE)
        )
        for (regex in patterns) {
            val found = regex.find(html)?.groupValues?.getOrNull(1)?.replace("&amp;", "&")
            if (!found.isNullOrBlank() && (found.startsWith("http://") || found.startsWith("https://"))) {
                return found
            }
        }
        return null
    }

    private fun detectSocialPlatform(host: String): String? = when {
        "instagram.com" in host || "instagr.am" in host -> "Instagram"
        "tiktok.com" in host -> "TikTok"
        "youtube.com" in host || "youtu.be" in host -> "YouTube"
        "facebook.com" in host || "fb.watch" in host -> "Facebook"
        "x.com" in host || "twitter.com" in host -> "X / Twitter"
        "soundcloud.com" in host -> "SoundCloud"
        "spotify.com" in host -> "Spotify"
        else -> null
    }

    private fun inferMimeType(rawMime: String, fileName: String): String {
        if (rawMime.startsWith("audio/") || rawMime.startsWith("video/")) {
            return rawMime.substringBefore(';').trim()
        }
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg", "oga" -> "audio/ogg"
            "flac" -> "audio/flac"
            "mp4", "m4v" -> "video/mp4"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            else -> "audio/mpeg"
        }
    }

    private fun cleanMime(contentType: String, path: String): String {
        val base = contentType.substringBefore(';').trim()
        return if (base == "application/octet-stream" || base.isBlank()) {
            inferMimeType("", path)
        } else {
            base
        }
    }

    private fun mapToGeminiSupportedMime(mime: String, fileName: String): String {
        return when (mime.lowercase()) {
            "audio/mpeg", "audio/mp3" -> "audio/mp3"
            "audio/wav", "audio/x-wav", "audio/wave" -> "audio/wav"
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> "audio/mp4"
            "audio/aac", "audio/x-aac" -> "audio/aac"
            "audio/ogg", "audio/opus" -> "audio/ogg"
            "audio/flac", "audio/x-flac" -> "audio/flac"
            "video/mp4", "video/webm", "video/quicktime" -> mime.lowercase()
            else -> if (fileName.endsWith(".wav", true)) "audio/wav" else "audio/mp4"
        }
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(48)
}

class StudioAudioRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    fun startRecording(): File {
        stopAndRelease()
        val file = File(context.cacheDir, "studio_rec_${System.currentTimeMillis()}.m4a")
        val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mediaRecorder.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioSamplingRate(44100)
            setAudioEncodingBitRate(96000)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = mediaRecorder
        outputFile = file
        return file
    }

    fun readNormalizedAmplitude(): Float {
        val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        return (amp / 22000f).coerceIn(0.05f, 1f)
    }

    fun stopRecording(): File? {
        val file = outputFile
        runCatching { recorder?.stop() }
        stopAndRelease()
        return file
    }

    fun stopAndRelease() {
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
    }
}
