package com.example.notation

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.MusicScore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil

data class ExportedArtifact(
    val file: File,
    val contentUri: Uri,
    val mimeType: String,
    val suggestedFileName: String
)

object ScoreExporter {

    private const val PDF_PAGE_WIDTH = 595
    private const val PDF_PAGE_HEIGHT = 842
    private const val PNG_WIDTH = 1240

    suspend fun exportToPdf(context: Context, score: MusicScore): Result<ExportedArtifact> =
        withContext(Dispatchers.IO) {
            runCatching {
                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val safeName = buildSafeSlug(score.title)
                val outFile = File(exportDir, "${safeName}_${System.currentTimeMillis()}.pdf")
                val titleTypeface = runCatching {
                    ResourcesCompat.getFont(context, R.font.playfair_display)
                }.getOrNull() ?: Typeface.SERIF

                val document = PdfDocument()
                try {
                    ScoreCanvasRenderer.renderPagedScoreForPdf(
                        score = score,
                        pageWidthPx = PDF_PAGE_WIDTH.toFloat(),
                        pageHeightPx = PDF_PAGE_HEIGHT.toFloat(),
                        titleTypeface = titleTypeface
                    ) { pageIdx, drawAction ->
                        val pageInfo = PdfDocument.PageInfo.Builder(
                            PDF_PAGE_WIDTH,
                            PDF_PAGE_HEIGHT,
                            pageIdx + 1
                        ).create()
                        val page = document.startPage(pageInfo)
                        drawAction(page.canvas)
                        document.finishPage(page)
                    }

                    FileOutputStream(outFile).use { stream ->
                        document.writeTo(stream)
                    }
                } finally {
                    document.close()
                }

                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile
                )

                ExportedArtifact(
                    file = outFile,
                    contentUri = uri,
                    mimeType = "application/pdf",
                    suggestedFileName = "$safeName.pdf"
                )
            }
        }

    suspend fun exportToPng(context: Context, score: MusicScore): Result<ExportedArtifact> =
        withContext(Dispatchers.IO) {
            runCatching {
                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val safeName = buildSafeSlug(score.title)
                val outFile = File(exportDir, "${safeName}_${System.currentTimeMillis()}.png")
                val titleTypeface = runCatching {
                    ResourcesCompat.getFont(context, R.font.playfair_display)
                }.getOrNull() ?: Typeface.SERIF

                val scale = 1.25f
                val metrics = ScoreCanvasRenderer.measureLayout(
                    score = score,
                    widthPx = PNG_WIDTH.toFloat(),
                    scale = scale
                )
                val heightPx = ceil(metrics.totalHeight).toInt().coerceIn(600, 12000)

                val bitmap = Bitmap.createBitmap(PNG_WIDTH, heightPx, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bitmap)
                    ScoreCanvasRenderer.renderFullScore(
                        canvas = canvas,
                        score = score,
                        widthPx = PNG_WIDTH.toFloat(),
                        style = SheetPaperStyle.CLASSIC_PAPER,
                        scale = scale,
                        titleTypeface = titleTypeface
                    )
                    FileOutputStream(outFile).use { stream ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    }
                } finally {
                    bitmap.recycle()
                }

                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile
                )

                ExportedArtifact(
                    file = outFile,
                    contentUri = uri,
                    mimeType = "image/png",
                    suggestedFileName = "$safeName.png"
                )
            }
        }

    suspend fun copyArtifactToDestination(
        context: Context,
        artifact: ExportedArtifact,
        destinationUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                artifact.file.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: error("No se pudo guardar el archivo en la ubicación seleccionada.")
            Unit
        }
    }

    fun buildShareIntent(artifact: ExportedArtifact, title: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = artifact.mimeType
            putExtra(Intent.EXTRA_STREAM, artifact.contentUri)
            putExtra(Intent.EXTRA_SUBJECT, "Partitura: $title")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Compartir partitura")
    }

    private fun buildSafeSlug(title: String): String {
        val clean = title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(36)
        return clean.ifBlank { "partitura" }
    }
}
