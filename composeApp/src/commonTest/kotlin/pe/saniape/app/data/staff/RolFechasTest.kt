package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Horario por fechas en la app (04/12/2026): calendario, próximo control y respuesta del servidor. */
class RolFechasTest {

    @Test fun diciembre2026EmpiezaEnMartesConSemanasCompletas() {
        val s = semanasDelMes("2026-12")
        assertEquals(listOf(null, "2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04", "2026-12-05", "2026-12-06"), s.first())
        assertTrue(s.all { it.size == 7 })
        assertEquals("2026-12-31", s.flatten().filterNotNull().last())
        assertEquals(28, semanasDelMes("2027-02").flatten().filterNotNull().size)
    }

    @Test fun todosLosJuevesQueVienen() {
        assertEquals(listOf("2026-12-10", "2026-12-17", "2026-12-24", "2026-12-31"), fechasDelDiaEnMes("2026-12", "Jue", "2026-12-04"))
    }

    @Test fun fechaCorta() {
        assertEquals("jue 3 dic", fechaCortaRol("2026-12-03"))
    }

    @Test fun controlDeQuienAtiendePorFechasCaeEnSuProximaFecha() {
        // Cita el jue 3 dic, control «en 7 días» = jue 10; solo atiende el sáb 12 y el mar 15.
        val rol = listOf(TurnoRol(null, "2026-12-12", "09:00", "13:00"), TurnoRol(null, "2026-12-15", "15:00", "18:00"))
        assertEquals("2026-12-12", fechaControlConHorario("2026-12-03", 7, "10:00", null, rolFechas = rol))
        // A las 16:00 el sábado no la cubre: el martes sí.
        assertEquals("2026-12-15", fechaControlConHorario("2026-12-03", 7, "16:00", null, rolFechas = rol))
    }

    @Test fun sinFechasCargadasLaFechaDeSiempre() {
        assertEquals("2026-12-10", fechaControlConHorario("2026-12-03", 7, "10:00", null, rolFechas = emptyList()))
    }

    @Test fun respuestaDelServidor() {
        val ok = RolFechasRepo.interpretar(200, """{"hoy":"2026-12-04","mes":"2026-12","nombreMes":"diciembre de 2026","filas":[{"id":"x","fecha":"2026-12-10","horaInicio":"09:00","horaFin":"13:00"}],"porAcabar":{"ultima":"2026-12-10","titulo":"El rol se acaba","cuerpo":"…"},"otro":1}""")
        assertIs<RolFechasRepo.R.Ok>(ok)
        assertEquals(1, ok.rol.delDia("2026-12-10").size)
        assertEquals("2026-12-10", ok.rol.porAcabar?.ultima)
        val err = RolFechasRepo.interpretar(409, """{"error":"Este profesional atiende con horario semanal, no por fechas."}""")
        assertIs<RolFechasRepo.R.Error>(err)
        assertEquals("Este profesional atiende con horario semanal, no por fechas.", err.mensaje)
        assertNull((RolFechasRepo.interpretar(200, "no es json") as? RolFechasRepo.R.Ok))
    }
}
