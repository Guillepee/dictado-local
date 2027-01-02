package com.localdictation.app

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandsTest {
    private fun format(text: String) = VoiceCommands.apply(text, "es", true)

    @Test fun disabledAndOtherLanguagesRemainLiteral() {
        val input = "Hola nueva línea comando coma."
        assertEquals(input, VoiceCommands.apply(input, "es", false))
        assertEquals(input, VoiceCommands.apply(input, "en", true))
        assertEquals("Coma una manzana. El punto es importante.", format("Coma una manzana. El punto es importante."))
    }

    @Test fun lineBreaksPreservedIncludingStandaloneAndTrailing() {
        assertEquals("Hola.\nMundo.\n\nFin.", format("Hola. Nueva línea. Mundo. Nuevo párrafo. Fin."))
        assertEquals("\n", format("Nueva línea."))
        assertEquals("\n\n", format("Nuevo parrafo."))
        assertEquals("Hola\n", format("Hola nueva linea."))
        assertEquals("Hola\n\n\nMundo", format("Hola nueva linea nuevo parrafo Mundo"))
    }

    @Test fun punctuationOverridesAutomaticMarks() {
        assertEquals("Hola, mundo.", format("Hola. Comando coma. mundo."))
        assertEquals("Uno; dos: tres…", format("Uno comando punto y coma dos comando dos puntos tres comando puntos suspensivos."))
        assertEquals("¿Cómo estás?", format("Comando abrir interrogación. Cómo estás. Comando cerrar interrogación."))
        assertEquals("¡Hola!", format("Comando abrir exclamacion Hola comando cerrar exclamacion."))
        assertEquals("Hola,", format("Hola comando, coma."))
        assertEquals("Hola,.", format("Hola comando coma comando punto."))
    }

    @Test fun boundariesAndIncompleteCommands() {
        assertEquals("Hay un comando incompleto.", format("Hay un comando incompleto."))
        assertEquals("El subcomando coma no cambia.", format("El subcomando coma no cambia."))
        assertEquals("Nueva línea", VoiceCommands.apply("Nueva línea", "en", true))
        assertEquals("Hola\nMundo", VoiceCommands.apply("Hola NUEVA LINEA Mundo", "es-AR", true))
    }
    @Test fun acceptsInterroganteAndDoesNotDoubleOpeningMarks() {
        assertEquals("¿Cómo estás?", format("Comando Abrir interrogante. ¿Cómo estás?"))
        assertEquals("¿Cómo estás?", format("Comando abrir interrogante. ¿Cómo estás? Comando cerrar interrogante."))
        assertEquals("¡Hola!", format("Comando abrir exclamación. ¡Hola!"))
        assertEquals("El interrogante sigue.", format("El interrogante sigue."))
    }
}
