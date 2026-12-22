package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * CLÍNICA GARCÍA (22/12/2026): la recepción de cada local agenda en cualquiera
 * de las dos sedes, aunque esté trabajando en una. Antes la app fijaba la sede
 * activa y solo el Admin en «todas las sedes» podía elegir.
 */
class SedeCitaElegibleTest {
    @Test
    fun recepcionConDosSedesElige() {
        assertTrue(sedeCitaElegible(sedeForzada = null, sedesDelUsuario = 2))
    }

    @Test
    fun unaSolaSedeNoElige() {
        assertFalse(sedeCitaElegible(sedeForzada = null, sedesDelUsuario = 1))
    }

    @Test
    fun pacientesPorSedeFuerzaLaDelPaciente() {
        assertFalse(sedeCitaElegible(sedeForzada = "sede-b", sedesDelUsuario = 2))
    }
}
