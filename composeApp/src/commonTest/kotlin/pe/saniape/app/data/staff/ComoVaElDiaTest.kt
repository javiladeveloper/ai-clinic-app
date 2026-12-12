package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ComoVaElDiaTest {
    private fun cita(id: String, estado: String, noAsistio: Boolean = false) =
        CitaAgenda(id = id, hora = "10:00", estado = estado, paciente = "P $id", procedimiento = "Consulta", noAsistio = noAsistio)

    @Test fun reparteCadaCitaEnSuGrupo() {
        val r = resumenDelDia(
            listOf(
                cita("a", "Completada"), cita("b", "Confirmada"), cita("c", "Pendiente"),
                cita("d", "No asistió"), cita("e", "Cancelada"), cita("f", "Reprogramada"),
            ),
        )
        assertEquals(listOf("a"), r.de(GrupoDelDia.ATENDIDOS).map { it.id })
        assertEquals(listOf("b", "c"), r.de(GrupoDelDia.POR_ATENDER).map { it.id })
        assertEquals(listOf("d"), r.de(GrupoDelDia.NO_VINIERON).map { it.id })
        assertEquals(listOf("e"), r.de(GrupoDelDia.CANCELARON).map { it.id })
        assertEquals(listOf("f"), r.de(GrupoDelDia.REPROGRAMARON).map { it.id })
        assertEquals(6, r.total)
    }

    @Test fun laMarcaNoAsistioMandaAunqueLaCitaSigaConfirmada() {
        val r = resumenDelDia(listOf(cita("a", "Confirmada", noAsistio = true)))
        assertEquals(1, r.de(GrupoDelDia.NO_VINIERON).size)
        assertEquals(0, r.de(GrupoDelDia.POR_ATENDER).size)
    }

    @Test fun lasQueSeFueronAOtroDiaCuentanComoReprogramadasYSumanAlTotal() {
        val r = resumenDelDia(
            listOf(cita("a", "Completada")),
            listOf(CitaReprogramada("z", "Ana", "09:00", "2026-12-15", "16:00")),
        )
        val f = r.de(GrupoDelDia.REPROGRAMARON).single()
        assertEquals("Ana", f.nombre)
        assertEquals("09:00", f.hora)
        assertEquals("2026-12-15", f.pasoA)
        assertEquals(2, r.total)
    }

    @Test fun elDiaCortoNoCorreLaFecha() {
        assertEquals("15/12", diaCortoDe("2026-12-15"))
        assertNull(diaCortoDe(""))
        assertNull(diaCortoDe(null))
    }
}
