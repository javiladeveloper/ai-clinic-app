package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * PUNTO DE «HAY CITAS» EN LA TIRA DE DÍAS (16/12/2026, pedido de Jonathan:
 * «como en la web que tiene un puntito… para decir que ese día hay citas»).
 *
 * La tira cubre ~15 días y puede cruzar de mes: hay que leer los dos meses.
 * El punto sale con citas activas; un día con solo canceladas no lleva punto
 * (ya no ocupan la agenda, igual que el número del calendario).
 */
class TiraDiasCitasTest {

    @Test
    fun laTiraQueCruzaDeMesPideLosDosMeses() {
        assertEquals(
            listOf(MesAgenda(2026, 12), MesAgenda(2027, 1)),
            mesesEntre("2026-12-20", "2027-01-03"),
        )
    }

    @Test
    fun laTiraDentroDeUnMesPideUnoSolo() {
        assertEquals(listOf(MesAgenda(2026, 12)), mesesEntre("2026-12-13", "2026-12-27"))
    }

    @Test
    fun rangoAlRevesOInvalidoNoPideNada() {
        assertEquals(emptyList(), mesesEntre("2027-01-03", "2026-12-20"))
        assertEquals(emptyList(), mesesEntre("x", "2026-12-20"))
    }

    @Test
    fun puntoSoloConCitasActivas() {
        val c = conteosPorDia(listOf(
            FilaCitaMes("2026-12-15", "Confirmada"),
            FilaCitaMes("2026-12-16", "Cancelada"),
        ))
        assertTrue(hayCitas(c["2026-12-15"]))
        assertFalse(hayCitas(c["2026-12-16"]))
        assertFalse(hayCitas(c["2026-12-17"]))
    }
}
