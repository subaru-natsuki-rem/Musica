package com.example.notation

import com.example.model.ClefType
import kotlin.math.pow

data class ParsedPitch(
    val raw: String,
    val letter: Char,
    val accidental: Int, // -1 flat, 0 natural, +1 sharp
    val octave: Int,
    val diatonicIndex: Int,
    val midiNote: Int
) {
    val frequencyHz: Double
        get() = 440.0 * 2.0.pow((midiNote - 69) / 12.0)
}

object PitchMath {

    private val letterToSemitone = mapOf(
        'C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11
    )

    private val letterToDiatonic = mapOf(
        'C' to 0, 'D' to 1, 'E' to 2, 'F' to 3, 'G' to 4, 'A' to 5, 'B' to 6
    )

    fun parse(pitch: String): ParsedPitch? {
        val cleaned = pitch
            .replace("♯", "#")
            .replace("♭", "b")
            .replace("♮", "")
            .trim()
        val match = Regex("^([A-Ga-g])([#b]?)(-?\\d)$").find(cleaned) ?: return null
        val letter = match.groupValues[1].uppercase()[0]
        val accidental = when (match.groupValues[2]) {
            "#" -> 1
            "b" -> -1
            else -> 0
        }
        val octave = match.groupValues[3].toIntOrNull() ?: return null
        val baseSemi = letterToSemitone[letter] ?: return null
        val baseDia = letterToDiatonic[letter] ?: return null

        val midi = (octave + 1) * 12 + baseSemi + accidental
        val diatonicIndex = octave * 7 + baseDia

        return ParsedPitch(
            raw = pitch,
            letter = letter,
            accidental = accidental,
            octave = octave,
            diatonicIndex = diatonicIndex,
            midiNote = midi
        )
    }

    /**
     * Returns diatonic steps above the bottom staff line (line 0 = bottom line, line 8 = top line).
     * Treble bottom line = E4 (diatonic 30)
     * Bass bottom line = G2 (diatonic 18)
     * Alto bottom line = F3 (diatonic 24)
     * Percussion bottom line = E4 (diatonic 30)
     */
    fun staffStepFromBottomLine(pitch: ParsedPitch, clef: ClefType): Int {
        val referenceBottomDiatonic = when (clef) {
            ClefType.TREBLE, ClefType.GRAND, ClefType.PERCUSSION -> 4 * 7 + 2 // E4 = 30
            ClefType.BASS -> 2 * 7 + 4 // G2 = 18
            ClefType.ALTO -> 3 * 7 + 3 // F3 = 24
        }
        return pitch.diatonicIndex - referenceBottomDiatonic
    }

    /**
     * Returns signed accidental count for a key signature: positive = sharps, negative = flats.
     */
    fun keySignatureAccidentals(keySignature: String): Int {
        val norm = keySignature.trim()
            .replace("♯", "#")
            .replace("♭", "b")
            .replace("major", "", ignoreCase = true)
            .replace("mayor", "", ignoreCase = true)
            .replace("minor", "m", ignoreCase = true)
            .replace("menor", "m", ignoreCase = true)
            .replace(" ", "")

        return when (norm.lowercase()) {
            "c", "am" -> 0
            "g", "em" -> 1
            "d", "bm" -> 2
            "a", "f#m" -> 3
            "e", "c#m" -> 4
            "b", "g#m" -> 5
            "f#", "d#m" -> 6
            "f", "dm" -> -1
            "bb", "gm" -> -2
            "eb", "cm" -> -3
            "ab", "fm" -> -4
            "db", "bbm" -> -5
            "gb", "ebm" -> -6
            else -> 0
        }
    }

    /**
     * Returns the staff step positions (0 = bottom line, 8 = top line) for key signature symbols.
     */
    fun keySignatureStepPositions(clef: ClefType, accidentalCount: Int): List<Int> {
        if (accidentalCount == 0 || clef == ClefType.PERCUSSION) return emptyList()
        val isSharp = accidentalCount > 0
        val count = kotlin.math.abs(accidentalCount).coerceAtMost(6)

        val trebleSharps = listOf(8, 5, 9, 6, 3, 7) // F5, C5, G5, D5, A4, E5
        val trebleFlats = listOf(4, 7, 3, 6, 2, 5)  // B4, E5, A4, D5, G4, C5

        val bassSharps = listOf(6, 3, 7, 4, 1, 5)   // F3, C3, G3, D3, A2, E3
        val bassFlats = listOf(2, 5, 1, 4, 0, 3)    // B2, E3, A2, D3, G2, C3

        val altoSharps = listOf(7, 4, 8, 5, 2, 6)
        val altoFlats = listOf(3, 6, 2, 5, 1, 4)

        val base = when (clef) {
            ClefType.BASS -> if (isSharp) bassSharps else bassFlats
            ClefType.ALTO -> if (isSharp) altoSharps else altoFlats
            else -> if (isSharp) trebleSharps else trebleFlats
        }
        return base.take(count)
    }

    /**
     * Returns accidental letters implied by key signature so we don't redundantly print
     * natural key sharps/flats on every note.
     */
    fun keySignatureAccidentalMap(keySignature: String): Map<Char, Int> {
        val count = keySignatureAccidentals(keySignature)
        val map = mutableMapOf<Char, Int>()
        val sharpOrder = listOf('F', 'C', 'G', 'D', 'A', 'E', 'B')
        val flatOrder = listOf('B', 'E', 'A', 'D', 'G', 'C', 'F')
        if (count > 0) {
            sharpOrder.take(count).forEach { map[it] = 1 }
        } else if (count < 0) {
            flatOrder.take(-count).forEach { map[it] = -1 }
        }
        return map
    }
}
