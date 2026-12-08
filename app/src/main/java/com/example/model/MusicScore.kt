package com.example.model

import org.json.JSONArray
import org.json.JSONObject

enum class NoteDuration(val id: String, val beats: Double) {
    WHOLE("whole", 4.0),
    HALF("half", 2.0),
    QUARTER("quarter", 1.0),
    EIGHTH("eighth", 0.5),
    SIXTEENTH("sixteenth", 0.25);

    fun effectiveBeats(dotted: Boolean): Double = if (dotted) beats * 1.5 else beats

    companion object {
        fun fromId(value: String?): NoteDuration =
            entries.firstOrNull { it.id.equals(value?.trim(), ignoreCase = true) } ?: QUARTER
    }
}

enum class ScoreStaff(val id: String) {
    TREBLE("treble"),
    BASS("bass");

    companion object {
        fun fromId(value: String?): ScoreStaff =
            if (value.equals("bass", ignoreCase = true)) BASS else TREBLE
    }
}

data class ScoreEvent(
    val pitches: List<String>,
    val duration: NoteDuration,
    val dotted: Boolean = false,
    val staff: ScoreStaff = ScoreStaff.TREBLE
) {
    val isRest: Boolean get() = pitches.isEmpty()
}

data class ScoreMeasure(
    val number: Int,
    val events: List<ScoreEvent>
)

data class MusicScore(
    val id: Long = 0L,
    val title: String,
    val instrumentId: String,
    val instrumentName: String,
    val clef: ClefType,
    val keySignature: String,
    val timeSignature: String,
    val tempoBpm: Int,
    val sourceLabel: String,
    val createdAt: Long = System.currentTimeMillis(),
    val measures: List<ScoreMeasure>
)

object ScoreJsonCodec {

    fun encodeMeasures(measures: List<ScoreMeasure>): String {
        val array = JSONArray()
        measures.forEach { measure ->
            val mObj = JSONObject()
            mObj.put("number", measure.number)
            val eventsArray = JSONArray()
            measure.events.forEach { event ->
                val eObj = JSONObject()
                val pArray = JSONArray()
                event.pitches.forEach { pArray.put(it) }
                eObj.put("pitches", pArray)
                eObj.put("duration", event.duration.id)
                eObj.put("dotted", event.dotted)
                eObj.put("staff", event.staff.id)
                eventsArray.put(eObj)
            }
            mObj.put("events", eventsArray)
            array.put(mObj)
        }
        return array.toString()
    }

    fun decodeMeasures(json: String): List<ScoreMeasure> {
        val array = JSONArray(json)
        return parseMeasuresArray(array)
    }

    fun parseAiTranscriptionJson(
        rawJson: String,
        instrument: InstrumentSpec,
        sourceLabel: String
    ): MusicScore {
        val root = JSONObject(rawJson)
        val title = root.optString("title", "").trim()
            .ifBlank { "Partitura de ${instrument.name}" }
        val clef = ClefType.fromId(root.optString("clef", instrument.defaultClef.id))
        val keySignature = root.optString("keySignature", "C").trim().ifBlank { "C" }
        val timeSignature = root.optString("timeSignature", "4/4").trim()
            .takeIf { it.matches(Regex("^\\d{1,2}/\\d{1,2}$")) } ?: "4/4"
        val tempoBpm = root.optInt("tempoBpm", 100).coerceIn(40, 220)
        val measuresArray = root.optJSONArray("measures") ?: JSONArray()
        val parsedMeasures = parseMeasuresArray(measuresArray)

        if (parsedMeasures.isEmpty()) {
            throw IllegalArgumentException(
                "No se detectaron notas musicales suficientes en el audio. Intenta con una grabación más clara."
            )
        }

        return MusicScore(
            title = title,
            instrumentId = instrument.id,
            instrumentName = instrument.name,
            clef = clef,
            keySignature = keySignature,
            timeSignature = timeSignature,
            tempoBpm = tempoBpm,
            sourceLabel = sourceLabel,
            createdAt = System.currentTimeMillis(),
            measures = parsedMeasures
        )
    }

    private fun parseMeasuresArray(measuresArray: JSONArray): List<ScoreMeasure> {
        val result = mutableListOf<ScoreMeasure>()
        for (i in 0 until measuresArray.length()) {
            val mObj = measuresArray.optJSONObject(i) ?: continue
            val number = mObj.optInt("number", i + 1)
            val eventsArray = mObj.optJSONArray("events") ?: JSONArray()
            val events = mutableListOf<ScoreEvent>()
            for (j in 0 until eventsArray.length()) {
                val eObj = eventsArray.optJSONObject(j) ?: continue
                val pitchesArray = eObj.optJSONArray("pitches") ?: JSONArray()
                val pitches = mutableListOf<String>()
                for (k in 0 until pitchesArray.length()) {
                    val rawPitch = pitchesArray.optString(k, "").trim()
                    val normalized = normalizePitch(rawPitch)
                    if (normalized != null) {
                        pitches.add(normalized)
                    }
                }
                val duration = NoteDuration.fromId(eObj.optString("duration", "quarter"))
                val dotted = eObj.optBoolean("dotted", false)
                val staff = ScoreStaff.fromId(eObj.optString("staff", "treble"))
                events.add(
                    ScoreEvent(
                        pitches = pitches,
                        duration = duration,
                        dotted = dotted,
                        staff = staff
                    )
                )
            }
            if (events.isNotEmpty()) {
                result.add(ScoreMeasure(number = number, events = events))
            }
        }
        return result
    }

    private fun normalizePitch(raw: String): String? {
        if (raw.isBlank() || raw.equals("rest", ignoreCase = true) || raw == "-") return null
        val cleaned = raw
            .replace("♯", "#")
            .replace("♭", "b")
            .replace("♮", "")
            .trim()
        val match = Regex("^([A-Ga-g])([#b]?)(-?\\d)$").find(cleaned) ?: return null
        val letter = match.groupValues[1].uppercase()
        val accidental = match.groupValues[2]
        val octave = match.groupValues[3].toIntOrNull()?.coerceIn(1, 7) ?: 4
        return "$letter$accidental$octave"
    }
}
