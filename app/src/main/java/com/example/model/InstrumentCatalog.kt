package com.example.model

enum class InstrumentFamily(val displayName: String) {
    ALL("Todos"),
    KEYBOARDS("Teclas"),
    PLUCKED_STRINGS("Cuerdas pulsadas"),
    BOWED_STRINGS("Cuerdas frotadas"),
    WOODWINDS("Viento madera"),
    BRASS("Viento metal"),
    PERCUSSION("Percusión")
}

enum class ClefType(val id: String, val displayName: String, val shortLabel: String) {
    TREBLE("treble", "Clave de Sol", "Sol"),
    BASS("bass", "Clave de Fa", "Fa"),
    ALTO("alto", "Clave de Do", "Do"),
    GRAND("grand", "Gran Pentagrama", "Sol + Fa"),
    PERCUSSION("percussion", "Clave de Percusión", "Ritmo");

    companion object {
        fun fromId(value: String?): ClefType =
            entries.firstOrNull { it.id.equals(value?.trim(), ignoreCase = true) } ?: TREBLE
    }
}

enum class TimbreProfile {
    PIANO,
    ELECTRIC_KEYS,
    PLUCKED,
    BASS_PLUCK,
    BOWED,
    WOODWIND,
    BRASS,
    MALLET,
    PERCUSSION
}

data class InstrumentSpec(
    val id: String,
    val name: String,
    val family: InstrumentFamily,
    val defaultClef: ClefType,
    val timbre: TimbreProfile,
    val typicalRange: String,
    val aiHint: String
)

