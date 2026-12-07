package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Gemelo de lib/__tests__/resumen-dia.test.ts de la web (07/12/2026). */
class ResumenDiaTest {
    private val horaTexto: (String) -> String = { it.removePrefix("0") }
    private fun cita(id: String, hora: String, estado: String = "Confirmada", porEnlace: Boolean = false,
                     pacienteId: String = "p-$id", tipo: String? = "Consulta", costo: Double? = null) = CitaStaff(
        id = id, fecha = "2026-12-07", hora = "$hora:00", estado = estado, tipo = tipo,
        costo = costo, duracion = null, origen = null, confirmadaPorPaciente = porEnlace, numeroSesion = null,
        terapeutaId = null, terapeutaNombre = null, pacienteId = pacienteId, pacienteNombre = "P", pacienteTelefono = null,
        tratamientoId = null, procedimiento = null, especialidadId = null, notaRecepcion = null,
    )
    private fun ep(estado: String, deuda: Double?, paquete: Boolean = false) = EstadoPagoCita(estado = estado, deuda = deuda, esPaquete = paquete)
    private fun textos(r: List<ItemResumen>) = r.map { it.texto }

    private val citas = listOf(
        cita("a", "09:00", "Pendiente"),
        cita("b", "10:30"),
        cita("c", "11:00", "Pendiente"),
        cita("d", "12:00", "Cancelada"),
        cita("e", "16:00", "Pendiente", porEnlace = true),
    )
    private val pagos = mapOf(
        "b" to ep("debe", 300.0, paquete = true),   // paquete con saldo
        "c" to ep("debe", 80.0),                    // consulta sin pagar: su precio, no deuda
    )

    @Test fun temprano_total_primera_sin_confirmar_y_con_saldo() = assertEquals(
        listOf("Hoy 4 citas", "primera 9:00", "2 sin confirmar", "1 llega con saldo"),
        textos(resumenDelDia(citas, "08:00", { pagos[it] }, emptyList(), horaTexto)),
    )

    @Test fun a_media_manana_sigue_y_no_cuenta_la_de_las_9() {
        val r = resumenDelDia(citas, "10:00", { pagos[it] }, emptyList(), horaTexto)
        assertEquals("sigue 10:30", r.first { it.clave == ClaveResumen.Proxima }.texto)
        assertEquals("1 sin confirmar", r.first { it.clave == ClaveResumen.SinConfirmar }.texto)
    }

    @Test fun ya_atendida_la_primera_la_siguiente_es_sigue() {
        val r = resumenDelDia(listOf(cita("x", "08:00", "Completada"), cita("y", "09:00")), "07:00", { null }, emptyList(), horaTexto)
        assertEquals("sigue 9:00", r.first { it.clave == ClaveResumen.Proxima }.texto)
    }

    @Test fun todas_atendidas() = assertEquals(
        listOf("Hoy 1 cita", "ya no quedan por atender"),
        textos(resumenDelDia(listOf(cita("x", "08:00", "Completada")), "12:00", { null }, emptyList(), horaTexto)),
    )

    @Test fun ausentes_uno_con_motivo_varios_en_numero() {
        assertEquals(listOf("Diego de vacaciones"),
            textos(resumenDelDia(emptyList(), "08:00", { null }, listOf(AusenteHoy("Diego", "Vacaciones")), horaTexto)))
        assertEquals(listOf("2 ausentes hoy"),
            textos(resumenDelDia(emptyList(), "08:00", { null }, listOf(AusenteHoy("Diego", "Vacaciones"), AusenteHoy("Ana", "Licencia")), horaTexto)))
    }

    @Test fun mismo_paciente_dos_citas_debiendo_cuenta_una() {
        val r = resumenDelDia(listOf(cita("a", "09:00", pacienteId = "p1"), cita("b", "10:00", pacienteId = "p1")),
            "08:00", { ep("parcial", 50.0) }, emptyList(), horaTexto)
        assertEquals("1 llega con saldo", r.first { it.clave == ClaveResumen.ConSaldo }.texto)
    }

    @Test fun sin_citas_ni_ausentes_nada() = assertEquals(emptyList(), resumenDelDia(emptyList(), "08:00", { null }, emptyList(), horaTexto))

    @Test fun llega_con_saldo_reglas() {
        assertTrue(llegaConSaldo("Consulta", 100.0, ep("parcial", 60.0)))
        assertFalse(llegaConSaldo("Consulta", 100.0, ep("debe", 100.0)))
        assertTrue(llegaConSaldo("Sesión", 0.0, ep("debe", 400.0, paquete = true)))
        assertFalse(llegaConSaldo("Sesión", 80.0, ep("debe", 80.0)))
        assertTrue(llegaConSaldo("Sesión", 80.0, ep("debe", 160.0)))
        assertFalse(llegaConSaldo("Sesión", null, ep("pagado", null)))
        assertFalse(llegaConSaldo("Sesión", null, null))
    }

    @Test fun filtro_sin_confirmar_igual_al_chip() {
        assertFalse(esSinConfirmarHoy(cita("a", "10:00", "Pendiente", porEnlace = true), "08:00"))
        assertTrue(esSinConfirmarHoy(cita("a", "10:00", "Pendiente"), "08:00"))
        assertFalse(esSinConfirmarHoy(cita("a", "07:30", "Pendiente"), "08:00"))
    }

    @Test fun nombre_corto() {
        assertEquals("Diego Ramírez", nombreCorto("Diego Ramírez Soto"))
        assertEquals("Ana", nombreCorto("  Ana  "))
    }
}
