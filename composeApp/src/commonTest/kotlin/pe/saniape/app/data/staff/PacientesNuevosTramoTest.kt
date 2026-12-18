package pe.saniape.app.data.staff

import kotlin.test.Test
import kotlin.test.assertEquals

/** CLINICA GARCIA (18/12/2026): «cuántos pacientes nuevos por día, semana y mes» desde el celular. Gemelo de nuevosPorTramo (web). */
class PacientesNuevosTramoTest {
    private fun fila(id: String, fecha: String) = FilaPacienteNuevo(pacienteId = id, fechaRegistro = fecha, etapa = EtapaNuevo.SIN_EVALUACION)

    private val filas = listOf(
        fila("1", "2026-12-01"), fila("2", "2026-12-06"), fila("3", "2026-12-07"),
        fila("4", "2026-12-15"), fila("5", "2026-12-16"), fila("6", "2026-12-18"),
    )

    @Test fun `semanas de lunes a domingo recortadas al mes y hasta hoy`() {
        // Diciembre 2026 empieza en martes; hoy 18 (viernes).
        val t = nuevosPorTramo(filas, "2026-12", TramoNuevos.SEMANA, "2026-12-18")
        assertEquals(listOf("1–6 dic", "7–13 dic", "14–20 dic"), t.map { it.etiqueta })
        assertEquals(listOf(2, 1, 3), t.map { it.n })
        assertEquals("2026-12-18", t.last().hasta)
    }

    @Test fun `por dia con el dia de la semana y sin dias futuros`() {
        val t = nuevosPorTramo(filas, "2026-12", TramoNuevos.DIA, "2026-12-18")
        assertEquals(18, t.size)
        assertEquals("Mar 1", t.first().etiqueta)
        assertEquals("Vie 18", t.last().etiqueta)
        assertEquals(1, t.first().n)
    }

    @Test fun `quincenas de un mes cerrado`() {
        val t = nuevosPorTramo(filas, "2026-12", TramoNuevos.QUINCENA, "2027-01-05")
        assertEquals(listOf("1–15 dic" to 4, "16–31 dic" to 2), t.map { it.etiqueta to it.n })
    }

    @Test fun `elegir un tramo acota la lista`() {
        val semana = nuevosPorTramo(filas, "2026-12", TramoNuevos.SEMANA, "2026-12-18")[0]
        assertEquals(listOf("1", "2"), filtrarPorTramoNuevos(filas, semana).map { it.pacienteId })
        assertEquals(6, filtrarPorTramoNuevos(filas, null).size)
    }
}
