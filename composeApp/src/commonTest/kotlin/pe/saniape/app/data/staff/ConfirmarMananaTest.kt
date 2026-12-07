package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Gemelo de lib/__tests__/confirmar-manana.test.ts de la web (07/12/2026). */
class ConfirmarMananaTest {
    private fun cita(id: String, hora: String, estado: String = "Pendiente", porEnlace: Boolean = false) = CitaStaff(
        id = id, fecha = "2026-12-08", hora = hora, estado = estado, tipo = "Consulta",
        costo = null, duracion = null, origen = null, confirmadaPorPaciente = porEnlace, numeroSesion = null,
        terapeutaId = null, terapeutaNombre = null, pacienteId = "p-$id", pacienteNombre = "P", pacienteTelefono = null,
        tratamientoId = null, procedimiento = null, especialidadId = null, notaRecepcion = null,
    )
    private fun item(c: CitaStaff, score: Int = 0) = CitaManana(c, ResultadoRiesgo(score, NivelRiesgo.Bajo, emptyList()))

    @Test fun falta_solo_la_pendiente_sin_enlace() {
        assertTrue(faltaConfirmar("Pendiente", false))
        assertFalse(faltaConfirmar("Pendiente", true))
        assertFalse(faltaConfirmar("Confirmada", false))
    }

    @Test fun avance_sin_canceladas_ni_completadas() = assertEquals(
        AvanceConfirmacion(total = 3, confirmadas = 2, faltan = 1),
        avanceConfirmacion(listOf("Pendiente" to false, "Pendiente" to true, "Confirmada" to false, "Cancelada" to false, "Completada" to false)),
    )

    @Test fun lista_primero_el_riesgo_y_luego_la_hora() = assertEquals(
        listOf("c", "a", "b"),
        listaParaConfirmar(listOf(
            item(cita("a", "09:00")), item(cita("b", "11:00")), item(cita("c", "15:00"), score = 60),
            item(cita("d", "10:00", "Confirmada")), item(cita("e", "08:00", porEnlace = true)),
        )),
    )
}
