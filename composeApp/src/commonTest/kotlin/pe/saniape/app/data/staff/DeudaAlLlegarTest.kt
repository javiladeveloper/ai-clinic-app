package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** «Llegó» con deuda (04/12/2026): mismos textos que la web (lib/__tests__/deuda-avisos.test.ts). */
class DeudaAlLlegarTest {
    private val soles: (Double) -> String = { "S/ " + ((it * 100).toLong() / 100).toString() + ".00" }

    @Test fun debeDiceNombreYMonto() {
        assertEquals(
            AvisoDeuda("Ana Pérez debe S/ 80.00", "Ya está aquí: buen momento para cobrar."),
            avisoDeudaAlLlegar(EstadoPagoCita("debe", 80.0, "⚠ Sin pagar · debe S/ 80.00"), "Ana Pérez", soles),
        )
    }

    @Test fun paqueteLoDice() {
        assertEquals("Ana debe S/ 300.00 del paquete",
            avisoDeudaAlLlegar(EstadoPagoCita("parcial", 300.0, "x", esPaquete = true), "Ana", soles)?.titulo)
    }

    @Test fun pagadoGratisOSinDatoNada() {
        assertNull(avisoDeudaAlLlegar(EstadoPagoCita("pagado"), "Ana", soles))
        assertNull(avisoDeudaAlLlegar(EstadoPagoCita("gratis"), "Ana", soles))
        assertNull(avisoDeudaAlLlegar(null, "Ana", soles))
    }

    @Test fun conQueSeCobra() {
        assertEquals(CobroAlLlegar.CITA, cobroAlLlegar("Consulta", 80.0, null, "Confirmada", false))
        assertEquals(CobroAlLlegar.NINGUNO, cobroAlLlegar("Consulta", 80.0, "2026-12-04T10:00:00Z", "Confirmada", false))
        assertEquals(CobroAlLlegar.PAQUETE, cobroAlLlegar("Sesión", 50.0, null, "Confirmada", true))
        // Suelta pendiente: la agenda de la app no la cobra (se cobra al completar).
        assertEquals(CobroAlLlegar.NINGUNO, cobroAlLlegar("Sesión", 50.0, null, "Confirmada", false))
    }
}
