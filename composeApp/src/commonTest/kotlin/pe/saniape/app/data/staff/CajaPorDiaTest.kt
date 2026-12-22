package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CajaPorDiaTest {
    private val hoy = "2026-12-22"

    @Test
    fun retrocedeYAvanzaUnDia() {
        assertEquals("2026-12-21", CajaPorDia.anterior(hoy, hoy, limitadaAlMes = false))
        assertEquals("2026-12-22", CajaPorDia.siguiente("2026-12-21", hoy))
        // Cambio de mes y de año.
        assertEquals("2025-12-31", CajaPorDia.anterior("2026-01-01", hoy, limitadaAlMes = false))
    }

    @Test
    fun nuncaAlFuturo() {
        assertFalse(CajaPorDia.puedeIrAdelante(hoy, hoy))
        assertEquals(hoy, CajaPorDia.siguiente(hoy, hoy))
    }

    @Test
    fun cajaAcotadaAlMesNoPasaDelPrimerDia() {
        assertTrue(CajaPorDia.puedeIrAtras("2026-12-02", hoy, limitadaAlMes = true))
        assertFalse(CajaPorDia.puedeIrAtras("2026-12-01", hoy, limitadaAlMes = true))
        assertEquals("2026-12-01", CajaPorDia.anterior("2026-12-01", hoy, limitadaAlMes = true))
        // Sin la restricción, sigue al mes anterior.
        assertEquals("2026-11-30", CajaPorDia.anterior("2026-12-01", hoy, limitadaAlMes = false))
        // El día 1 del mes también deja ver ayer (la caja de anoche).
        assertTrue(CajaPorDia.puedeIrAtras("2026-12-01", "2026-12-01", limitadaAlMes = true))
        assertFalse(CajaPorDia.puedeIrAtras("2026-11-30", "2026-12-01", limitadaAlMes = true))
    }

    @Test
    fun etiquetaDelDia() {
        assertEquals("Hoy", CajaPorDia.etiqueta(hoy, hoy))
        assertEquals("Ayer", CajaPorDia.etiqueta("2026-12-21", hoy))
        assertEquals("Domingo 20 de diciembre", CajaPorDia.etiqueta("2026-12-20", hoy))
    }
}
