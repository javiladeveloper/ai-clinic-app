package pe.saniape.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Jonathan, 19/12/2026: al crear una cita, reprogramar o agendar una sesión la hora
 * debe ir de la apertura al cierre — «¿quién se atiende a las 3 am?». Gemelo de
 * lib/__tests__/horas-de-atencion.test.ts de la web.
 */
class HorarioAtencionTest {
    private fun semana(apertura: String, cierre: String, pi: String? = null, pf: String? = null) =
        listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo").map {
            DiaAtencion(it, it != "Domingo", apertura, cierre, pi, pf)
        }

    @Test fun ese_dia_de_la_apertura_a_la_ultima_antes_del_cierre() {
        val h = horasDeAtencion(semana("09:00", "19:30"), "2026-12-21")!!
        assertEquals("09:00", h.first())
        assertEquals("19:00", h.last())
        assertFalse("03:00" in h)
        assertFalse("19:30" in h)
    }

    @Test fun sin_la_pausa() {
        val h = horasDeAtencion(semana("09:00", "19:00", "13:00", "15:00"), "2026-12-21")!!
        assertTrue("12:30" in h)
        assertFalse("13:00" in h)
        assertFalse("14:30" in h)
        assertTrue("15:00" in h)
    }

    @Test fun cada_dia_con_su_horario() {
        val dias = semana("08:00", "18:00").map { if (it.dia == "Sábado") it.copy(apertura = "09:00", cierre = "13:00") else it }
        assertEquals("12:30", horasDeAtencion(dias, "2026-12-19")!!.last())  // sábado
        assertEquals("17:30", horasDeAtencion(dias, "2026-12-21")!!.last())  // lunes
    }

    @Test fun sin_fecha_o_dia_cerrado_el_rango_mas_amplio() {
        val dias = semana("08:00", "18:00").map { if (it.dia == "Sábado") it.copy(apertura = "09:00", cierre = "20:00") else it }
        val sinFecha = horasDeAtencion(dias, null)!!
        assertEquals("08:00" to "19:30", sinFecha.first() to sinFecha.last())
        assertEquals(sinFecha, horasDeAtencion(dias, "2026-12-20"))  // domingo cerrado
    }

    @Test fun sin_horario_el_reloj_de_siempre() {
        assertNull(horasDeAtencion(emptyList(), "2026-12-21"))
        assertNull(horasDeAtencion(semana("09:00", "19:00").map { it.copy(activo = false) }, null))
    }

    @Test fun la_hora_que_tenia_no_se_pierde() {
        assertEquals(listOf("07:15", "09:00", "09:30"), conHoraActual(listOf("09:00", "09:30"), "07:15"))
        assertEquals(listOf("09:00", "09:30"), conHoraActual(listOf("09:00", "09:30"), "09:30:00"))
        assertEquals(listOf("09:00"), conHoraActual(listOf("09:00"), ""))
    }
}
