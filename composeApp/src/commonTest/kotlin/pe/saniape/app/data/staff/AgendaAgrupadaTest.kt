package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AgendaAgrupadaTest {
    private fun cita(id: String, hora: String, paciente: String, pacienteId: String?, estado: String = "Confirmada") =
        CitaAgenda(id = id, hora = hora, estado = estado, paciente = paciente, procedimiento = "Sesión", pacienteId = pacienteId)

    // García 15/12: evaluación 10:00, procedimiento 15:00 y otro 17:00 del mismo paciente = una fila.
    @Test
    fun juntaLasCitasDelMismoPacienteEnElLugarDeLaPrimera() {
        val filas = agruparAgendaPorPaciente(
            listOf(
                cita("1", "10:00", "Rosa", "p1", "Completada"),
                cita("2", "11:00", "Juan", "p2"),
                cita("3", "15:00", "Rosa", "p1"),
                cita("4", "17:00", "Rosa", "p1"),
            ),
        )
        assertEquals(2, filas.size)
        val g = assertIs<FilaAgendaHoy.Grupo>(filas[0])
        assertEquals(listOf("1", "3", "4"), g.citas.map { it.id })
        assertEquals("15:00", g.horaPrincipal())
        assertEquals("3 atenciones hoy · 1 atendida · 2 por atender", g.resumen())
        assertEquals("2", assertIs<FilaAgendaHoy.Sola>(filas[1]).cita.id)
    }

    @Test
    fun sinIdAgrupaPorNombreYDosHomonimosConIdNoSeMezclan() {
        val sinId = agruparAgendaPorPaciente(listOf(cita("1", "09:00", "Ana Paz", null), cita("2", "12:00", "ana paz ", null)))
        assertIs<FilaAgendaHoy.Grupo>(sinId.single())
        val conId = agruparAgendaPorPaciente(listOf(cita("1", "09:00", "Ana Paz", "a"), cita("2", "12:00", "Ana Paz", "b")))
        assertEquals(2, conId.size)
    }

    @Test
    fun todasPasadasMuestraLaPrimeraHora() {
        val g = agruparAgendaPorPaciente(
            listOf(cita("1", "09:00", "Rosa", "p1", "Completada"), cita("2", "10:00", "Rosa", "p1", "Completada")),
        ).single() as FilaAgendaHoy.Grupo
        assertEquals("09:00", g.horaPrincipal())
        assertEquals("2 atenciones hoy · 2 atendidas", g.resumen())
    }
}
