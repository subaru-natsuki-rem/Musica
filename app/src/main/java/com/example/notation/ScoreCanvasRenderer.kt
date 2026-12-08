package com.example.notation

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.example.model.ClefType
import com.example.model.MusicScore
import com.example.model.NoteDuration
import com.example.model.ScoreEvent
import com.example.model.ScoreMeasure
import com.example.model.ScoreStaff
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class SheetPaperStyle {
    DARK_STUDIO,
    CLASSIC_PAPER,
    PRINT_WHITE
}

data class ScoreRenderPalette(
    val background: Int,
    val staffLine: Int,
    val inkPrimary: Int,
    val inkSecondary: Int,
    val activeHighlightFill: Int,
    val activeHighlightInk: Int
) {
    companion object {
        fun forStyle(style: SheetPaperStyle): ScoreRenderPalette = when (style) {
            SheetPaperStyle.DARK_STUDIO -> ScoreRenderPalette(
                background = Color.parseColor("#17191D"),
                staffLine = Color.parseColor("#545B68"),
                inkPrimary = Color.parseColor("#F4EFE6"),
                inkSecondary = Color.parseColor("#A7AEBC"),
                activeHighlightFill = Color.parseColor("#38E8A849"),
                activeHighlightInk = Color.parseColor("#E8A849")
            )

            SheetPaperStyle.CLASSIC_PAPER -> ScoreRenderPalette(
                background = Color.parseColor("#FAF6EE"),
                staffLine = Color.parseColor("#8A8175"),
                inkPrimary = Color.parseColor("#181715"),
                inkSecondary = Color.parseColor("#5A5349"),
                activeHighlightFill = Color.parseColor("#45E8A849"),
                activeHighlightInk = Color.parseColor("#B86E14")
            )

            SheetPaperStyle.PRINT_WHITE -> ScoreRenderPalette(
                background = Color.WHITE,
                staffLine = Color.parseColor("#6E6E6E"),
                inkPrimary = Color.parseColor("#121212"),
                inkSecondary = Color.parseColor("#4A4A4A"),
                activeHighlightFill = Color.TRANSPARENT,
                activeHighlightInk = Color.parseColor("#121212")
            )
        }
    }
}

data class ScoreLayoutMetrics(
    val totalHeight: Float,
    val systems: List<List<IndexedMeasure>>,
    val systemHeight: Float,
    val headerHeight: Float,
    val staffLineSpacing: Float
)

data class IndexedMeasure(
    val index: Int,
    val measure: ScoreMeasure
)

object ScoreCanvasRenderer {

    private const val MARGIN_HORIZONTAL = 44f
    private const val MARGIN_TOP = 36f
    private const val MARGIN_BOTTOM = 48f
    private const val HEADER_HEIGHT = 112f

    fun measureLayout(
        score: MusicScore,
        widthPx: Float,
        scale: Float = 1f
    ): ScoreLayoutMetrics {
        val safeWidth = widthPx.coerceAtLeast(320f)
        val lineSpacing = 12.5f * scale
        val isGrand = score.clef == ClefType.GRAND

        val usableWidth = safeWidth - (MARGIN_HORIZONTAL * 2f)
        val measuresPerSystem = when {
            usableWidth >= 920f -> 4
            usableWidth >= 620f -> 3
            else -> 2
        }

        val indexed = score.measures.mapIndexed { idx, m -> IndexedMeasure(idx, m) }
        val systems = indexed.chunked(measuresPerSystem)

        val singleStaffHeight = lineSpacing * 4f
        val systemHeight = if (isGrand) {
            singleStaffHeight * 2f + lineSpacing * 5.5f + lineSpacing * 7.5f
        } else {
            singleStaffHeight + lineSpacing * 8.2f
        }

        val headerHeight = HEADER_HEIGHT * scale
        val totalHeight = MARGIN_TOP + headerHeight + (systems.size * systemHeight) + MARGIN_BOTTOM

        return ScoreLayoutMetrics(
            totalHeight = totalHeight,
            systems = systems,
            systemHeight = systemHeight,
            headerHeight = headerHeight,
            staffLineSpacing = lineSpacing
        )
    }