object InstrumentCatalog {
    val all: List<InstrumentSpec> = listOf(
        // Teclas
        InstrumentSpec(
            id = "piano",
            name = "Piano",
            family = InstrumentFamily.KEYBOARDS,
            defaultClef = ClefType.GRAND,
            timbre = TimbreProfile.PIANO,
            typicalRange = "A0 – C8",
            aiHint = "Grand staff piano (treble right hand + bass left hand chords/accompaniment)."
        ),
        InstrumentSpec(
            id = "keyboard_synth",
            name = "Teclado / Sintetizador",
            family = InstrumentFamily.KEYBOARDS,
            defaultClef = ClefType.GRAND,
            timbre = TimbreProfile.ELECTRIC_KEYS,
            typicalRange = "C2 – C7",
            aiHint = "Polyphonic electronic keyboard or synthesizer on grand staff."
        ),
        InstrumentSpec(
            id = "organ",
            name = "Órgano",
            family = InstrumentFamily.KEYBOARDS,
            defaultClef = ClefType.GRAND,
            timbre = TimbreProfile.ELECTRIC_KEYS,
            typicalRange = "C2 – C6",
            aiHint = "Sustained organ chords and melody on grand staff."
        ),
        InstrumentSpec(
            id = "accordion",
            name = "Acordeón",
            family = InstrumentFamily.KEYBOARDS,
            defaultClef = ClefType.GRAND,
            timbre = TimbreProfile.ELECTRIC_KEYS,
            typicalRange = "F3 – A6",
            aiHint = "Accordion melody on treble staff and bass/chord accompaniment on bass staff."
        ),
        InstrumentSpec(
            id = "harpsichord",
            name = "Clavecín",
            family = InstrumentFamily.KEYBOARDS,
            defaultClef = ClefType.GRAND,
            timbre = TimbreProfile.PLUCKED,
            typicalRange = "F1 – F6",
            aiHint = "Baroque plucked keyboard on grand staff."
        ),

        // Cuerdas pulsadas
        InstrumentSpec(
            id = "acoustic_guitar",
            name = "Guitarra acústica",
            family = InstrumentFamily.PLUCKED_STRINGS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.PLUCKED,
            typicalRange = "E2 – E5",
            aiHint = "Acoustic steel-string guitar melody, arpeggios, or strumming written in treble clef (standard guitar notation)."
        ),
        InstrumentSpec(
            id = "classical_guitar",
            name = "Guitarra clásica",
            family = InstrumentFamily.PLUCKED_STRINGS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.PLUCKED,
            typicalRange = "E2 – B5",
            aiHint = "Nylon-string classical guitar fingerstyle melody and harmonies in treble clef."
        ),
        InstrumentSpec(
            id = "electric_guitar",
            name = "Guitarra eléctrica",
            family = InstrumentFamily.PLUCKED_STRINGS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.PLUCKED,
            typicalRange = "E2 – E6",
            aiHint = "Electric guitar riffs, lead lines, or power chords in treble clef."
        ),
        InstrumentSpec(
            id = "electric_bass",
            name = "Bajo eléctrico",
            family = InstrumentFamily.PLUCKED_STRINGS,
            defaultClef = ClefType.BASS,
            timbre = TimbreProfile.BASS_PLUCK,
            typicalRange = "E1 – G4",
            aiHint = "Bass guitar groove and low-end rhythmic notes in bass clef (E2–G4 written)."
        ),
        InstrumentSpec(
            id = "ukulele",
            name = "Ukelele",
            family = InstrumentFamily.PLUCKED_STRINGS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.PLUCKED,
            typicalRange = "C4 – A5",
            aiHint = "Bright soprano/concert ukulele melody and chords in treble clef."
        ),
        InstrumentSpec(
            id = "harp",
            name = "Arpa",
            family = InstrumentFamily.PLUCKED_STRINGS,
            defaultClef = ClefType.GRAND,
            timbre = TimbreProfile.PLUCKED,
            typicalRange = "C1 – G7",
            aiHint = "Concert or folk harp arpeggios and melodies on grand staff."
        ),
        InstrumentSpec(
            id = "charango",
            name = "Charango",
            family = InstrumentFamily.PLUCKED_STRINGS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.PLUCKED,
            typicalRange = "G4 – E6",
            aiHint = "Andean charango melody and rasgueo chords in treble clef."
        ),
        InstrumentSpec(
            id = "banjo",
            name = "Banjo",
            family = InstrumentFamily.PLUCKED_STRINGS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.PLUCKED,
            typicalRange = "D3 – D5",
            aiHint = "Picked banjo rolls and melody in treble clef."
        ),
        InstrumentSpec(
            id = "mandolin",
            name = "Mandolina",
            family = InstrumentFamily.PLUCKED_STRINGS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.PLUCKED,
            typicalRange = "G3 – E6",
            aiHint = "Mandolin melodic line and tremolo notes in treble clef."
        ),
        InstrumentSpec(
            id = "cuatro",
            name = "Cuatro",
            family = InstrumentFamily.PLUCKED_STRINGS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.PLUCKED,
            typicalRange = "A3 – F#5",
            aiHint = "Latin American cuatro chords and melodic motifs in treble clef."
        ),

        // Cuerdas frotadas
        InstrumentSpec(
            id = "violin",
            name = "Violín",
            family = InstrumentFamily.BOWED_STRINGS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.BOWED,
            typicalRange = "G3 – E7",
            aiHint = "Solo violin expressive melody and double stops in treble clef."
        ),
        InstrumentSpec(
            id = "viola",
            name = "Viola",
            family = InstrumentFamily.BOWED_STRINGS,
            defaultClef = ClefType.ALTO,
            timbre = TimbreProfile.BOWED,
            typicalRange = "C3 – E6",
            aiHint = "Warm mid-register viola melody in alto clef (C clef on middle line)."
        ),
        InstrumentSpec(
            id = "cello",
            name = "Violonchelo",
            family = InstrumentFamily.BOWED_STRINGS,
            defaultClef = ClefType.BASS,
            timbre = TimbreProfile.BOWED,
            typicalRange = "C2 – A5",
            aiHint = "Rich bowed cello melodic and bass lines in bass clef."
        ),
        InstrumentSpec(
            id = "double_bass",
            name = "Contrabajo",
            family = InstrumentFamily.BOWED_STRINGS,
            defaultClef = ClefType.BASS,
            timbre = TimbreProfile.BASS_PLUCK,
            typicalRange = "E1 – G3",
            aiHint = "Acoustic upright double bass (arco or pizzicato walking lines) in bass clef."
        ),

        // Viento madera
        InstrumentSpec(
            id = "flute",
            name = "Flauta traversa",
            family = InstrumentFamily.WOODWINDS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.WOODWIND,
            typicalRange = "C4 – D7",
            aiHint = "Concert flute monophonic melodic line in treble clef."
        ),
        InstrumentSpec(
            id = "clarinet",
            name = "Clarinete",
            family = InstrumentFamily.WOODWINDS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.WOODWIND,
            typicalRange = "D3 – Bb6",
            aiHint = "Clarinet concert-pitch melodic line in treble clef."
        ),
        InstrumentSpec(
            id = "alto_sax",
            name = "Saxofón alto",
            family = InstrumentFamily.WOODWINDS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.WOODWIND,
            typicalRange = "Db3 – Ab5",
            aiHint = "Alto saxophone jazz/pop melodic line in treble clef."
        ),
        InstrumentSpec(
            id = "tenor_sax",
            name = "Saxofón tenor",
            family = InstrumentFamily.WOODWINDS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.WOODWIND,
            typicalRange = "Ab2 – Eb5",
            aiHint = "Tenor saxophone melodic phrasing in treble clef."
        ),
        InstrumentSpec(
            id = "oboe",
            name = "Oboe",
            family = InstrumentFamily.WOODWINDS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.WOODWIND,
            typicalRange = "Bb3 – A6",
            aiHint = "Double-reed oboe melody in treble clef."
        ),
        InstrumentSpec(
            id = "bassoon",
            name = "Fagot",
            family = InstrumentFamily.WOODWINDS,
            defaultClef = ClefType.BASS,
            timbre = TimbreProfile.WOODWIND,
            typicalRange = "Bb1 – Eb5",
            aiHint = "Low woodwind bassoon melody and bass voice in bass clef."
        ),
        InstrumentSpec(
            id = "recorder",
            name = "Flauta dulce",
            family = InstrumentFamily.WOODWINDS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.WOODWIND,
            typicalRange = "C5 – D7",
            aiHint = "Soprano/alto recorder melody in treble clef."
        ),
        InstrumentSpec(
            id = "harmonica",
            name = "Armónica",
            family = InstrumentFamily.WOODWINDS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.WOODWIND,
            typicalRange = "C4 – C7",
            aiHint = "Diatonic or chromatic harmonica melody in treble clef."
        ),

        // Viento metal
        InstrumentSpec(
            id = "trumpet",
            name = "Trompeta",
            family = InstrumentFamily.BRASS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.BRASS,
            typicalRange = "E3 – C6",
            aiHint = "Trumpet bright melodic line in treble clef."
        ),
        InstrumentSpec(
            id = "trombone",
            name = "Trombón",
            family = InstrumentFamily.BRASS,
            defaultClef = ClefType.BASS,
            timbre = TimbreProfile.BRASS,
            typicalRange = "E2 – Bb4",
            aiHint = "Tenor trombone melodic and bass brass parts in bass clef."
        ),
        InstrumentSpec(
            id = "french_horn",
            name = "Trompa (Corno)",
            family = InstrumentFamily.BRASS,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.BRASS,
            typicalRange = "F2 – F5",
            aiHint = "Warm French horn melody in treble clef."
        ),
        InstrumentSpec(
            id = "tuba",
            name = "Tuba",
            family = InstrumentFamily.BRASS,
            defaultClef = ClefType.BASS,
            timbre = TimbreProfile.BRASS,
            typicalRange = "D1 – F4",
            aiHint = "Deep tuba bass line in bass clef."
        ),

        // Percusión
        InstrumentSpec(
            id = "drums",
            name = "Batería",
            family = InstrumentFamily.PERCUSSION,
            defaultClef = ClefType.PERCUSSION,
            timbre = TimbreProfile.PERCUSSION,
            typicalRange = "Bombo / Caja / Platillos",
            aiHint = "Drum kit notation on 5-line percussion clef: use F4 for kick drum, C5 for snare drum, G5 for hi-hat/ride, A5 for crash."
        ),
        InstrumentSpec(
            id = "marimba",
            name = "Marimba",
            family = InstrumentFamily.PERCUSSION,
            defaultClef = ClefType.GRAND,
            timbre = TimbreProfile.MALLET,
            typicalRange = "C2 – C7",
            aiHint = "Pitched wooden mallet marimba chords and melodies on grand staff."
        ),
        InstrumentSpec(
            id = "xylophone",
            name = "Xilófono",
            family = InstrumentFamily.PERCUSSION,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.MALLET,
            typicalRange = "F4 – C8",
            aiHint = "Crisp xylophone melodic phrases in treble clef."
        ),
        InstrumentSpec(
            id = "vibraphone",
            name = "Vibráfono",
            family = InstrumentFamily.PERCUSSION,
            defaultClef = ClefType.TREBLE,
            timbre = TimbreProfile.MALLET,
            typicalRange = "F3 – F6",
            aiHint = "Sustained metallic vibraphone jazz melodies and chords in treble clef."
        ),
        InstrumentSpec(
            id = "timpani",
            name = "Timbales",
            family = InstrumentFamily.PERCUSSION,
            defaultClef = ClefType.BASS,
            timbre = TimbreProfile.PERCUSSION,
            typicalRange = "D2 – A3",
            aiHint = "Orchestral pitched timpani rhythmic patterns in bass clef."
        )
    )

    fun findById(id: String): InstrumentSpec =
        all.firstOrNull { it.id == id } ?: all.first()
}
