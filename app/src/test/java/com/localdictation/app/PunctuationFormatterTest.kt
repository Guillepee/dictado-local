package com.localdictation.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PunctuationFormatterTest {
    private fun word(text: String, start: Double = 0.0, end: Double = 0.4, join: Boolean = false) =
        TimedWord(text, join, start, end)
    private fun natural(first: List<TimedWord>, second: List<TimedWord>) =
        PunctuationFormatter.format(listOf(first, second), "es", PunctuationMode.NATURAL)

    @Test fun joinsShortPause() {
        assertEquals("Quiero que sigamos.", natural(listOf(word("Quiero.")),
            listOf(word("Que", 0.7, 0.9), word("sigamos.", 1.0, 1.5))))
    }
    @Test fun preservesLongPause() {
        assertEquals("Quiero. Que sigamos.", natural(listOf(word("Quiero.")),
            listOf(word("Que", 1.6, 1.9), word("sigamos.", 2.0, 2.5))))
    }
    @Test fun preservesQuestionAndExclamation() {
        for (punctuation in listOf("¿Vamos?", "¡Vamos!")) {
            assertEquals("$punctuation Entonces.", natural(listOf(word(punctuation)),
                listOf(word("Entonces.", 0.7, 1.0))))
        }
        assertEquals("Hola. ¿Vamos?", natural(listOf(word("Hola.")), listOf(word("¿Vamos?",0.7,1.0))))
    }
    @Test fun preservesProperName() {
        assertEquals("Hablé con Mariano.", natural(listOf(word("Hablé"),word("con.",0.3,0.6)),
            listOf(word("Mariano.",0.85,1.2))))
    }
    @Test fun preservesAbbreviationsInitialsAndEllipses() {
        for (abbreviation in listOf("Dr.", "Sr.", "etc.", "EE.UU.", "A.", "Hola...", "3.5.")) {
            assertEquals("$abbreviation Que siga.", natural(listOf(word(abbreviation)),
                listOf(word("Que", 0.7, 0.9),word("siga.",1.0,1.3))))
        }
    }
    @Test fun supportsSeparatePeriodToken() {
        assertEquals("Hola y chau.", natural(listOf(word("Hola"),word(".",0.4,0.44,true)),
            listOf(word("Y",0.7,0.9),word("chau.",1.0,1.3))))
        assertEquals("Sr. Pérez.", natural(listOf(word("Sr"),word(".",0.4,0.44,true)),
            listOf(word("Pérez.",0.7,1.0))))
    }
    @Test fun preservesMissingTimestampsAndOverlappingInvalidTimes() {
        assertEquals("Hola. Que siga.", natural(listOf(TimedWord("Hola.")),
            listOf(word("Que",0.7,0.9),word("siga.",1.0,1.3))))
        assertEquals("Hola. Que siga.", natural(listOf(word("Hola.",0.0,2.0)),
            listOf(word("Que",0.7,0.9),word("siga.",1.0,1.3))))
    }
    @Test fun originalAndNonSpanishAreUnchanged() {
        val pieces = listOf(listOf(word("Hola.")), listOf(word("Que",0.7,0.9),word("siga.",1.0,1.3)))
        assertEquals("Hola. Que siga.", PunctuationFormatter.format(pieces,"es",PunctuationMode.ORIGINAL))
        assertEquals("Hola. Que siga.", PunctuationFormatter.format(pieces,"en",PunctuationMode.NATURAL))
    }
    @Test fun preservesInternalAndFinalPeriod() {
        assertEquals("Hola. Que siga.", PunctuationFormatter.format(
            listOf(listOf(word("Hola."),word("Que",0.7,0.9),word("siga.",1.0,1.3))),
            "es",PunctuationMode.NATURAL))
    }
    @Test fun handlesEmptyPiecesAndMultipleBoundaries() {
        val pieces = listOf(emptyList(),listOf(word("Hola.")),emptyList(),
            listOf(word("Y.",0.6,0.8),word("bueno.",0.9,1.2)),
            listOf(word("Que",1.35,1.5),word("siga.",1.6,1.8)),emptyList())
        assertEquals("Hola y. bueno que siga.", PunctuationFormatter.format(pieces,"es",PunctuationMode.NATURAL))
        assertEquals("", PunctuationFormatter.format(emptyList(),"es",PunctuationMode.NATURAL))
    }
    @Test fun fluidModeKeepsMediumPauseButPreservesLongPause() {
        val medium = listOf(listOf(word("Quiero.")), listOf(word("Que", 1.5, 1.8), word("sigamos.")))
        assertEquals("Quiero. Que sigamos.", PunctuationFormatter.format(medium, "es", PunctuationMode.NATURAL))
        assertEquals("Quiero que sigamos.", PunctuationFormatter.format(medium, "es", PunctuationMode.FLUID))
        val long = listOf(listOf(word("Quiero.")), listOf(word("Que", 2.2, 2.5), word("sigamos.")))
        assertEquals("Quiero. Que sigamos.", PunctuationFormatter.format(long, "es", PunctuationMode.FLUID))
        assertEquals("Quiero. Que sigamos.", PunctuationFormatter.format(medium, "en", PunctuationMode.FLUID))
    }

    @Test fun rioplatenseContinuationAndPreviouslySavedPreferences() {
        val words = listOf(listOf(word("Si.")), listOf(word("Vos", 0.8, 1.0), word("querés.")))
        assertEquals("Si vos querés.", PunctuationFormatter.format(words, "es-AR", PunctuationMode.NATURAL))
        assertEquals(PunctuationMode.NATURAL, PunctuationMode.fromPreference(null))
        assertEquals(PunctuationMode.ORIGINAL, PunctuationMode.fromPreference("ORIGINAL"))
        assertEquals(PunctuationMode.FLUID, PunctuationMode.fromPreference("FLUID"))
    }

    @Test fun fluidPreservesQuestionsAndNames() {
        val question = listOf(listOf(word("Hola.")), listOf(word("¿Cómo estás?", 1.0, 1.2)))
        assertEquals("Hola. ¿Cómo estás?", PunctuationFormatter.format(question, "es", PunctuationMode.FLUID))
        val properName = listOf(listOf(word("Hablé"), word("con.", 0.3, 0.6)), listOf(word("Mariano.", 1.0, 1.2)))
        assertEquals("Hablé con Mariano.", PunctuationFormatter.format(properName, "es", PunctuationMode.FLUID))
    }
}