    fun renderFullScore(
        canvas: Canvas,
        score: MusicScore,
        widthPx: Float,
        style: SheetPaperStyle,
        scale: Float = 1f,
        activeMeasureIndex: Int = -1,
        activeEventIndex: Int = -1,
        titleTypeface: Typeface? = null
    ) {
        val layout = measureLayout(score, widthPx, scale)
        val palette = ScoreRenderPalette.forStyle(style)

        canvas.drawColor(palette.background)

        drawHeader(
            canvas = canvas,
            score = score,
            widthPx = widthPx,
            topY = MARGIN_TOP,
            scale = scale,
            palette = palette,
            titleTypeface = titleTypeface
        )

        var currentY = MARGIN_TOP + layout.headerHeight
        layout.systems.forEachIndexed { sysIdx, systemMeasures ->
            drawSystem(
                canvas = canvas,
                score = score,
                systemMeasures = systemMeasures,
                isFirstSystem = sysIdx == 0,
                isLastSystem = sysIdx == layout.systems.lastIndex,
                startX = MARGIN_HORIZONTAL,
                endX = widthPx - MARGIN_HORIZONTAL,
                systemTopY = currentY,
                lineSpacing = layout.staffLineSpacing,
                palette = palette,
                activeMeasureIndex = activeMeasureIndex,
                activeEventIndex = activeEventIndex
            )
            currentY += layout.systemHeight
        }
    }

    fun renderPagedScoreForPdf(
        score: MusicScore,
        pageWidthPx: Float,
        pageHeightPx: Float,
        titleTypeface: Typeface? = null,
        onPageReady: (pageIndex: Int, drawAction: (Canvas) -> Unit) -> Unit
    ) {
        val scale = 0.88f
        val layout = measureLayout(score, pageWidthPx, scale)
        val palette = ScoreRenderPalette.forStyle(SheetPaperStyle.PRINT_WHITE)

        val firstPageSystems = max(
            1,
            ((pageHeightPx - MARGIN_TOP - layout.headerHeight - MARGIN_BOTTOM) / layout.systemHeight).toInt()
        )
        val otherPageSystems = max(
            1,
            ((pageHeightPx - MARGIN_TOP - MARGIN_BOTTOM) / layout.systemHeight).toInt()
        )

        val pages = mutableListOf<Pair<Boolean, List<Pair<Int, List<IndexedMeasure>>>>>()
        val indexedSystems = layout.systems.mapIndexed { idx, list -> idx to list }

        if (indexedSystems.isNotEmpty()) {
            pages.add(true to indexedSystems.take(firstPageSystems))
            var cursor = firstPageSystems
            while (cursor < indexedSystems.size) {
                pages.add(false to indexedSystems.subList(cursor, min(cursor + otherPageSystems, indexedSystems.size)))
                cursor += otherPageSystems
            }
        }

        pages.forEachIndexed { pageIdx, (hasHeader, pageSystems) ->
            onPageReady(pageIdx) { canvas ->
                canvas.drawColor(palette.background)
                var y = MARGIN_TOP
                if (hasHeader) {
                    drawHeader(
                        canvas = canvas,
                        score = score,
                        widthPx = pageWidthPx,
                        topY = y,
                        scale = scale,
                        palette = palette,
                        titleTypeface = titleTypeface
                    )
                    y += layout.headerHeight
                }
                pageSystems.forEach { (sysIdx, sysMeasures) ->
                    drawSystem(
                        canvas = canvas,
                        score = score,
                        systemMeasures = sysMeasures,
                        isFirstSystem = sysIdx == 0,
                        isLastSystem = sysIdx == layout.systems.lastIndex,
                        startX = MARGIN_HORIZONTAL,
                        endX = pageWidthPx - MARGIN_HORIZONTAL,
                        systemTopY = y,
                        lineSpacing = layout.staffLineSpacing,
                        palette = palette,
                        activeMeasureIndex = -1,
                        activeEventIndex = -1
                    )
                    y += layout.systemHeight
                }

                // Subtle footer page number
                val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.inkSecondary
                    textSize = 11f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText(
                    "${score.title}  •  ${pageIdx + 1} / ${pages.size}",
                    pageWidthPx / 2f,
                    pageHeightPx - 20f,
                    footerPaint
                )
            }
        }
    }

