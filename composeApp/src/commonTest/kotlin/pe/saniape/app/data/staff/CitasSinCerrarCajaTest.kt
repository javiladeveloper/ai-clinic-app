package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals

/** Mismos casos que lib/__tests__/citas-sin-cerrar-caja.test.ts (web). */
class CitasSinCerrarCajaTest {
    private val hoy = "2026-12-02"
    private fun c(id: String, hora: String, estado: String = "Confirmada", fecha: String = hoy) =
        CitaParaCierre(id, fecha, "$hora:00", estado, id)
    private val citas = listOf(c("a", "09:00"), c("b", "10:30", "Pendiente"), c("c", "18:00"), c("d", "11:00", "Completada"),
        c("e", "12:00", "Cancelada"), c("f", "08:00", "Confirmada", "2026-12-01"))

    @Test fun hoySoloLasQueYaPasaron() =
        assertEquals(listOf("a", "b"), citasSinCerrarDelDia(citas, hoy, hoy, "17:05").map { it.id })

    @Test fun laDeLaTardeCuentaSiSeCierraDespues() =
        assertEquals(listOf("a", "b", "c"), citasSinCerrarDelDia(citas, hoy, hoy, "19:30").map { it.id })

    @Test fun diaAnteriorTodas() =
        assertEquals(listOf("f"), citasSinCerrarDelDia(citas, "2026-12-01", hoy, "08:00").map { it.id })

    @Test fun titulo() {
        assertEquals("3 citas de hoy siguen sin cerrar", tituloSinCerrar(3, hoy, hoy))
        assertEquals("1 cita del 01/12 sigue sin cerrar", tituloSinCerrar(1, "2026-12-01", hoy))
    }
}
