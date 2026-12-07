package pe.saniape.app.ui.clinica.atencion

import pe.saniape.app.data.staff.CitaConsultaApp
import pe.saniape.app.data.staff.DatosConsultaApp
import pe.saniape.app.data.staff.FlagsConsulta
import pe.saniape.app.data.staff.FraseFrecuenteApp
import pe.saniape.app.data.staff.ejemploCie10
import pe.saniape.app.data.staff.frecuentesCie10Locales
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Reumatología y traumatología (07/12/2026, QA de FISIOSALUD): «no creo que una
 * articulación tenga dolor de garganta». Gemelo de lib/__tests__/frases-reuma-trauma.test.ts.
 */
class FrasesReumaTraumaTest {
    private fun datos(variante: String?, frases: List<FraseFrecuenteApp> = emptyList()) =
        DatosConsultaApp(cita = CitaConsultaApp(id = "c1"), flags = FlagsConsulta(variante = variante), frases = frases)

    @Test fun basesIgualQueLaWeb() {
        assertEquals(17, FRASES_BASE_REUMA.getValue("motivo").size)
        assertEquals("Dolor en las articulaciones", FRASES_BASE_REUMA.getValue("motivo").first().texto)
        assertEquals(16, FRASES_BASE_REUMA.getValue("examen").size)
        assertEquals(12, FRASES_BASE_REUMA.getValue("indicaciones").size)
        assertEquals(17, FRASES_BASE_TRAUMA.getValue("motivo").size)
        assertEquals(14, FRASES_BASE_TRAUMA.getValue("examen").size)
        assertEquals(12, FRASES_BASE_TRAUMA.getValue("indicaciones").size)
        assertEquals(20, FRECUENTES_REUMATOLOGIA.size)
        assertEquals(22, FRECUENTES_TRAUMATOLOGIA.size)
    }

    @Test fun laConsultaDeReumaTraeSusChipsYNoLosDeMedicina() {
        val d = datos("reuma", listOf(
            FraseFrecuenteApp("motivo", "Dolor de garganta", 9),
            FraseFrecuenteApp("motivo", "Dolor de espalda al cargar", 3),
        ))
        val motivo = frasesDe(d, "motivo").map { it.texto }
        assertEquals("Dolor en las articulaciones", motivo.first())
        assertFalse("Dolor de garganta" in motivo)                // de medicina: ajeno
        assertTrue("Dolor de espalda al cargar" in motivo)        // lo aprendido propio sigue
        assertEquals("Dolor de rodilla", frasesDe(datos("trauma"), "motivo").first().texto)
    }

    @Test fun cie10EjemploYExamenes() {
        assertEquals("M06.9", frecuentesCie10Locales(false, false, false, reuma = true)?.get(2)?.codigo)
        assertEquals("M54.5", frecuentesCie10Locales(false, false, false, trauma = true)?.first()?.codigo)
        assertEquals("M06.9" to "artritis reumatoide", ejemploCie10(reuma = true))
        assertEquals("S93.4" to "esguince del tobillo", ejemploCie10(trauma = true))
        assertTrue("Factor reumatoide" in EXAMENES_FRECUENTES_REUMATOLOGIA)
        assertTrue("Radiografía de rodilla" in EXAMENES_FRECUENTES_TRAUMATOLOGIA)
        // Medicina sigue pidiéndolos al servidor.
        assertEquals(null, frecuentesCie10Locales(false, false, false))
    }
}