    private fun drawHeader(
        canvas: Canvas,
        score: MusicScore,
        widthPx: Float,
        topY: Float,
        scale: Float,
        palette: ScoreRenderPalette,
        titleTypeface: Typeface?
    ) {
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkPrimary
            textSize = 26f * scale
            textAlign = Paint.Align.CENTER
            typeface = titleTypeface ?: Typeface.SERIF
            isFakeBoldText = true
        }
        canvas.drawText(score.title, widthPx / 2f, topY + 30f * scale, titlePaint)

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkSecondary
            textSize = 13f * scale
            textAlign = Paint.Align.CENTER
            typeface = Typeface.SANS_SERIF
        }
        val subtitle = "${score.instrumentName}  •  ${score.clef.displayName}  •  Tonalidad ${score.keySignature}"
        canvas.drawText(subtitle, widthPx / 2f, topY + 54f * scale, metaPaint)

        // Tempo marking aligned left above first system
        val tempoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkPrimary
            textSize = 13.5f * scale
            textAlign = Paint.Align.LEFT
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText("♩ = ${score.tempoBpm}", MARGIN_HORIZONTAL, topY + 86f * scale, tempoPaint)
    }

    private fun drawSystem(
        canvas: Canvas,
        score: MusicScore,
        systemMeasures: List<IndexedMeasure>,
        isFirstSystem: Boolean,
        isLastSystem: Boolean,
        startX: Float,
        endX: Float,
        systemTopY: Float,
        lineSpacing: Float,
        palette: ScoreRenderPalette,
        activeMeasureIndex: Int,
        activeEventIndex: Int
    ) {
        val isGrand = score.clef == ClefType.GRAND
        val trebleTopY = systemTopY + lineSpacing * 2.2f
        val singleStaffHeight = lineSpacing * 4f
        val bassTopY = trebleTopY + singleStaffHeight + lineSpacing * 4.2f

        val staffPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.staffLine
            strokeWidth = max(1.1f, lineSpacing * 0.095f)
            style = Paint.Style.STROKE
        }
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkPrimary
            strokeWidth = max(1.4f, lineSpacing * 0.12f)
            style = Paint.Style.STROKE
        }

        // Draw 5 staff lines
        drawFiveLines(canvas, startX, endX, trebleTopY, lineSpacing, staffPaint)
        if (isGrand) {
            drawFiveLines(canvas, startX, endX, bassTopY, lineSpacing, staffPaint)
            // Left connecting vertical line + grand staff curly brace
            canvas.drawLine(startX, trebleTopY, startX, bassTopY + singleStaffHeight, barPaint)
            drawGrandStaffBrace(canvas, startX - lineSpacing * 0.5f, trebleTopY, bassTopY + singleStaffHeight, lineSpacing, palette.inkPrimary)
        } else {
            canvas.drawLine(startX, trebleTopY, startX, trebleTopY + singleStaffHeight, barPaint)
        }

        // Subtle system measure number
        val firstMeasureNum = systemMeasures.firstOrNull()?.measure?.number ?: 1
        val measureNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkSecondary
            textSize = lineSpacing * 0.9f
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(firstMeasureNum.toString(), startX + 2f, trebleTopY - lineSpacing * 0.8f, measureNumPaint)

        // Draw Clef(s)
        var cursorX = startX + lineSpacing * 1.0f
        if (isGrand) {
            drawClef(canvas, ClefType.TREBLE, cursorX, trebleTopY, lineSpacing, palette.inkPrimary)
            drawClef(canvas, ClefType.BASS, cursorX, bassTopY, lineSpacing, palette.inkPrimary)
        } else {
            drawClef(canvas, score.clef, cursorX, trebleTopY, lineSpacing, palette.inkPrimary)
        }
        cursorX += lineSpacing * 3.1f

        // Draw Key Signature
        val accCount = PitchMath.keySignatureAccidentals(score.keySignature)
        if (accCount != 0 && score.clef != ClefType.PERCUSSION) {
            val symbol = if (accCount > 0) "♯" else "♭"
            if (isGrand) {
                drawKeySignature(canvas, ClefType.TREBLE, accCount, symbol, cursorX, trebleTopY, lineSpacing, palette.inkPrimary)
                drawKeySignature(canvas, ClefType.BASS, accCount, symbol, cursorX, bassTopY, lineSpacing, palette.inkPrimary)
            } else {
                drawKeySignature(canvas, score.clef, accCount, symbol, cursorX, trebleTopY, lineSpacing, palette.inkPrimary)
            }
            cursorX += abs(accCount) * lineSpacing * 0.85f + lineSpacing * 0.6f
        }

        // Draw Time Signature on system 1
        if (isFirstSystem) {
            drawTimeSignature(canvas, score.timeSignature, cursorX, trebleTopY, lineSpacing, palette.inkPrimary)
            if (isGrand) {
                drawTimeSignature(canvas, score.timeSignature, cursorX, bassTopY, lineSpacing, palette.inkPrimary)
            }
            cursorX += lineSpacing * 2.2f
        } else {
            cursorX += lineSpacing * 0.6f
        }

        // Layout measures evenly across remaining width
        val remainingWidth = (endX - cursorX).coerceAtLeast(80f)
        val measureWidth = remainingWidth / systemMeasures.size.coerceAtLeast(1)
        val keyAccMap = PitchMath.keySignatureAccidentalMap(score.keySignature)

        systemMeasures.forEachIndexed { localIdx, indexedMeasure ->
            val mStartX = cursorX + localIdx * measureWidth
            val mEndX = mStartX + measureWidth
            val isMeasureActive = indexedMeasure.index == activeMeasureIndex

            drawMeasureEvents(
                canvas = canvas,
                measure = indexedMeasure.measure,
                scoreClef = score.clef,
                keyAccMap = keyAccMap,
                startX = mStartX,
                endX = mEndX,
                trebleTopY = trebleTopY,
                bassTopY = bassTopY,
                lineSpacing = lineSpacing,
                palette = palette,
                activeEventIndex = if (isMeasureActive) activeEventIndex else -1
            )

            // Draw measure barline
            val bottomBarY = if (isGrand) bassTopY + singleStaffHeight else trebleTopY + singleStaffHeight
            val isVeryLastMeasure = isLastSystem && localIdx == systemMeasures.lastIndex
            if (isVeryLastMeasure) {
                // Double final barline
                val thinX = mEndX - lineSpacing * 0.5f
                canvas.drawLine(thinX, trebleTopY, thinX, bottomBarY, barPaint)
                val thickPaint = Paint(barPaint).apply {
                    strokeWidth = max(3.2f, lineSpacing * 0.34f)
                }
                canvas.drawLine(mEndX, trebleTopY, mEndX, bottomBarY, thickPaint)
            } else {
                canvas.drawLine(mEndX, trebleTopY, mEndX, bottomBarY, barPaint)
            }
        }
    }

    private fun drawMeasureEvents(
        canvas: Canvas,
        measure: ScoreMeasure,
        scoreClef: ClefType,
        keyAccMap: Map<Char, Int>,
        startX: Float,
        endX: Float,
        trebleTopY: Float,
        bassTopY: Float,
        lineSpacing: Float,
        palette: ScoreRenderPalette,
        activeEventIndex: Int
    ) {
        val events = measure.events
        if (events.isEmpty()) return

        val padLeft = lineSpacing * 1.1f
        val padRight = lineSpacing * 1.0f
        val innerWidth = (endX - startX - padLeft - padRight).coerceAtLeast(24f)

        val weights = events.map { max(0.55, it.duration.effectiveBeats(it.dotted)) }
        val totalWeight = weights.sum().coerceAtLeast(1.0)

        var offsetWeight = 0.0
        val isGrand = scoreClef == ClefType.GRAND

        events.forEachIndexed { eventIdx, event ->
            val centerRatio = (offsetWeight + weights[eventIdx] * 0.42) / totalWeight
            val x = startX + padLeft + (innerWidth * centerRatio).toFloat()
            offsetWeight += weights[eventIdx]

            val useBassStaff = isGrand && (event.staff == ScoreStaff.BASS || isBassRegisterEvent(event))
            val targetClef = when {
                isGrand -> if (useBassStaff) ClefType.BASS else ClefType.TREBLE
                else -> scoreClef
            }
            val targetTopY = if (useBassStaff) bassTopY else trebleTopY
            val isActive = eventIdx == activeEventIndex

            if (isActive && palette.activeHighlightFill != Color.TRANSPARENT) {
                val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.activeHighlightFill
                    style = Paint.Style.FILL
                }
                val hlTop = targetTopY - lineSpacing * 1.4f
                val hlBottom = targetTopY + lineSpacing * 5.4f
                val rect = RectF(x - lineSpacing * 1.15f, hlTop, x + lineSpacing * 1.15f, hlBottom)
                canvas.drawRoundRect(rect, lineSpacing * 0.5f, lineSpacing * 0.5f, highlightPaint)
            }

            val inkColor = if (isActive) palette.activeHighlightInk else palette.inkPrimary

            if (event.isRest) {
                drawRest(canvas, event.duration, event.dotted, x, targetTopY, lineSpacing, inkColor)
            } else {
                drawChordOrNote(
                    canvas = canvas,
                    event = event,
                    clef = targetClef,
                    keyAccMap = keyAccMap,
                    x = x,
                    staffTopY = targetTopY,
                    lineSpacing = lineSpacing,
                    inkColor = inkColor,
                    staffLineColor = palette.staffLine
                )
            }
        }
    }

    private fun isBassRegisterEvent(event: ScoreEvent): Boolean {
        if (event.staff == ScoreStaff.BASS) return true
        val parsed = event.pitches.mapNotNull { PitchMath.parse(it) }
        if (parsed.isEmpty()) return false
        return parsed.all { it.midiNote < 58 } // Below Bb3 defaults cleanly to bass staff in grand staff
    }

    private fun drawChordOrNote(
        canvas: Canvas,
        event: ScoreEvent,
        clef: ClefType,
        keyAccMap: Map<Char, Int>,
        x: Float,
        staffTopY: Float,
        lineSpacing: Float,
        inkColor: Int,
        staffLineColor: Int
    ) {
        val parsedNotes = event.pitches.mapNotNull { PitchMath.parse(it) }
        if (parsedNotes.isEmpty()) {
            drawRest(canvas, event.duration, event.dotted, x, staffTopY, lineSpacing, inkColor)
            return
        }

        val steps = parsedNotes.map { it to PitchMath.staffStepFromBottomLine(it, clef).coerceIn(-6, 14) }
            .sortedBy { it.second }

        val bottomLineY = staffTopY + lineSpacing * 4f
        val halfSpace = lineSpacing / 2f

        val isHollow = event.duration == NoteDuration.WHOLE || event.duration == NoteDuration.HALF
        val hasStem = event.duration != NoteDuration.WHOLE
        val avgStep = steps.map { it.second }.average()
        val stemUp = avgStep < 4.0 // Below middle line -> stem up

        val rx = lineSpacing * 0.56f
        val ry = lineSpacing * 0.42f

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = max(1.5f, lineSpacing * 0.14f)
            strokeCap = Paint.Cap.ROUND
        }
        val ledgerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = staffLineColor
            style = Paint.Style.STROKE
            strokeWidth = max(1.2f, lineSpacing * 0.105f)
        }

        // Draw ledger lines first
        val minStep = steps.minOf { it.second }
        val maxStep = steps.maxOf { it.second }
        if (minStep <= -2) {
            var s = -2
            while (s >= minStep) {
                val ly = bottomLineY - s * halfSpace
                canvas.drawLine(x - rx * 1.55f, ly, x + rx * 1.55f, ly, ledgerPaint)
                s -= 2
            }
        }
        if (maxStep >= 10) {
            var s = 10
            while (s <= maxStep) {
                val ly = bottomLineY - s * halfSpace
                canvas.drawLine(x - rx * 1.55f, ly, x + rx * 1.55f, ly, ledgerPaint)
                s += 2
            }
        }

        // Draw noteheads & accidentals
        val accidentalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = lineSpacing * 1.45f
            textAlign = Paint.Align.RIGHT
        }

        steps.forEachIndexed { idx, (parsed, step) ->
            val ny = bottomLineY - step * halfSpace
            // Slight horizontal offset if adjacent second interval in chord
            val isSecondCollision = idx > 0 && (step - steps[idx - 1].second) == 1
            val nx = if (isSecondCollision) x + rx * 1.85f else x

            canvas.save()
            canvas.rotate(-18f, nx, ny)
            val oval = RectF(nx - rx, ny - ry, nx + rx, ny + ry)
            if (isHollow) {
                canvas.drawOval(oval, strokePaint)
            } else {
                canvas.drawOval(oval, fillPaint)
            }
            canvas.restore()

            // Augmentation dot
            if (event.dotted) {
                val dotY = if (step % 2 == 0) ny - halfSpace * 0.45f else ny
                canvas.drawCircle(nx + rx * 1.65f, dotY, lineSpacing * 0.16f, fillPaint)
            }

            // Accidental if not already implied by key signature
            val expectedAcc = keyAccMap[parsed.letter] ?: 0
            if (parsed.accidental != expectedAcc && clef != ClefType.PERCUSSION) {
                val sym = when (parsed.accidental) {
                    1 -> "♯"
                    -1 -> "♭"
                    else -> "♮"
                }
                canvas.drawText(sym, nx - rx * 1.35f, ny + lineSpacing * 0.45f, accidentalPaint)
            }
        }

        // Draw stem + flags
        if (hasStem) {
            val lowestY = bottomLineY - minStep * halfSpace
            val highestY = bottomLineY - maxStep * halfSpace
            val stemLen = lineSpacing * 3.3f
            val stemX = if (stemUp) x + rx * 0.92f else x - rx * 0.92f
            val stemStartY = if (stemUp) lowestY - ry * 0.25f else highestY + ry * 0.25f
            val stemEndY = if (stemUp) highestY - stemLen else lowestY + stemLen

            canvas.drawLine(stemX, stemStartY, stemX, stemEndY, strokePaint)

            val flagCount = when (event.duration) {
                NoteDuration.EIGHTH -> 1
                NoteDuration.SIXTEENTH -> 2
                else -> 0
            }
            for (f in 0 until flagCount) {
                val flagOffset = f * lineSpacing * 0.62f
                val fy = if (stemUp) stemEndY + flagOffset else stemEndY - flagOffset
                val dir = if (stemUp) 1f else -1f
                val path = Path().apply {
                    moveTo(stemX, fy)
                    cubicTo(
                        stemX + lineSpacing * 0.95f,
                        fy + dir * lineSpacing * 0.45f,
                        stemX + lineSpacing * 1.05f,
                        fy + dir * lineSpacing * 1.15f,
                        stemX + lineSpacing * 0.45f,
                        fy + dir * lineSpacing * 1.65f
                    )
                }
                val flagPaint = Paint(strokePaint).apply {
                    strokeWidth = max(1.8f, lineSpacing * 0.19f)
                }
                canvas.drawPath(path, flagPaint)
            }
        }
    }

    private fun drawRest(
        canvas: Canvas,
        duration: NoteDuration,
        dotted: Boolean,
        x: Float,
        staffTopY: Float,
        lineSpacing: Float,
        inkColor: Int
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            style = Paint.Style.STROKE
            strokeWidth = max(1.6f, lineSpacing * 0.16f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        val midLineY = staffTopY + lineSpacing * 2f

        when (duration) {
            NoteDuration.WHOLE -> {
                // Hangs below 4th line (staffTopY + lineSpacing)
                val rect = RectF(
                    x - lineSpacing * 0.55f,
                    staffTopY + lineSpacing,
                    x + lineSpacing * 0.55f,
                    staffTopY + lineSpacing * 1.52f
                )
                canvas.drawRect(rect, fillPaint)
            }

            NoteDuration.HALF -> {
                // Sits on top of middle line
                val rect = RectF(
                    x - lineSpacing * 0.55f,
                    midLineY - lineSpacing * 0.52f,
                    x + lineSpacing * 0.55f,
                    midLineY
                )
                canvas.drawRect(rect, fillPaint)
            }

            NoteDuration.QUARTER -> {
                val path = Path().apply {
                    moveTo(x - lineSpacing * 0.2f, staffTopY + lineSpacing * 0.7f)
                    lineTo(x + lineSpacing * 0.35f, staffTopY + lineSpacing * 1.45f)
                    lineTo(x - lineSpacing * 0.25f, staffTopY + lineSpacing * 2.15f)
                    lineTo(x + lineSpacing * 0.3f, staffTopY + lineSpacing * 2.9f)
                    quadTo(
                        x - lineSpacing * 0.35f,
                        staffTopY + lineSpacing * 3.1f,
                        x + lineSpacing * 0.05f,
                        staffTopY + lineSpacing * 3.55f
                    )
                }
                canvas.drawPath(path, strokePaint)
            }

            NoteDuration.EIGHTH, NoteDuration.SIXTEENTH -> {
                val count = if (duration == NoteDuration.SIXTEENTH) 2 else 1
                canvas.drawLine(
                    x + lineSpacing * 0.32f,
                    staffTopY + lineSpacing * 1.2f,
                    x - lineSpacing * 0.22f,
                    staffTopY + lineSpacing * 3.25f,
                    strokePaint
                )
                for (i in 0 until count) {
                    val cy = staffTopY + lineSpacing * (1.35f + i * 0.85f)
                    val cx = x - lineSpacing * (0.22f + i * 0.1f)
                    canvas.drawCircle(cx, cy, lineSpacing * 0.24f, fillPaint)
                    canvas.drawLine(cx, cy + lineSpacing * 0.05f, x + lineSpacing * (0.26f - i * 0.12f), cy + lineSpacing * 0.18f, strokePaint)
                }
            }
        }

        if (dotted) {
            canvas.drawCircle(x + lineSpacing * 0.95f, midLineY - lineSpacing * 0.45f, lineSpacing * 0.15f, fillPaint)
        }
    }

    private fun drawFiveLines(
        canvas: Canvas,
        startX: Float,
        endX: Float,
        topY: Float,
        lineSpacing: Float,
        paint: Paint
    ) {
        for (i in 0..4) {
            val y = topY + i * lineSpacing
            canvas.drawLine(startX, y, endX, y, paint)
        }
    }

    private fun drawGrandStaffBrace(
        canvas: Canvas,
        x: Float,
        topY: Float,
        bottomY: Float,
        lineSpacing: Float,
        color: Int
    ) {
        val midY = (topY + bottomY) / 2f
        val braceWidth = lineSpacing * 0.7f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = max(1.8f, lineSpacing * 0.18f)
            strokeCap = Paint.Cap.ROUND
        }
        val path = Path().apply {
            moveTo(x, topY)
            cubicTo(x - braceWidth, topY + (midY - topY) * 0.25f, x + braceWidth * 0.25f, midY - lineSpacing, x - braceWidth, midY)
            cubicTo(x + braceWidth * 0.25f, midY + lineSpacing, x - braceWidth, bottomY - (bottomY - midY) * 0.25f, x, bottomY)
        }
        canvas.drawPath(path, paint)
    }

    private fun drawClef(
        canvas: Canvas,
        clef: ClefType,
        x: Float,
        staffTopY: Float,
        lineSpacing: Float,
        color: Int
    ) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = max(1.8f, lineSpacing * 0.18f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }

        val cx = x + lineSpacing * 0.85f
        when (clef) {
            ClefType.TREBLE, ClefType.GRAND -> {
                // Vector G-clef anchored around G4 (second line from bottom = staffTopY + 3 * lineSpacing)
                val gLineY = staffTopY + lineSpacing * 3f
                val path = Path().apply {
                    // Inner G spiral
                    moveTo(cx + lineSpacing * 0.1f, gLineY + lineSpacing * 0.2f)
                    cubicTo(
                        cx - lineSpacing * 0.55f, gLineY + lineSpacing * 0.25f,
                        cx - lineSpacing * 0.6f, gLineY - lineSpacing * 0.85f,
                        cx + lineSpacing * 0.18f, gLineY - lineSpacing * 0.85f
                    )
                    cubicTo(
                        cx + lineSpacing * 0.95f, gLineY - lineSpacing * 0.85f,
                        cx + lineSpacing * 0.95f, gLineY + lineSpacing * 0.85f,
                        cx - lineSpacing * 0.05f, gLineY + lineSpacing * 0.95f
                    )
                    cubicTo(
                        cx - lineSpacing * 0.98f, gLineY + lineSpacing * 0.95f,
                        cx - lineSpacing * 0.98f, staffTopY + lineSpacing * 1.1f,
                        cx + lineSpacing * 0.35f, staffTopY + lineSpacing * 0.35f
                    )
                    // Upper tall loop
                    cubicTo(
                        cx + lineSpacing * 0.82f, staffTopY - lineSpacing * 0.45f,
                        cx + lineSpacing * 0.35f, staffTopY - lineSpacing * 1.45f,
                        cx + lineSpacing * 0.02f, staffTopY - lineSpacing * 1.1f
                    )
                    cubicTo(
                        cx - lineSpacing * 0.28f, staffTopY - lineSpacing * 0.6f,
                        cx - lineSpacing * 0.02f, staffTopY + lineSpacing * 2.2f,
                        cx + lineSpacing * 0.15f, staffTopY + lineSpacing * 4.85f
                    )
                    // Bottom tail curl
                    cubicTo(
                        cx + lineSpacing * 0.2f, staffTopY + lineSpacing * 5.35f,
                        cx - lineSpacing * 0.42f, staffTopY + lineSpacing * 5.45f,
                        cx - lineSpacing * 0.48f, staffTopY + lineSpacing * 4.95f
                    )
                }
                canvas.drawPath(path, strokePaint)
                canvas.drawCircle(cx - lineSpacing * 0.32f, staffTopY + lineSpacing * 4.95f, lineSpacing * 0.24f, fillPaint)
            }

            ClefType.BASS -> {
                // Vector F-clef anchored on 4th line (staffTopY + lineSpacing)
                val fLineY = staffTopY + lineSpacing
                canvas.drawCircle(cx - lineSpacing * 0.45f, fLineY, lineSpacing * 0.3f, fillPaint)
                val path = Path().apply {
                    moveTo(cx - lineSpacing * 0.45f, fLineY)
                    cubicTo(
                        cx - lineSpacing * 0.45f, staffTopY - lineSpacing * 0.2f,
                        cx + lineSpacing * 0.72f, staffTopY - lineSpacing * 0.15f,
                        cx + lineSpacing * 0.62f, staffTopY + lineSpacing * 1.35f
                    )
                    cubicTo(
                        cx + lineSpacing * 0.52f, staffTopY + lineSpacing * 2.55f,
                        cx - lineSpacing * 0.1f, staffTopY + lineSpacing * 3.25f,
                        cx - lineSpacing * 0.62f, staffTopY + lineSpacing * 3.65f
                    )
                }
                canvas.drawPath(path, strokePaint)
                // Two dots straddling F line
                canvas.drawCircle(cx + lineSpacing * 1.05f, staffTopY + lineSpacing * 0.5f, lineSpacing * 0.18f, fillPaint)
                canvas.drawCircle(cx + lineSpacing * 1.05f, staffTopY + lineSpacing * 1.5f, lineSpacing * 0.18f, fillPaint)
            }

            ClefType.ALTO -> {
                // Vector C-clef centered on middle line
                val midY = staffTopY + lineSpacing * 2f
                val leftX = cx - lineSpacing * 0.58f
                val thickPaint = Paint(strokePaint).apply { strokeWidth = max(2.6f, lineSpacing * 0.28f) }
                canvas.drawLine(leftX, staffTopY, leftX, staffTopY + lineSpacing * 4f, thickPaint)
                canvas.drawLine(leftX + lineSpacing * 0.36f, staffTopY, leftX + lineSpacing * 0.36f, staffTopY + lineSpacing * 4f, strokePaint)
                val curveX = leftX + lineSpacing * 0.45f
                val upper = Path().apply {
                    moveTo(curveX, midY)
                    cubicTo(curveX + lineSpacing * 0.9f, midY - lineSpacing * 0.35f, curveX + lineSpacing * 0.95f, staffTopY, curveX + lineSpacing * 0.15f, staffTopY + lineSpacing * 0.15f)
                }
                val lower = Path().apply {
                    moveTo(curveX, midY)
                    cubicTo(curveX + lineSpacing * 0.9f, midY + lineSpacing * 0.35f, curveX + lineSpacing * 0.95f, staffTopY + lineSpacing * 4f, curveX + lineSpacing * 0.15f, staffTopY + lineSpacing * 3.85f)
                }
                canvas.drawPath(upper, strokePaint)
                canvas.drawPath(lower, strokePaint)
            }

            ClefType.PERCUSSION -> {
                val barW = lineSpacing * 0.26f
                val top = staffTopY + lineSpacing
                val bottom = staffTopY + lineSpacing * 3f
                canvas.drawRect(cx - lineSpacing * 0.4f, top, cx - lineSpacing * 0.4f + barW, bottom, fillPaint)
                canvas.drawRect(cx + lineSpacing * 0.12f, top, cx + lineSpacing * 0.12f + barW, bottom, fillPaint)
            }
        }
    }

    private fun drawKeySignature(
        canvas: Canvas,
        clef: ClefType,
        accCount: Int,
        symbol: String,
        startX: Float,
        staffTopY: Float,
        lineSpacing: Float,
        color: Int
    ) {
        val steps = PitchMath.keySignatureStepPositions(clef, accCount)
        val bottomLineY = staffTopY + lineSpacing * 4f
        val halfSpace = lineSpacing / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = lineSpacing * 1.45f
            textAlign = Paint.Align.CENTER
        }
        steps.forEachIndexed { idx, step ->
            val sx = startX + idx * lineSpacing * 0.85f
            val sy = bottomLineY - step * halfSpace + lineSpacing * 0.45f
            canvas.drawText(symbol, sx, sy, paint)
        }
    }

    private fun drawTimeSignature(
        canvas: Canvas,
        timeSignature: String,
        x: Float,
        staffTopY: Float,
        lineSpacing: Float,
        color: Int
    ) {
        val parts = timeSignature.split('/')
        val topNum = parts.getOrNull(0)?.ifBlank { "4" } ?: "4"
        val bottomNum = parts.getOrNull(1)?.ifBlank { "4" } ?: "4"
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = lineSpacing * 2.15f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText(topNum, x + lineSpacing * 0.55f, staffTopY + lineSpacing * 1.75f, paint)
        canvas.drawText(bottomNum, x + lineSpacing * 0.55f, staffTopY + lineSpacing * 3.75f, paint)
    }
}
